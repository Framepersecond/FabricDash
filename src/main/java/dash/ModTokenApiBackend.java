package dash;

import dash.api.TokenApiBackend;
import dash.data.AuditDataManager;
import dash.data.AutopilotEngine;
import dash.data.BackupManager;
import dash.data.GuardianDataManager;
import dash.feature.FeatureHost;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanListEntry;
import net.minecraft.server.players.UserWhiteListEntry;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Mod side of the token API ({@link dash.api.TokenApiV1}), identical in ForgeDash and FabricDash: kicking players, the
 * ban list, the whitelist, the console, backups and the panel's data stores. Everything that touches game state runs
 * on the server thread ({@code server.execute}) and is waited for with a bounded timeout, so an HTTP thread never
 * blocks for long and never touches the game directly. People, permissions, guardrails and the audit log come from
 * the panel's {@link FeatureHostImpl}, so tokens follow exactly the rules the panel itself applies.
 */
public final class ModTokenApiBackend implements TokenApiBackend {

    private static final long SYNC_TIMEOUT_SECONDS = 8L;

    private final MinecraftServer server;
    private final FeatureHost host;
    private final Supplier<AutopilotHost> autopilot;

    public ModTokenApiBackend(MinecraftServer server, FeatureHost host, Supplier<AutopilotHost> autopilot) {
        this.server = server;
        this.host = host;
        this.autopilot = autopilot;
    }

    // ------------------------------------------------------------------ people and policy

    @Override
    public boolean userExists(String user) {
        return host.userExists(user);
    }

    @Override
    public boolean isMainAdmin(String user) {
        return host.isMainAdmin(user);
    }

    @Override
    public boolean hasPermission(String user, String permission) {
        return host.hasPermission(user, permission);
    }

    @Override
    public FeatureHost.Guard checkGuardrails(String action, String user, String reason, Map<String, String> params) {
        return host.checkGuardrails(action, user, reason, params);
    }

    @Override
    public void audit(String action, String detail, String actor, String clientIp) {
        host.audit(action, detail, actor, clientIp);
    }

    @Override
    public Set<String> deniedCommandRoots() {
        String configured = host.configString("api.denied-commands", "");
        Set<String> roots = new java.util.HashSet<>();
        for (String part : configured.split("[,\\s]+")) {
            if (!part.isBlank()) {
                roots.add(part.trim().toLowerCase(Locale.ROOT));
            }
        }
        return roots;
    }

    // ------------------------------------------------------------------ console

    @Override
    public long consoleHeadSeq() {
        List<ConsoleLogAppender.Entry> all = ConsoleLogAppender.getEntries(0L);
        return all.isEmpty() ? 0L : all.get(all.size() - 1).seq();
    }

    @Override
    public List<ConsoleLine> consoleTail(long afterSeq, int max) {
        List<ConsoleLogAppender.Entry> entries = ConsoleLogAppender.getEntries(afterSeq);
        int from = Math.max(0, entries.size() - Math.max(1, max));
        List<ConsoleLine> out = new ArrayList<>();
        for (ConsoleLogAppender.Entry entry : entries.subList(from, entries.size())) {
            out.add(new ConsoleLine(entry.seq(), entry.time(), entry.level(), entry.message()));
        }
        return out;
    }

    @Override
    public Outcome dispatchConsole(String command, String actor) {
        if (!server.isRunning()) {
            return Outcome.failed("The server is shutting down.");
        }
        server.execute(() -> {
            ConsoleLogAppender.recordCommand(command);
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
        });
        return Outcome.ok("Command sent.");
    }

    // ------------------------------------------------------------------ players

    @Override
    public Outcome kick(String player, String reason, String actor) {
        return sync(() -> {
            ServerPlayer target = server.getPlayerList().getPlayerByName(player);
            if (target == null) {
                return Outcome.failed("Player is not online.");
            }
            target.connection.disconnect(Component.literal(shown(reason, "Kicked by an administrator")));
            return Outcome.ok("Player kicked.");
        });
    }

    @Override
    public Outcome ban(String player, String reason, String actor) {
        // "playerName" is also the name the build scripts expect when they map the profile calls of older Minecraft versions.
        final String playerName = player;
        return sync(() -> {
            String text = shown(reason, "Banned by an administrator");
            ServerPlayer online = server.getPlayerList().getPlayerByName(player);
            NameAndId profile = online != null ? online.nameAndId() : NameAndId.createOffline(playerName);
            server.getPlayerList().getBans().add(new UserBanListEntry(profile, null, "API (" + actor + ")", null, text));
            if (online != null) {
                online.connection.disconnect(Component.literal("Banned: " + text));
            }
            return Outcome.ok("Player banned.");
        });
    }

    @Override
    public Outcome unban(String player, String actor) {
        // "playerName" is also the name the build scripts expect when they map the profile calls of older Minecraft versions.
        final String playerName = player;
        return sync(() -> {
            net.minecraft.server.players.UserBanList banList = server.getPlayerList().getBans();
            // A ban is stored under the profile that was used to create it: the real profile of an online player,
            // the known UUID of a player the panel has seen, or the offline profile of the name.
            List<NameAndId> candidates = new ArrayList<>();
            ServerPlayer online = server.getPlayerList().getPlayerByName(player);
            if (online != null) {
                candidates.add(online.nameAndId());
            }
            dash.data.PlayerDataManager players = FabricDash.getPlayerDataManager();
            dash.data.PlayerDataManager.PlayerInfo known = players == null ? null : players.getPlayerInfo(player);
            if (known != null && known.uuid() != null) {
                try {
                    candidates.add(new NameAndId(UUID.fromString(known.uuid()), player));
                } catch (IllegalArgumentException ignored) {
                    // not a UUID: the offline profile below still applies
                }
            }
            candidates.add(NameAndId.createOffline(playerName));
            for (NameAndId candidate : candidates) {
                if (banList.isBanned(candidate)) {
                    banList.remove(candidate);
                    return Outcome.ok("Player unbanned.");
                }
            }
            return Outcome.failed("That player is not banned.");
        });
    }

    @Override
    public Outcome whitelist(String player, boolean add, String actor) {
        // "playerName" is also the name the build scripts expect when they map the profile calls of older Minecraft versions.
        final String playerName = player;
        return sync(() -> {
            ServerPlayer online = server.getPlayerList().getPlayerByName(player);
            NameAndId profile = online != null ? online.nameAndId() : NameAndId.createOffline(playerName);
            if (add) {
                server.getPlayerList().getWhiteList().add(new UserWhiteListEntry(profile));
            } else {
                server.getPlayerList().getWhiteList().remove(profile);
            }
            return Outcome.ok(add ? "Player added to the whitelist." : "Player removed from the whitelist.");
        });
    }

    @Override
    public List<String> whitelistedNames() {
        List<String> names = new ArrayList<>();
        sync(() -> {
            for (String name : server.getPlayerList().getWhiteList().getUserList()) {
                if (name != null && !name.isBlank()) {
                    names.add(name);
                }
            }
            return Outcome.ok("");
        });
        return names;
    }

    @Override
    public boolean whitelistEnabled() {
        Boolean enabled = syncValue(() -> server.getPlayerList().isUsingWhitelist(), false);
        return enabled != null && enabled;
    }

    // ------------------------------------------------------------------ guardian, intelligence

    @Override
    public String guardianLookupJson(String player, int hours, int limit) {
        GuardianDataManager guardian = FabricDash.getGuardianDataManager();
        if (guardian == null) {
            return "{\"available\":false}";
        }
        long now = System.currentTimeMillis();
        long from = now - (long) hours * 3_600_000L;
        List<GuardianDataManager.BlockLogEntry> entries = guardian.searchBlockLogs(player, null, from, null, null, 1, limit);
        List<String> rows = new ArrayList<>();
        for (GuardianDataManager.BlockLogEntry entry : entries) {
            rows.add(dash.api.ApiJson.object().field("time", entry.timestamp()).field("action", entry.actionLabel())
                    .field("world", entry.world()).field("x", entry.x()).field("y", entry.y()).field("z", entry.z())
                    .field("block", entry.blockType()).end());
        }
        String score = "null";
        for (GuardianDataManager.SuspicionScoreRecord record : guardian.listSuspicionScores(from, 200)) {
            if (record.playerName() != null && record.playerName().equalsIgnoreCase(player)) {
                score = dash.api.ApiJson.object().field("score", record.score()).field("severity", record.severity())
                        .field("totalActions", record.totalActions()).field("blockBreaks", record.blockBreaks())
                        .field("rareHits", record.rareHits()).field("dangerHits", record.dangerHits()).end();
                break;
            }
        }
        return dash.api.ApiJson.object().field("available", true).field("player", player).field("hours", hours)
                .field("count", rows.size()).raw("suspicion", score).raw("blockActions", dash.api.ApiJson.array(rows)).end();
    }

    @Override
    public Optional<AutopilotEngine> autopilot() {
        AutopilotHost current = autopilot.get();
        return current == null ? Optional.empty() : Optional.of(current.engine());
    }

    @Override
    public String autopilotRunNow(String actor) {
        AutopilotHost current = autopilot.get();
        return current == null ? "Autopilot is not running on this server." : current.runNow(actor);
    }

    @Override
    public Collection<String> redactionList() {
        AutopilotHost current = autopilot.get();
        return current == null ? List.of() : current.redactionList();
    }

    // ------------------------------------------------------------------ backups

    @Override
    public List<BackupRow> backups() {
        BackupManager manager = FabricDash.getBackupManager();
        List<BackupRow> out = new ArrayList<>();
        if (manager != null) {
            for (BackupManager.BackupInfo info : manager.listBackups()) {
                out.add(new BackupRow(info.name(), info.timestamp(), info.size()));
            }
        }
        return out;
    }

    @Override
    public Outcome createBackup(String actor) {
        BackupManager manager = FabricDash.getBackupManager();
        if (manager == null) {
            return Outcome.failed("Backup service is unavailable.");
        }
        CompletableFuture<BackupManager.BackupResult> future = manager.createBackupAsync();
        if (future.isDone() && !future.isCompletedExceptionally()) {
            BackupManager.BackupResult result = future.getNow(null);
            if (result != null && !result.success()) {
                return Outcome.failed(result.error() == null ? "The backup could not be started." : result.error());
            }
        }
        return Outcome.ok("Backup started. It appears in the backup list when it is finished.");
    }

    @Override
    public Optional<Path> backupFile(String name) {
        BackupManager manager = FabricDash.getBackupManager();
        File file = manager == null ? null : manager.getBackupFile(name);
        return file == null ? Optional.empty() : Optional.of(file.toPath());
    }

    // ------------------------------------------------------------------ audit

    @Override
    public List<AuditRow> auditRows(int limit, int offset, String query) {
        AuditDataManager audit = FabricDash.getAuditDataManager();
        List<AuditRow> out = new ArrayList<>();
        if (audit == null) {
            return out;
        }
        List<AuditDataManager.AuditEntry> rows = query == null || query.isBlank()
                ? audit.getRecentLogs(limit, offset) : audit.searchLogs(query.trim(), limit, offset);
        for (AuditDataManager.AuditEntry row : rows) {
            out.add(new AuditRow(row.id(), row.timestamp(), row.username(), row.action(), row.details()));
        }
        return out;
    }

    @Override
    public int auditCount(String query) {
        AuditDataManager audit = FabricDash.getAuditDataManager();
        if (audit == null) {
            return 0;
        }
        return query == null || query.isBlank() ? audit.countLogs() : audit.countSearch(query.trim());
    }

    // ------------------------------------------------------------------ settings

    @Override
    public Map<String, String> safeSettings() {
        Map<String, String> settings = new LinkedHashMap<>();
        String motd = syncValue(() -> server.getMotd(), "");
        settings.put("motd", motd == null ? "" : motd);
        return settings;
    }

    @Override
    public Outcome setSafeSetting(String key, String value, String actor) {
        if (!"motd".equals(key)) {
            return Outcome.failed("This setting cannot be changed through the API.");
        }
        // One line; only the section sign works as a colour code in server.properties.
        String motd = value.replaceAll("&([0-9a-fk-orA-FK-OR])", "§$1");
        File serverProps = new File(FabricDash.getServerRootDirectory(), "server.properties");
        if (!serverProps.exists()) {
            return Outcome.failed("server.properties was not found.");
        }
        try {
            java.util.Properties props = new java.util.Properties();
            try (FileInputStream in = new FileInputStream(serverProps)) {
                props.load(in);
            }
            props.setProperty("motd", motd);
            try (FileOutputStream out = new FileOutputStream(serverProps)) {
                props.store(out, null);
            }
        } catch (java.io.IOException ex) {
            return Outcome.failed("server.properties could not be written.");
        }
        sync(() -> {
            try {
                server.setMotd(motd);
            } catch (Throwable ignored) {
                // the file is written; the new text applies at the next start at the latest
            }
            return Outcome.ok("");
        });
        return Outcome.ok("The message of the day was changed.");
    }

    // ------------------------------------------------------------------ helpers

    private static String shown(String reason, String fallback) {
        String clean = reason == null ? "" : reason.replace("§", "").trim();
        return clean.isEmpty() ? fallback : clean;
    }

    private Outcome sync(Callable<Outcome> task) {
        Outcome result = syncValue(task, Outcome.failed("The server is busy or shutting down."));
        return result == null ? Outcome.failed("The server is busy or shutting down.") : result;
    }

    /** Runs the task on the server thread and waits a bounded time for it. */
    private <T> T syncValue(Callable<T> task, T fallback) {
        if (!server.isRunning()) {
            return fallback;
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        try {
            server.execute(() -> {
                try {
                    future.complete(task.call());
                } catch (Exception ex) {
                    future.completeExceptionally(ex);
                }
            });
            return future.get(SYNC_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ex) {
            return fallback;
        }
    }
}

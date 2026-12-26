package dash;

import dash.cmd.Actor;
import dash.cmd.CmdPlatform;
import dash.cmd.Line;
import dash.data.AuditDataManager;
import dash.data.BackupManager;
import dash.data.PlayerDataManager;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/** What the {@code /dash} engine needs from a NeoForge or Fabric server: live numbers, players, chat delivery, backups and the audit log. */
final class ModCmdPlatform implements CmdPlatform {
    static final ModCmdPlatform INSTANCE = new ModCmdPlatform();

    private ModCmdPlatform() {
    }

    private static MinecraftServer server() {
        return FabricDash.getServer();
    }

    @Override
    public String pluginWord() {
        return "mod";
    }

    @Override
    public String productName() {
        return "forgedash".equals(FabricDash.MOD_ID) ? "ForgeDash" : "FabricDash";
    }

    @Override
    public String version() {
        return FabricDash.getModVersion();
    }

    @Override
    public String serverName() {
        MinecraftServer s = server();
        if (s == null) {
            return "Minecraft server";
        }
        String motd = s.getMotd() == null ? "" : s.getMotd().replaceAll("\u00A7.", "");
        int cut = motd.indexOf('\n');
        String first = (cut >= 0 ? motd.substring(0, cut) : motd).trim();
        return first.isEmpty() ? "Minecraft server" : first;
    }

    @Override
    public int online() {
        MinecraftServer s = server();
        return s == null ? 0 : s.getPlayerList().getPlayers().size();
    }

    @Override
    public int maxPlayers() {
        MinecraftServer s = server();
        return s == null ? 0 : s.getMaxPlayers();
    }

    @Override
    public double tps() {
        StatsCollector.StatsSample s = sample();
        return s == null ? Double.NaN : s.tps;
    }

    @Override
    public double mspt() {
        StatsCollector.StatsSample s = sample();
        return s == null || s.mspt <= 0 ? Double.NaN : s.mspt;
    }

    private static StatsCollector.StatsSample sample() {
        StatsCollector collector = FabricDash.getStatsCollector();
        return collector == null ? null : collector.getLatest();
    }

    @Override
    public long ramUsedBytes() {
        Runtime rt = Runtime.getRuntime();
        return rt.totalMemory() - rt.freeMemory();
    }

    @Override
    public long ramMaxBytes() {
        return Runtime.getRuntime().maxMemory();
    }

    @Override
    public long uptimeMillis() {
        return ManagementFactory.getRuntimeMXBean().getUptime();
    }

    // ------------------------------------------------------------------ players

    @Override
    public List<OnlinePlayer> onlinePlayers() {
        List<OnlinePlayer> out = new ArrayList<>();
        MinecraftServer s = server();
        if (s != null) {
            for (ServerPlayer p : s.getPlayerList().getPlayers()) {
                out.add(new OnlinePlayer(p.getName().getString(), p.getStringUUID(), p.connection.latency(), world(p), mode(p)));
            }
        }
        out.sort(Comparator.comparing(OnlinePlayer::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private static String world(ServerPlayer p) {
        String id = p.level().dimension().identifier().toString();
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
    }

    private static String mode(ServerPlayer p) {
        return p.gameMode.getGameModeForPlayer().getName().toLowerCase(Locale.ROOT);
    }

    @Override
    public Optional<PlayerCard> playerCard(String name) {
        PlayerDataManager store = FabricDash.getPlayerDataManager();
        PlayerDataManager.PlayerInfo stored = store == null ? null : store.getPlayerInfo(name);
        MinecraftServer s = server();
        ServerPlayer online = s == null ? null : s.getPlayerList().getPlayerByName(name);
        if (online != null) {
            long playtime = stored == null ? 0L : stored.totalPlaytime();
            long first = stored == null ? 0L : stored.firstJoin();
            net.minecraft.core.BlockPos pos = online.blockPosition();
            return Optional.of(new PlayerCard(online.getName().getString(), online.getStringUUID(), true, online.connection.latency(),
                    world(online), pos.getX() + " " + pos.getY() + " " + pos.getZ(), mode(online), online.getHealth(),
                    online.getFoodData().getFoodLevel(), online.experienceLevel, playtime, first, System.currentTimeMillis()));
        }
        if (stored == null) {
            return Optional.empty();
        }
        return Optional.of(new PlayerCard(stored.name(), stored.uuid(), false, -1, "", "", "", 0, 0, 0, stored.totalPlaytime(),
                stored.firstJoin(), stored.lastJoin()));
    }

    @Override
    public List<Actor> onlineActors() {
        List<Actor> out = new ArrayList<>();
        MinecraftServer s = server();
        if (s != null) {
            for (ServerPlayer p : s.getPlayerList().getPlayers()) {
                out.add(ModCmd.actorOf(p));
            }
        }
        return out;
    }

    @Override
    public boolean legacyStaff(String name) {
        MinecraftServer s = server();
        ServerPlayer p = s == null ? null : s.getPlayerList().getPlayerByName(name);
        return p != null && s.getPlayerList().isOp(p.nameAndId());
    }

    @Override
    public List<String> notifyUsers() {
        return FabricDash.getConfig().getStringList("notifications.ingame.users");
    }

    @Override
    public boolean kick(String name, String reason) {
        MinecraftServer s = server();
        ServerPlayer p = s == null ? null : s.getPlayerList().getPlayerByName(name);
        if (p == null) {
            return false;
        }
        p.connection.disconnect(Component.literal(reason));
        return true;
    }

    // ------------------------------------------------------------------ output

    @Override
    public void broadcast(Line line) {
        MinecraftServer s = server();
        if (s != null) {
            s.getPlayerList().broadcastSystemMessage(ModChat.render(line), false);
        }
    }

    @Override
    public void send(String playerName, List<Line> lines) {
        onServerThread(() -> {
            MinecraftServer s = server();
            ServerPlayer p = s == null ? null : s.getPlayerList().getPlayerByName(playerName);
            if (p != null) {
                ModChat.send(p, lines);
            }
        });
    }

    @Override
    public void tell(Actor to, List<Line> lines) {
        if (to.console()) {
            onServerThread(() -> {
                MinecraftServer s = server();
                if (s != null) {
                    ModChat.log(s, lines);
                }
            });
        } else {
            send(to.name(), lines);
        }
    }

    @Override
    public String locale(String playerName) {
        MinecraftServer s = server();
        ServerPlayer p = s == null ? null : s.getPlayerList().getPlayerByName(playerName);
        return p == null ? "" : ModCmd.actorOf(p).locale();
    }

    @Override
    public void runOnServerThread(Runnable task) {
        onServerThread(task);
    }

    private static void onServerThread(Runnable task) {
        MinecraftServer s = server();
        if (s == null) {
            return;
        }
        if (s.isSameThread()) {
            task.run();
        } else {
            s.execute(task);
        }
    }

    // ------------------------------------------------------------------ panel and services

    @Override
    public String panelUrl(String playerName) {
        try {
            String url = SetupNotifier.buildSetupUrlStatic(FabricDash.getConfig(), "");
            return url.endsWith("/setup") ? url.substring(0, url.length() - "/setup".length()) : url;
        } catch (RuntimeException ex) {
            return "";
        }
    }

    @Override
    public List<Backup> backups(int limit) {
        BackupManager manager = FabricDash.getBackupManager();
        List<Backup> out = new ArrayList<>();
        if (manager == null) {
            return out;
        }
        List<BackupManager.BackupInfo> all = new ArrayList<>(manager.listBackups());
        all.sort(Comparator.comparingLong(BackupManager.BackupInfo::timestamp).reversed());
        for (BackupManager.BackupInfo b : all) {
            if (out.size() >= limit) {
                break;
            }
            out.add(new Backup(b.name(), b.timestamp(), b.size()));
        }
        return out;
    }

    @Override
    public boolean backupBusy() {
        BackupManager manager = FabricDash.getBackupManager();
        return manager != null && manager.isBusy();
    }

    @Override
    public void startBackup(Consumer<String> done) {
        BackupManager manager = FabricDash.getBackupManager();
        if (manager == null) {
            done.accept("error: The backup service is not available.");
            return;
        }
        manager.createBackupAsync().whenComplete((result, error) -> {
            if (error != null || result == null) {
                done.accept("error: " + (error == null ? "unknown" : error.getClass().getSimpleName()));
            } else if (result.success()) {
                done.accept(result.fileName());
            } else {
                done.accept("error: " + (result.error() == null ? "unknown" : result.error()));
            }
        });
    }

    @Override
    public List<AuditRow> recentAudit(int limit) {
        AuditDataManager audit = FabricDash.getAuditDataManager();
        List<AuditRow> out = new ArrayList<>();
        if (audit == null) {
            return out;
        }
        for (AuditDataManager.AuditEntry e : audit.getRecentLogs(limit)) {
            out.add(new AuditRow(e.timestamp(), e.username() == null ? "" : e.username(), e.action() == null ? "" : e.action(),
                    e.details() == null ? "" : e.details(), e.ipAddress() == null ? "" : e.ipAddress()));
        }
        return out;
    }
}

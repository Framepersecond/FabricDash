package dash;

import dash.community.CommunityPlatform;
import dash.data.AutopilotEngine;
import dash.data.AutopilotModels;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanListEntry;
import net.minecraft.server.players.UserWhiteListEntry;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Mod adapter of the community modules (public status page, whitelist applications, ban appeals): server facts, the name ban
 * list and the whitelist (the same calls the panel's own ban / unban / whitelist buttons use), the executed Autopilot actions
 * and the one-time greeting of a player whose application was approved. Identical in ForgeDash and FabricDash: everything
 * loader specific reaches it through the vanilla server (the join hook calls {@link #joined(ServerPlayer)}).
 */
final class ModCommunityPlatform implements CommunityPlatform {
    private final MinecraftServer server;
    private final Supplier<AutopilotEngine> autopilot;

    ModCommunityPlatform(MinecraftServer server, Supplier<AutopilotEngine> autopilot) {
        this.server = server;
        this.autopilot = autopilot;
    }

    @Override
    public int onlinePlayers() {
        try {
            return server.getPlayerCount();
        } catch (RuntimeException | LinkageError ex) {
            return 0;
        }
    }

    @Override
    public int maxPlayers() {
        try {
            return server.getMaxPlayers();
        } catch (RuntimeException | LinkageError ex) {
            return 0;
        }
    }

    /** Same rule as the Autopilot metric: derived from the average tick time (20 unless a tick takes longer than 50 ms). */
    @Override
    public double tps() {
        try {
            double mspt = server.getAverageTickTimeNanos() / 1_000_000.0;
            return Math.min(20.0, 1000.0 / Math.max(50.0, mspt));
        } catch (RuntimeException | LinkageError ex) {
            return Double.NaN;
        }
    }

    @Override
    public boolean ticketsEnabled() {
        return FeatureFlags.enabled("tickets");
    }

    @Override
    public boolean whitelistEnabled() {
        Boolean on = ModOperations.onServer(server, () -> server.getPlayerList().isUsingWhitelist(), Boolean.FALSE);
        return on != null && on;
    }

    /** A ban or whitelist entry is stored under the profile used to create it: the online profile, the known uuid, or the offline profile. */
    private List<NameAndId> candidates(String playerName) {
        List<NameAndId> out = new ArrayList<>();
        ServerPlayer online = server.getPlayerList().getPlayerByName(playerName);
        if (online != null) {
            out.add(online.nameAndId());
        }
        try {
            dash.data.PlayerDataManager players = FabricDash.getPlayerDataManager();
            dash.data.PlayerDataManager.PlayerInfo known = players == null ? null : players.getPlayerInfo(playerName);
            if (known != null && known.uuid() != null) {
                out.add(new NameAndId(UUID.fromString(known.uuid()), playerName));
            }
        } catch (RuntimeException ex) {
            // unknown player or damaged uuid: the offline profile below still applies
        }
        out.add(NameAndId.createOffline(playerName));
        return out;
    }

    /** An entry that ran out is not a ban any more. */
    private static boolean running(UserBanListEntry entry) {
        return entry.getExpires() == null || entry.getExpires().getTime() == 0 || entry.getExpires().getTime() >= System.currentTimeMillis();
    }

    private static Ban toBan(net.minecraft.server.players.BanListEntry<?> entry, boolean byAddress) {
        long expires = entry.getExpires() == null ? 0 : entry.getExpires().getTime();
        return new Ban(entry.getReason() == null ? "" : entry.getReason(), entry.getCreated() == null ? 0 : entry.getCreated().getTime(),
                entry.getSource() == null ? "" : entry.getSource(), expires, byAddress);
    }

    /**
     * The ban of a player name: by the profiles the player can be stored under, and by the name inside each entry (without regard to
     * upper and lower case, so a name banned with {@code /ban} in other letters is found too). Entries that ran out do not count.
     */
    private UserBanListEntry findBan(String name) {
        net.minecraft.server.players.UserBanList bans = server.getPlayerList().getBans();
        for (NameAndId candidate : candidates(name)) {
            UserBanListEntry entry = bans.get(candidate);
            if (entry != null && running(entry)) {
                return entry;
            }
        }
        for (UserBanListEntry entry : bans.getEntries()) {
            if (entry.getDisplayName().getString().equalsIgnoreCase(name) && running(entry)) {
                return entry;
            }
        }
        return null;
    }

    /** The address a player used the last time they joined ("" when the server never saw the name). */
    private static String lastAddress(String name) {
        try {
            dash.data.PlayerDataManager pdm = FabricDash.getPlayerDataManager();
            dash.data.PlayerDataManager.PlayerInfo info = pdm == null ? null : pdm.getPlayerInfo(name);
            if (info == null || info.uuid() == null) {
                return "";
            }
            java.util.List<dash.data.PlayerDataManager.SessionInfo> recent = pdm.getPlayerSessions(info.uuid(), 1);
            return recent.isEmpty() || recent.get(0).ipAddress() == null ? "" : recent.get(0).ipAddress().replaceFirst("^/", "").replaceFirst(":\\d+$", "");
        } catch (RuntimeException ex) {
            return "";
        }
    }

    @Override
    public Optional<Ban> ban(String name) {
        return ModOperations.onServer(server, () -> {
            UserBanListEntry entry = findBan(name);
            if (entry != null) {
                return Optional.of(toBan(entry, false));
            }
            String ip = lastAddress(name);
            if (!ip.isEmpty()) {
                net.minecraft.server.players.IpBanListEntry byIp = server.getPlayerList().getIpBans().get(ip);
                if (byIp != null && (byIp.getExpires() == null || byIp.getExpires().getTime() == 0 || byIp.getExpires().getTime() >= System.currentTimeMillis())) {
                    return Optional.of(toBan(byIp, true));
                }
            }
            return Optional.<Ban>empty();
        }, Optional.<Ban>empty());
    }

    @Override
    public boolean whitelisted(String name) {
        Boolean on = ModOperations.onServer(server, () -> {
            for (NameAndId candidate : candidates(name)) {
                if (server.getPlayerList().getWhiteList().isWhiteListed(candidate)) {
                    return Boolean.TRUE;
                }
            }
            return Boolean.FALSE;
        }, Boolean.FALSE);
        return on != null && on;
    }

    @Override
    public boolean whitelistAdd(String name) {
        Boolean done = ModOperations.onServer(server, () -> {
            // Same as the panel's whitelist button: the online profile, else the uuid the panel knows, else the offline profile.
            server.getPlayerList().getWhiteList().add(new UserWhiteListEntry(candidates(name).get(0)));
            return Boolean.TRUE;
        }, Boolean.FALSE);
        return done != null && done && whitelisted(name);
    }

    @Override
    public boolean pardon(String name) {
        Boolean done = ModOperations.onServer(server, () -> {
            net.minecraft.server.players.UserBanList bans = server.getPlayerList().getBans();
            boolean removed = false;
            for (UserBanListEntry entry = findBan(name); entry != null; entry = findBan(name)) {
                bans.remove(entry);
                removed = true;
            }
            if (removed) {
                return true;
            }
            String ip = lastAddress(name);
            net.minecraft.server.players.IpBanList ipBans = server.getPlayerList().getIpBans();
            if (!ip.isEmpty() && ipBans.get(ip) != null) {
                ipBans.remove(ip);
                return ipBans.get(ip) == null;
            }
            return false;
        }, Boolean.FALSE);
        return done != null && done;
    }

    @Override
    public List<AutopilotEvent> autopilotEvents(long sinceMillis) {
        List<AutopilotEvent> out = new ArrayList<>();
        try {
            AutopilotEngine engine = autopilot.get();
            if (engine == null) {
                return out;
            }
            for (AutopilotModels.JournalEntry entry : engine.journal(40)) {
                boolean failed = AutopilotModels.RESULT_FAILED.equals(entry.result());
                long at = failed ? entry.updatedAt() : entry.executedAt();
                if (at > sinceMillis && (failed || entry.executedAt() > 0)) {
                    out.add(new AutopilotEvent(entry.id(), at, failed));
                }
            }
        } catch (RuntimeException | LinkageError ex) {
            // no Autopilot events this time
        }
        return out;
    }

    /** A player joined: the one-time greeting of an approved application goes to that player two seconds later (system message). */
    void joined(ServerPlayer player) {
        String line = Holder.joinMessageFor(player.getName().getString());
        if (line == null || line.isBlank()) {
            return;
        }
        net.minecraft.network.chat.Component text = ModOperations.text(line, 600);
        CompletableFuture.delayedExecutor(2, TimeUnit.SECONDS).execute(() -> server.execute(() -> {
            if (server.getPlayerList().getPlayers().contains(player)) {
                player.sendSystemMessage(text);
            }
        }));
    }
}

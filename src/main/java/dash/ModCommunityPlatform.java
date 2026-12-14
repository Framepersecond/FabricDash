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

    @Override
    public Optional<Ban> ban(String name) {
        return ModOperations.onServer(server, () -> {
            for (NameAndId candidate : candidates(name)) {
                UserBanListEntry entry = server.getPlayerList().getBans().get(candidate);
                if (entry == null) {
                    continue;
                }
                long expires = entry.getExpires() == null ? 0 : entry.getExpires().getTime();
                if (expires != 0 && expires < System.currentTimeMillis()) {
                    continue;
                }
                String reason = entry.getReason() == null ? "" : entry.getReason();
                String source = entry.getSource() == null ? "" : entry.getSource();
                return Optional.of(new Ban(reason, entry.getCreated() == null ? 0 : entry.getCreated().getTime(), source, expires));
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
            for (NameAndId candidate : candidates(name)) {
                if (bans.isBanned(candidate)) {
                    bans.remove(candidate);
                    removed = true;
                }
            }
            return removed;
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
        net.minecraft.network.chat.Component text = ModOperations.text(line, 200);
        CompletableFuture.delayedExecutor(2, TimeUnit.SECONDS).execute(() -> server.execute(() -> {
            if (server.getPlayerList().getPlayers().contains(player)) {
                player.sendSystemMessage(text);
            }
        }));
    }
}

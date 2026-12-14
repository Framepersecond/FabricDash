package dash;

import dash.maintenance.MaintenanceEngine;
import dash.maintenance.MaintenancePlatform;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * Mod adapter of maintenance mode. The whitelist is switched with the server's own switch (the list of names stays as it
 * is), the server list text is the server's MOTD in memory (server.properties is not edited by this module; the original is
 * put back when maintenance ends, unless somebody changed the MOTD meanwhile), and non-staff are refused. Staff =
 * operators (permission level 2 and up) or the linked player of a panel user.
 *
 * Honest limits compared with Paper: there is no permission node {@code dash.maintenance.bypass} on a mod server, and the
 * mod loaders give no portable pre-login hook, so a non-staff player who passes the whitelist is disconnected right after
 * joining (with the maintenance message) instead of before. Staff who are not operators and not on the whitelist cannot get
 * past the whitelist (vanilla lets operators in without a whitelist entry).
 */
final class ModMaintenancePlatform implements MaintenancePlatform {
    private final MinecraftServer server;
    private final BiPredicate<String, String> linkedPlayer;
    private final Object motdLock = new Object();
    private String original;
    private String shown;

    ModMaintenancePlatform(MinecraftServer server, BiPredicate<String, String> linkedPlayer) {
        this.server = server;
        this.linkedPlayer = linkedPlayer;
    }

    void close() {
        setMotdOverride(null);
    }

    // ------------------------------------------------------------------ platform

    @Override
    public boolean whitelistEnabled() {
        Boolean on = ModOperations.onServer(server, () -> server.getPlayerList().isUsingWhitelist(), Boolean.FALSE);
        return on != null && on;
    }

    @Override
    public void setWhitelist(boolean on) {
        ModOperations.onServer(server, () -> {
            server.setUsingWhitelist(on);
            return Boolean.TRUE;
        }, Boolean.FALSE);
    }

    @Override
    public String currentMotd() {
        synchronized (motdLock) {
            if (original != null) {
                return original;
            }
        }
        String motd = ModOperations.onServer(server, () -> server.getMotd(), "");
        return motd == null ? "" : motd;
    }

    @Override
    public void setMotdOverride(String text) {
        synchronized (motdLock) {
            if (text == null || text.isBlank()) {
                if (original != null) {
                    String restore = original;
                    String mine = shown;
                    original = null;
                    shown = null;
                    ModOperations.onServer(server, () -> {
                        // Only put the old text back when it is still ours; an administrator may have changed it since.
                        if (mine != null && mine.equals(server.getMotd())) {
                            server.setMotd(restore);
                        }
                        return Boolean.TRUE;
                    }, Boolean.FALSE);
                }
                return;
            }
            String next = ModOperations.colours(ModOperations.clean(text, 300));
            if (original == null) {
                String current = ModOperations.onServer(server, () -> server.getMotd(), "");
                original = current == null ? "" : current;
            }
            shown = next;
            ModOperations.onServer(server, () -> {
                server.setMotd(next);
                return Boolean.TRUE;
            }, Boolean.FALSE);
        }
    }

    @Override
    public List<Person> onlinePlayers() {
        List<Person> fallback = List.of();
        return ModOperations.onServer(server, () -> {
            List<Person> out = new ArrayList<>();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                out.add(new Person(player.getName().getString(), player.getStringUUID()));
            }
            return out;
        }, fallback);
    }

    @Override
    public boolean isStaff(String name, String uuid, boolean linkedPlayersStay) {
        ServerPlayer player = ModOperations.onServer(server, () -> {
            if (uuid != null && !uuid.isBlank()) {
                try {
                    ServerPlayer byId = server.getPlayerList().getPlayer(UUID.fromString(uuid));
                    if (byId != null) {
                        return byId;
                    }
                } catch (IllegalArgumentException ex) {
                    // fall through to the name
                }
            }
            return name == null ? null : server.getPlayerList().getPlayerByName(name);
        }, null);
        return staff(player, name, uuid, linkedPlayersStay);
    }

    private boolean staff(ServerPlayer player, String name, String uuid, boolean linkedPlayersStay) {
        if (player != null && player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            return true;
        }
        return linkedPlayersStay && linkedPlayer.test(name, uuid);
    }

    @Override
    public void kick(String name, String message) {
        Component reason = ModOperations.text(message, 200);
        ModOperations.onServer(server, () -> {
            ServerPlayer player = server.getPlayerList().getPlayerByName(name);
            if (player != null) {
                player.connection.disconnect(reason);
            }
            return Boolean.TRUE;
        }, Boolean.FALSE);
    }

    @Override
    public void announce(String chat) {
        Component line = ModOperations.text(chat, 300);
        if (server.isRunning()) {
            server.execute(() -> server.getPlayerList().broadcastSystemMessage(line, false));
        }
    }

    // ------------------------------------------------------------------ join hook

    /** A player has joined (server thread): refuse non-staff while maintenance is on. */
    void onJoin(ServerPlayer player) {
        MaintenanceEngine engine = MaintenanceEngine.Holder.current();
        if (engine == null || !engine.active()) {
            return;
        }
        String name = player.getName().getString();
        if (staff(player, name, player.getStringUUID(), engine.settings().linkedStay())) {
            return;
        }
        player.connection.disconnect(ModOperations.text(engine.loginMessage(), 200));
    }
}

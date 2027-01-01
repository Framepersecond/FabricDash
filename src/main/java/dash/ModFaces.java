package dash;

import dash.modules.ModuleFaces;
import dash.modules.ModuleFaces.Face;
import dash.modules.ModulePlatform;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Other names and skins on NeoForge and Fabric. The server keeps the real ones; only what goes to other players is changed. */
final class ModFaces {
    private final MinecraftServer server;
    private final ModulePlatform.Listener engine;
    private final ModRanks ranks;
    /** Shows a player anew to another one. */
    private final BiConsumer<ServerPlayer, ServerPlayer> again;
    private final ModuleFaces faces = new ModuleFaces(ClientboundPlayerInfoUpdatePacket.class, ModModulePlatform::component, m -> FabricDash.LOGGER.warn("[Modules] {}", m));
    private final Map<UUID, String[]> nicks = new HashMap<>();
    private final Map<UUID, String[]> skins = new HashMap<>();

    ModFaces(MinecraftServer server, ModulePlatform.Listener engine, ModRanks ranks, BiConsumer<ServerPlayer, ServerPlayer> again) {
        this.server = server;
        this.engine = engine;
        this.ranks = ranks;
        this.again = again;
    }

    void nick(ServerPlayer p, Map<String, Object> v) {
        change(p, nicks, v == null ? null : new String[]{String.valueOf(v.get("name")), String.valueOf(v.get("shown"))});
    }

    void skin(ServerPlayer p, Map<String, Object> v) {
        change(p, skins, v == null ? null : new String[]{String.valueOf(v.get("value")), String.valueOf(v.get("signature"))});
    }

    private void change(ServerPlayer p, Map<UUID, String[]> where, String[] now) {
        UUID id = p.getUUID();
        if (now == null ? where.remove(id) == null : java.util.Arrays.equals(where.put(id, now), now)) {
            return;
        }
        String before = name(id);
        String[] nick = nicks.get(id);
        String[] skin = skins.get(id);
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            watch(other);
        }
        faces.put(id, nick == null && skin == null ? null : new Face(p.getScoreboardName(), nick == null ? "" : nick[0], nick == null ? "" : nick[1], skin == null ? null : skin[0], skin == null ? null : skin[1]));
        ranks.renamed(p, before, name(id));
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (other != p) {
                again.accept(p, other);
            }
        }
    }

    /** The name others see above the head, or null. */
    String name(UUID id) {
        Face f = faces.get(id);
        return f == null || f.name().isEmpty() ? null : f.name();
    }

    private void watch(ServerPlayer viewer) {
        faces.knows(viewer.getUUID(), engine.knows(viewer.getUUID()));
        faces.watch(viewer.getUUID(), viewer.connection);
    }

    void joined(ServerPlayer p) {
        if (!faces.all().isEmpty()) {
            watch(p);
            renew(p); // the game has sent the list already
        }
    }

    /** Someone may see the real names now, or no longer. */
    void check() {
        if (!faces.all().isEmpty()) {
            for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
                if (faces.knows(viewer.getUUID(), engine.knows(viewer.getUUID()))) {
                    renew(viewer);
                }
            }
        }
    }

    private void renew(ServerPlayer viewer) {
        for (UUID id : faces.all().keySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null && p != viewer) {
                again.accept(p, viewer);
            }
        }
    }

    void left(ServerPlayer p) {
        nicks.remove(p.getUUID());
        skins.remove(p.getUUID());
        String name = name(p.getUUID());
        if (name != null) {
            ranks.renamed(p, name, null);
        }
        faces.forget(p.getUUID());
    }

    void stop() {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            faces.unwatch(p.connection);
        }
    }
}

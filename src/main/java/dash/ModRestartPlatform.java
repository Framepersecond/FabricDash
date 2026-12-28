package dash;

import dash.restart.RestartPlatform;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Mod adapter of the restart module: warnings in chat and as titles, and the restart through the same call the panel's
 * restart button uses ({@code server.halt(false)}, a moment later from the mod scheduler). Honest limit, as with the button:
 * the mod can stop the server but cannot start it again; the server only comes back when its launcher script, service or
 * host restarts it after the stop.
 */
final class ModRestartPlatform implements RestartPlatform {
    private final MinecraftServer server;
    private final Supplier<dash.data.IntelligenceManager.MaintenanceWindow> window;

    ModRestartPlatform(MinecraftServer server, Supplier<dash.data.IntelligenceManager.MaintenanceWindow> window) {
        this.server = server;
        this.window = window;
    }

    @Override
    public int onlinePlayers() {
        return ModOperations.onServer(server, () -> server.getPlayerList().getPlayers().size(), 0);
    }

    @Override
    public void announce(String chat, String title, String subtitle) {
        if (!server.isRunning()) {
            return;
        }
        Component line = ModOperations.text(chat, 300);
        boolean showTitle = title != null && !title.isBlank();
        Component shownTitle = showTitle ? ModOperations.text(title, 100) : null;
        Component shownSubtitle = ModOperations.text(subtitle == null ? "" : subtitle, 100);
        server.execute(() -> {
            server.getPlayerList().broadcastSystemMessage(line, false);
            if (showTitle) {
                for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                    try {
                        player.connection.send(new ClientboundSetTitlesAnimationPacket(6, 40, 12));
                        player.connection.send(new ClientboundSetSubtitleTextPacket(shownSubtitle));
                        player.connection.send(new ClientboundSetTitleTextPacket(shownTitle));
                    } catch (RuntimeException ex) {
                        // a player who just left: nothing to tell
                    }
                }
            }
        });
    }

    @Override
    public boolean restart(String actor) {
        FabricDash mod = FabricDash.getInstance();
        ScheduledExecutorService scheduler = mod == null ? null : mod.getScheduler();
        if (scheduler == null || scheduler.isShutdown() || !server.isRunning()) {
            return false;
        }
        try {
            scheduler.schedule(() -> {
                WebActionLogger.log("RESTART", "Server restart initiated by the restart module (" + actor + ")",
                        actor == null || actor.isBlank() ? null : actor, null);
                dash.restart.NeoDashRestart.request();
                server.halt(false);
            }, 1L, TimeUnit.SECONDS);
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    @Override
    public Optional<QuietWindow> suggestedWindow() {
        try {
            dash.data.IntelligenceManager.MaintenanceWindow w = window.get();
            return w == null ? Optional.empty() : Optional.of(new QuietWindow(w.day(), w.hour(), w.confidence(), w.message()));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }
}

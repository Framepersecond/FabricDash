package dash;

import dash.data.IntelligenceManager;
import dash.lag.LagCollector;
import dash.maintenance.MaintenancePlatform;
import dash.restart.RestartPlatform;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

/**
 * Installs the mod side of the operations modules (restart countdown, maintenance mode, lag detective) next to the feature
 * modules; the update manager backend is installed by the web server itself (it is needed before the MCP service exists).
 * Called by {@code AdminWebServer.startFeatures()} / {@code stopFeatures()}. The classes are identical in ForgeDash and
 * FabricDash: everything loader specific reaches them through the vanilla server (the join hook in the main class calls
 * {@link #onPlayerJoin(ServerPlayer)}).
 */
final class ModOperations {
    private static final long SYNC_TIMEOUT_SECONDS = 10;

    private static ModRestartPlatform restart;
    private static ModMaintenancePlatform maintenance;
    private static ModLagCollector lag;
    private static ModChatModeration chat;
    private static ModGdprPlatform gdpr;
    private static ModCommunityPlatform community;
    private static ModQolPlatform qol;
    private static ModPlayerEditPlatform playerEdit;

    private ModOperations() {
    }

    static synchronized void install(MinecraftServer server, IntelligenceManager intelligence, BiPredicate<String, String> linkedPlayer,
            Supplier<List<dash.gdpr.PanelAccountsProvider.Account>> panelAccounts,
            Supplier<dash.data.AutopilotEngine> autopilot) {
        uninstall();
        restart = new ModRestartPlatform(server, intelligence::maintenanceWindow);
        RestartPlatform.Holder.install(restart);
        maintenance = new ModMaintenancePlatform(server, linkedPlayer);
        MaintenancePlatform.Holder.install(maintenance);
        lag = new ModLagCollector(server);
        LagCollector.Holder.install(lag);
        chat = new ModChatModeration(server);
        dash.chatmod.ChatPlatform.Holder.install(chat);
        gdpr = new ModGdprPlatform(server, panelAccounts);
        dash.gdpr.GdprPlatform.Holder.install(gdpr);
        community = new ModCommunityPlatform(server, autopilot);
        dash.community.CommunityPlatform.Holder.install(community);
        qol = new ModQolPlatform(server);
        dash.qol.QolPlatform.Holder.install(qol);
        playerEdit = new ModPlayerEditPlatform(server);
        dash.playeredit.PlayerEditPlatform.Holder.install(playerEdit);
    }

    static synchronized void uninstall() {
        if (restart != null) {
            RestartPlatform.Holder.uninstall(restart);
            restart = null;
        }
        if (maintenance != null) {
            MaintenancePlatform.Holder.uninstall(maintenance);
            maintenance.close();
            maintenance = null;
        }
        if (lag != null) {
            LagCollector.Holder.uninstall(lag);
            lag = null;
        }
        if (chat != null) {
            dash.chatmod.ChatPlatform.Holder.uninstall(chat);
            chat = null;
        }
        if (gdpr != null) {
            dash.gdpr.GdprPlatform.Holder.uninstall(gdpr);
            gdpr = null;
        }
        if (community != null) {
            dash.community.CommunityPlatform.Holder.uninstall(community);
            community = null;
        }
        if (qol != null) {
            dash.qol.QolPlatform.Holder.uninstall(qol);
            qol = null;
        }
        if (playerEdit != null) {
            dash.playeredit.PlayerEditPlatform.Holder.uninstall(playerEdit);
            playerEdit = null;
        }
    }

    /** Called by the main class when a player has joined (server thread): maintenance mode may refuse the login. */
    static void onPlayerJoin(ServerPlayer player) {
        ModMaintenancePlatform platform;
        synchronized (ModOperations.class) {
            platform = maintenance;
        }
        if (platform != null) {
            platform.onJoin(player);
        }
        ModChatModeration moderation = chatModeration();
        if (moderation != null) {
            moderation.joined(player);
        }
        // staff see what waits for them (a few seconds later, when the join messages are gone)
        ModCmd.onJoin(player);
        ModCommunityPlatform communityPlatform;
        synchronized (ModOperations.class) {
            communityPlatform = community;
        }
        if (communityPlatform != null) {
            communityPlatform.joined(player);
        }
    }

    /** The chat moderation adapter while the feature modules run (null otherwise); the loader chat events call it. */
    static synchronized ModChatModeration chatModeration() {
        return chat;
    }

    // ------------------------------------------------------------------ helpers shared by the adapters

    /** Text for a chat line, title or kick screen: control characters and section signs removed, {@code &} codes turned into colours. */
    static Component text(String text, int max) {
        return Component.literal(colours(clean(text, max)));
    }

    static String clean(String text, int max) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(Math.min(text.length(), max));
        for (int i = 0; i < text.length() && out.length() < max; i++) {
            char c = text.charAt(i);
            out.append(c == '\n' ? c : Character.isISOControl(c) || c == '§' ? ' ' : c);
        }
        return out.toString();
    }

    /** {@code &a} style codes to section sign codes (the client renders those in chat, titles and the server list). */
    static String colours(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '&' && i + 1 < text.length() && "0123456789abcdefklmnorABCDEFKLMNOR".indexOf(text.charAt(i + 1)) >= 0) {
                out.append('§').append(Character.toLowerCase(text.charAt(i + 1)));
                i++;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** "Fabric" or "NeoForge", detected from the classes present (the same code runs in both mods). */
    static String loaderName() {
        return fabric() ? "Fabric" : "NeoForge";
    }

    /** True on a Fabric server (the Fabric loader classes exist), false on NeoForge. */
    static boolean fabric() {
        try {
            Class.forName("net.fabricmc.loader.api.FabricLoader", false, ModOperations.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError ex) {
            return false;
        }
    }

    /** Runs the task on the server thread and waits a bounded time for it; the fallback when that is not possible. */
    static <T> T onServer(MinecraftServer server, Callable<T> task, T fallback) {
        if (server == null) {
            return fallback;
        }
        try {
            if (server.isSameThread()) {
                return task.call();
            }
            if (!server.isRunning()) {
                return fallback;
            }
            CompletableFuture<T> future = new CompletableFuture<>();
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

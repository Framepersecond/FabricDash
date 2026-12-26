package dash;

import dash.guide.GuideFacts;
import net.minecraft.server.MinecraftServer;

/**
 * What only the running mod server can tell the setup guide: whether the server whitelist is on, how many Discord webhooks are
 * configured and whether a linked NeoDash restarts the server. A mod server has no restart script of its own (a restart stops the
 * server and the host starts it again), so apart from the NeoDash bridge the restart path is reported as unknown.
 */
final class ModGuideFacts implements GuideFacts {
    private final MinecraftServer server;

    ModGuideFacts(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public Boolean whitelistEnforced() {
        return ModOperations.onServer(server, () -> server.getPlayerList().isUsingWhitelist(), null);
    }

    @Override
    public int discordWebhooks() {
        DiscordWebhookManager manager = FabricDash.getDiscordWebhookManager();
        return manager == null ? -1 : manager.getWebhooks().size();
    }

    @Override
    public String restartMode() {
        FabricConfig config = FabricDash.getConfig();
        String url = config == null ? "" : config.getString("bridge.restart_url", "");
        return dash.restart.RestartMode.BRIDGE.equals(dash.restart.RestartMode.detect(url, "", null)) ? dash.restart.RestartMode.BRIDGE : "";
    }
}

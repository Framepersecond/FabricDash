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

    @Override
    public void whitelist(boolean on) {
        ModOperations.onServer(server, () -> {
            server.setUsingWhitelist(on);
            return null;
        }, null);
    }

    @Override
    public int backupHours() {
        dash.data.BackupManager m = FabricDash.getBackupManager();
        return m == null ? -1 : m.getScheduleHours();
    }

    @Override
    public void backupHours(int hours) {
        dash.data.BackupManager m = FabricDash.getBackupManager();
        if (hours == 0) {
            m.stopSchedule();
        } else {
            m.startSchedule(hours);
        }
    }

    @Override
    public String menu() {
        return FeatureFlags.setupProfile();
    }

    @Override
    public void menu(String profile) {
        FeatureFlags.applySetupPreset(profile);
    }

    @Override
    public java.util.Map<String, Boolean> menuFlags() {
        java.util.Map<String, Boolean> out = new java.util.LinkedHashMap<>();
        for (String id : FeatureFlags.IDS) {
            out.put(id, FeatureFlags.configured(id));
        }
        out.put("advanced", FeatureFlags.configured("advanced"));
        return out;
    }

    @Override
    public boolean webhookAllowed(String url) {
        return dash.security.DiscordWebhookPolicy.isAllowed(url);
    }

    @Override
    public boolean addWebhook(String url, java.util.List<String> events) {
        DiscordWebhookManager m = FabricDash.getDiscordWebhookManager();
        java.util.List<DiscordWebhookManager.WebhookEntry> all = new java.util.ArrayList<>(m.getWebhooks());
        if (all.stream().anyMatch(w -> w.url().equals(url))) {
            return false;
        }
        all.add(new DiscordWebhookManager.WebhookEntry(url, events));
        m.saveWebhooks(all);
        return true;
    }

    @Override
    public void removeWebhook(String url) {
        DiscordWebhookManager m = FabricDash.getDiscordWebhookManager();
        m.saveWebhooks(m.getWebhooks().stream().filter(w -> !w.url().equals(url)).toList());
    }
}

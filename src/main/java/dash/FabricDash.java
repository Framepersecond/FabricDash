package dash;

import dash.bridge.ConsoleCatcher;
import dash.bridge.BridgeSecurity;
import dash.data.AuditDataManager;
import dash.data.BackupManager;
import dash.data.GlobalSettingsManager;
import dash.data.GuardianDataManager;
import dash.data.PlayerDataManager;
import dash.data.ScheduledTaskManager;
import dash.security.FilePermissions;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

public class FabricDash implements DedicatedServerModInitializer {

    public static final String MOD_ID = "fabricdash";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static FabricDash instance;
    private static MinecraftServer server;
    private static FabricConfig config;

    private AdminWebServer webServer;
    private static StatsCollector statsCollector;
    private static PlayerDataManager playerDataManager;
    private static BackupManager backupManager;
    private static RegistrationManager registrationManager;
    private static RegistrationApprovalManager registrationApprovalManager;
    private static DiscordWebhookManager discordWebhookManager;
    private static AuditDataManager auditDataManager;
    private static ScheduledTaskManager scheduledTaskManager;
    private static GithubUpdater githubUpdater;
    private static GlobalSettingsManager globalSettingsManager;
    private static GuardianDataManager guardianDataManager;
    private static int webPort;

    private ScheduledExecutorService scheduler;
    private ScheduledFuture<?> updaterFuture;

    @Override
    public void onInitializeServer() {
        instance = this;

        // Load config
        config = new FabricConfig(getConfigDir().resolve("config.yml"));
        config.saveDefaultConfig();
        config.reload();

        // Set defaults if missing
        setDefaultIfAbsent("bridge.enabled", "true");
        setDefaultIfAbsent("bridge.secret", "");
        setDefaultIfAbsent("bridge.master_url", "");
        setDefaultIfAbsent("server-ip", "");
        setDefaultIfAbsent("ssl-enabled", "false");
        setDefaultIfAbsent("panel-url", "");
        setDefaultIfAbsent("report-url", "");
        setDefaultIfAbsent("proxy.trust-forwarded-headers", "false");
        setDefaultIfAbsent("proxy.client-ip", "auto");
        setDefaultIfAbsent("public-site.enabled", "false");
        setDefaultIfAbsent("public-site.port", "8081");
        setDefaultIfAbsent("public-site.bind", "127.0.0.1");
        setDefaultIfAbsent("public-site.also-on-panel", "false");
        setDefaultIfAbsent("public-site.title", "");
        setDefaultIfAbsent("public-site.tagline", "");
        setDefaultIfAbsent("public-site.base-url", "");
        setDefaultIfAbsent("discord.webhook_url", "");
        setDefaultIfAbsent("autopilot.mode", "SUGGEST");
        setDefaultIfAbsent("autopilot.min-confidence", "90");
        setDefaultIfAbsent("autopilot.max-actions-per-day", "3");
        setDefaultIfAbsent("autopilot.cooldown-minutes", "15");
        setDefaultIfAbsent("autopilot.allow-restart", "false");
        setDefaultIfAbsent("autopilot.quiet-hours", "");
        setDefaultIfAbsent("autopilot.reject-snooze", "24h");
        setDefaultIfAbsent("notifications.ingame.autopilot", "true");
        setDefaultIfAbsent("updater.github-repo", "Framepersecond/FabricDash");
        ensureSecureBridgeSecret();
        migrateBetaFlags();
        config.save();
        FilePermissions.ownerReadWrite(getConfigDir().resolve("config.yml"));

        webPort = config.getInt("port", 8080);
        WebActionLogger.init();

        if (config.getBoolean("bridge.enabled", true)) {
            ConsoleCatcher.register();
            LOGGER.info("NeoBridge mode enabled.");
        }

        logStartupBetaBanner();

        // Register commands
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                DashCommand.register(dispatcher));

        // Server lifecycle events
        ServerLifecycleEvents.SERVER_STARTED.register(this::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(this::onServerStopping);
        ServerTickEvents.END_SERVER_TICK.register(FreezeManager::handleTick);
        ServerTickEvents.END_SERVER_TICK.register(minecraftServer -> ModModulePlatform.serverTick());
        GuardianFabricEvents.register();
        ServerPlayConnectionEvents.JOIN.register((handler, sender, minecraftServer) -> {
            if (playerDataManager != null) {
                playerDataManager.onPlayerJoin(
                        handler.player.getUUID(),
                        handler.player.getName().getString(),
                        extractPlayerIp(handler));
            }
            ModOperations.onPlayerJoin(handler.player);
        });
        // Chat moderation: Fabric can allow or refuse a message but not rewrite it; a message that would only be censored is
        // refused and the censored text is sent as a server line instead.
        net.fabricmc.fabric.api.message.v1.ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) -> {
            ModChatModeration moderation = ModOperations.chatModeration();
            String text = message.signedContent();
            dash.chatmod.ChatEngine.Verdict verdict = moderation == null ? null : moderation.check(sender, text, false);
            if (verdict != null && !verdict.allowed()) {
                return false;
            }
            boolean changed = verdict != null && verdict.changed(text);
            if (ModModulePlatform.chat(sender, changed ? verdict.text() : text)) {
                return false;
            }
            if (changed) {
                moderation.rebroadcast(sender, verdict.text());
                return false;
            }
            return true;
        });
        // Only the commands that carry a signed chat message reach this event (/msg, /tell, /w, /say, /me, /teammsg).
        net.fabricmc.fabric.api.message.v1.ServerMessageEvents.ALLOW_COMMAND_MESSAGE.register((message, source, params) -> {
            ModChatModeration moderation = ModOperations.chatModeration();
            if (moderation == null || !moderation.filterCommands() || source.getPlayer() == null) {
                return true;
            }
            String text = message.signedContent();
            dash.chatmod.ChatEngine.Verdict verdict = moderation.check(source.getPlayer(), text, true);
            return verdict == null || (verdict.allowed() && !verdict.changed(text));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, minecraftServer) -> {
            if (playerDataManager != null) {
                playerDataManager.onPlayerQuit(
                        handler.player.getUUID(),
                        handler.player.getName().getString());
            }
            FreezeManager.onDisconnect(handler.player.getUUID());
        });
    }

    /**
     * Intelligence, Maintenance and Guardian left the beta in 5.0. Installs that never opted in had them switched off
     * only because of the beta gate, so switch them on once (except for the minimal setup profile) and drop the key.
     */
    private void migrateBetaFlags() {
        if (!config.contains("beta.enabled")) return;
        boolean minimal = "minimal".equals(config.getString("setup.profile", "full"));
        if (!minimal && !config.getBoolean("beta.enabled", false)) {
            for (String id : new String[]{"intelligence", "maintenance", "guardian"}) {
                config.set("features." + id + ".enabled", true);
            }
        }
        config.set("beta.enabled", null);
    }

    private void ensureSecureBridgeSecret() {
        String secret = config.getString("bridge.secret", "").trim();
        if (secret.isBlank() || "your-super-secret-key".equals(secret)) {
            config.set("bridge.secret", BridgeSecurity.generateSecret());
            LOGGER.warn("Generated a new random NeoBridge secret because the configured value was empty or insecure.");
        }
    }

    private void onServerStarted(MinecraftServer minecraftServer) {
        server = minecraftServer;

        // Publish the read-only API as soon as the server exists. This is
        // independent of the HTTP API, so other mods can integrate in process
        // without any network surface being opened.
        dash.api.DashApiProvider.install(new dash.api.ModReadApi());
        dash.rotation.WebhookStore.Holder.install(ModWebhookStore.INSTANCE);
        scheduler = Executors.newScheduledThreadPool(2, r -> {
            Thread t = new Thread(r, "FabricDash-Scheduler");
            t.setDaemon(true);
            return t;
        });

        playerDataManager = new PlayerDataManager(getDataDir());
        backupManager = new BackupManager(getDataDir(), getServerRootDirectory().toPath(), config);
        registrationManager = new RegistrationManager();
        registrationApprovalManager = new RegistrationApprovalManager();
        auditDataManager = new AuditDataManager(getDataDir());
        discordWebhookManager = new DiscordWebhookManager(config, LOGGER);
        scheduledTaskManager = new ScheduledTaskManager(minecraftServer, getDataDir());
        githubUpdater = new GithubUpdater(getDataDir(), LOGGER, getModVersion());
        globalSettingsManager = new GlobalSettingsManager(getDataDir());
        guardianDataManager = new GuardianDataManager(getDataDir(), command -> CompletableFuture.runAsync(command),
                message -> LOGGER.warn(message));

        for (var p : minecraftServer.getPlayerList().getPlayers()) {
            playerDataManager.onPlayerJoin(
                    p.getUUID(),
                    p.getName().getString(),
                    p.connection != null ? extractPlayerIp(p.connection) : "Unknown");
        }

        WebActionLogger.setAuditManager(auditDataManager);
        WebActionLogger.setDiscordWebhookManager(discordWebhookManager);

        // The internal Dash AI is gone: remove its stored provider key once (and leave one audit line).
        java.util.List<String> removedAiFiles = dash.mcp.LegacyAiCleanup.removeProviderSecrets(getDataDir());
        if (!removedAiFiles.isEmpty()) {
            WebActionLogger.log("AI_REMOVED", dash.mcp.LegacyAiCleanup.auditDetail(removedAiFiles, getDataDir()));
        }
        if (config.getSectionKeys("features").contains("ai")) {
            config.set("features.ai", null);
            config.save();
        }

        statsCollector = new StatsCollector();
        statsCollector.start();

        dash.modules.ModulesModule.platform(tick -> new ModModulePlatform(minecraftServer, tick));
        webServer = new AdminWebServer(minecraftServer, webPort);
        webServer.start();
        // The Autopilot is optional: if it cannot start, the panel keeps running (the endpoints then answer 503).
        webServer.startAutopilot();
        // Feature modules (dash.feature) start last: their routes are already mounted, their jobs get a running panel.
        webServer.startFeatures();

        startUpdaterSchedule();

        if (!webServer.hasPortBindFailed()) {
            LOGGER.info("FabricDash Admin started on port {}", webPort);
        }

        if (discordWebhookManager != null) {
            discordWebhookManager.dispatchEmbed(
                    DiscordWebhookManager.EVENT_SERVER_START_STOP,
                    "Server Started", "The Minecraft server is now online.", 0x10B981);
        }
    }

    private void onServerStopping(MinecraftServer minecraftServer) {
        // Stop the web panel first. If any later step throws, the HTTP server must not stay online as a zombie that
        // still accepts connections but can no longer answer them. Every step is isolated for the same reason.
        shutdownStep("feature modules", () -> {
            if (webServer != null) webServer.stopFeatures();
        });
        shutdownStep("autopilot", () -> {
            if (webServer != null) webServer.stopAutopilot();
        });
        shutdownStep("web server", () -> {
            if (webServer != null) webServer.stop();
        });
        // Withdraw the API, so integrations stop seeing a handle bound to a
        // server that is going away.
        shutdownStep("api", dash.api.DashApiProvider::uninstall);
        shutdownStep("webhook store", () -> dash.rotation.WebhookStore.Holder.uninstall(ModWebhookStore.INSTANCE));
        shutdownStep("scheduled tasks", () -> {
            if (scheduledTaskManager != null) scheduledTaskManager.close();
        });
        shutdownStep("player data", () -> {
            if (playerDataManager != null) playerDataManager.close();
        });
        shutdownStep("audit data", () -> {
            if (auditDataManager != null) auditDataManager.close();
        });
        shutdownStep("global settings", () -> {
            if (globalSettingsManager != null) globalSettingsManager.close();
        });
        shutdownStep("guardian data", () -> {
            if (guardianDataManager != null) guardianDataManager.close();
        });
        shutdownStep("backups", () -> {
            if (backupManager != null) backupManager.stop();
        });
        shutdownStep("stats", () -> {
            if (statsCollector != null) statsCollector.stop();
        });
        shutdownStep("updater schedule", this::stopUpdaterSchedule);
        shutdownStep("scheduler", () -> {
            if (scheduler != null) {
                scheduler.shutdownNow();
            }
        });

        // Apply any staged update: replace the running jar with the staged file.
        shutdownStep("staged update", () -> {
            if (githubUpdater != null) {
                githubUpdater.applyUpdateOnShutdown();
            }
        });

        shutdownStep("discord notice", () -> {
            if (discordWebhookManager != null) {
                discordWebhookManager.dispatchEmbed(
                        DiscordWebhookManager.EVENT_SERVER_START_STOP,
                        "Server Stopped", "The Minecraft server has been shut down.", 0xF43F5E);
            }
        });

        LOGGER.info("FabricDash Admin stopped");
        server = null;
    }

    private static void shutdownStep(String name, Runnable step) {
        try {
            step.run();
        } catch (Throwable ex) {
            LOGGER.warn("Shutdown step '{}' failed: {}", name, ex.toString());
        }
    }

    private void logStartupBetaBanner() {
        StartupBanner.lines(dash.web.HtmlTemplate.dashVersion()).forEach(line -> LOGGER.info(line));
    }

    private void setDefaultIfAbsent(String path, String value) {
        if (config.getString(path, null) == null) {
            config.set(path, value);
        }
    }

    // --- Updater scheduling ---

    private void startUpdaterSchedule() {
        stopUpdaterSchedule();
        if (githubUpdater == null || !githubUpdater.isEnabled()) return;

        // Default interval comes from updater.check-interval-hours (1-168, default 2); the panel's saved interval wins.
        long defaultMinutes = githubUpdater.checkIntervalHours() * 60L;
        long intervalMinutes = defaultMinutes;
        if (globalSettingsManager != null) {
            String raw = globalSettingsManager.getGlobalSetting("update_interval_minutes", String.valueOf(defaultMinutes));
            try {
                intervalMinutes = Long.parseLong(raw);
            } catch (NumberFormatException ignored) {
            }
        }
        intervalMinutes = Math.max(20L, Math.min(10080L, intervalMinutes));

        // Shortly after startup, then every interval: an operator who restarts rarely still learns about releases early.
        updaterFuture = scheduler.scheduleAtFixedRate(this::runUpdaterScan,
                2L, intervalMinutes, TimeUnit.MINUTES);
        LOGGER.info("[Updater] Scheduled update scan every {} minutes.", intervalMinutes);
    }

    public void rescheduleUpdater() {
        startUpdaterSchedule();
    }

    private void stopUpdaterSchedule() {
        if (updaterFuture != null) {
            updaterFuture.cancel(false);
            updaterFuture = null;
        }
    }

    private void runUpdaterScan() {
        try {
            if (githubUpdater == null || !githubUpdater.isEnabled()) return;
            if (!githubUpdater.isUpdateAvailable()) return;
            if (githubUpdater.isUpdatePrepared()) return;
            LOGGER.info("[FabricDash] New version available. Auto-downloading update in the background...");
            boolean ok = githubUpdater.downloadUpdate();
            if (!ok) {
                LOGGER.warn("[FabricDash] Auto-download failed. You can retry from the admin panel under Updates.");
            }
        } catch (Exception ex) {
            LOGGER.warn("[Updater] Scheduled update scan failed: {}", ex.getMessage());
        }
    }

    private static String extractPlayerIp(ServerGamePacketListenerImpl handler) {
        if (handler == null || handler.player == null || handler.player.getIpAddress() == null) {
            return "Unknown";
        }
        String raw = handler.player.getIpAddress();
        if (raw == null || raw.isBlank()) {
            return "Unknown";
        }
        String ip = raw;
        if (ip.startsWith("/")) {
            ip = ip.substring(1);
        }
        int colon = ip.lastIndexOf(':');
        if (colon > 0) {
            String maybePort = ip.substring(colon + 1);
            if (maybePort.chars().allMatch(Character::isDigit)) {
                ip = ip.substring(0, colon);
            }
        }
        return ip;
    }

    // --- Static getters ---

    public static FabricDash getInstance() {
        return instance;
    }

    public static MinecraftServer getServer() {
        return server;
    }

    public static FabricConfig getConfig() {
        return config;
    }

    public static Path getConfigDir() {
        return FabricLoader.getInstance().getConfigDir().resolve(MOD_ID);
    }

    public static Path getDataDir() {
        return getConfigDir();
    }

    public static File getServerRootDirectory() {
        MinecraftServer activeServer = server;
        File fallback = new File(".").getAbsoluteFile();
        if (activeServer == null) {
            return fallback;
        }

        List<File> candidates = new ArrayList<>();
        try {
            candidates.add(activeServer.getServerDirectory().toFile());
        } catch (Exception ignored) {
        }
        try {
            Path worldRoot = activeServer.getWorldPath(LevelResource.ROOT);
            if (worldRoot != null) {
                File worldRootFile = worldRoot.toFile();
                if (worldRootFile != null) {
                    File parent = worldRootFile.getParentFile();
                    if (parent != null) {
                        candidates.add(parent);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        candidates.add(fallback);

        File best = fallback;
        int bestScore = Integer.MIN_VALUE;
        for (File candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            File absolute = candidate.getAbsoluteFile();
            int score = scoreServerRootCandidate(absolute);
            if (score > bestScore) {
                bestScore = score;
                best = absolute;
            }
        }
        return best;
    }

    private static int scoreServerRootCandidate(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) {
            return Integer.MIN_VALUE;
        }
        int score = 0;
        if (new File(dir, "server.properties").isFile()) {
            score += 50;
        }
        if (new File(dir, "mods").isDirectory()) {
            score += 25;
        }
        if (new File(dir, "config").isDirectory()) {
            score += 12;
        }
        if (new File(dir, "world").isDirectory()) {
            score += 10;
        }
        if (new File(dir, "ops.json").isFile()) {
            score += 6;
        }
        if (new File(dir, "whitelist.json").isFile()) {
            score += 4;
        }
        String[] children = dir.list();
        if (children != null) {
            score += Math.min(20, children.length);
        }
        return score;
    }

    public static String getModVersion() {
        return FabricLoader.getInstance().getModContainer(MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("unknown");
    }

    public ScheduledExecutorService getScheduler() {
        return scheduler;
    }

    public static StatsCollector getStatsCollector() {
        return statsCollector;
    }

    private static dash.api.ApiKeyStore apiKeyStore;

    /**
     * The read-only API key store, created on first use.
     *
     * <p>Deliberately a single instance: the store serialises its own writes,
     * so two instances over the same file could interleave and lose a key.
     */
    public static dash.api.ApiKeyStore getApiKeyStore() {
        if (apiKeyStore == null) {
            apiKeyStore = dash.api.ApiKeyStore.forFile(getDataDir().resolve("api-keys.txt"));
        }
        return apiKeyStore;
    }

    public static PlayerDataManager getPlayerDataManager() {
        return playerDataManager;
    }

    public static BackupManager getBackupManager() {
        return backupManager;
    }

    public static RegistrationManager getRegistrationManager() {
        return registrationManager;
    }

    public static RegistrationApprovalManager getRegistrationApprovalManager() {
        return registrationApprovalManager;
    }

    public static DiscordWebhookManager getDiscordWebhookManager() {
        return discordWebhookManager;
    }

    public static AuditDataManager getAuditDataManager() {
        return auditDataManager;
    }

    public static ScheduledTaskManager getScheduledTaskManager() {
        return scheduledTaskManager;
    }

    public static GithubUpdater getGithubUpdater() {
        return githubUpdater;
    }

    public static GlobalSettingsManager getGlobalSettingsManager() {
        return globalSettingsManager;
    }

    public static GuardianDataManager getGuardianDataManager() {
        return guardianDataManager;
    }

    public static int getWebPort() {
        return webPort;
    }

    public AdminWebServer getWebServer() {
        return webServer;
    }

    /** Called by /dash port command to change the port at runtime. */
    public void changeWebPort(int newPort) {
        webPort = newPort;
        config.set("port", String.valueOf(newPort));
        config.save();
        if (webServer != null) {
            webServer.rebindToPort(newPort);
        }
    }
}

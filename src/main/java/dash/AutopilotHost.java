package dash;

import dash.data.AutopilotEngine;
import dash.data.AutopilotModels;
import dash.data.AutopilotModels.ActionOutcome;
import dash.data.AutopilotModels.AutopilotEvent;
import dash.data.AutopilotModels.Evaluation;
import dash.data.AutopilotModels.Settings;
import dash.data.AutopilotNotifications;
import dash.data.IntelligenceManager;
import dash.web.AutopilotApi;
import dash.web.AutopilotUi;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Mod side of the Autopilot (identical in ForgeDash and FabricDash): creates the engine from the intelligence manager,
 * supplies the platform callbacks (log and artifacts come from the manager; configuration, runtime facts, notifications
 * and the restart are here) and owns the single daemon thread that evaluates every 60 seconds, starting 90 seconds
 * after the server came up. Nothing here needs the game thread except the in-game message, which hops over with
 * {@code server.execute}.
 */
public final class AutopilotHost {
    /** Config switch for the in-game message to online operators. */
    public static final String INGAME_KEY = "notifications.ingame.autopilot";
    private static final int INGAME_TEXT_LIMIT = 220;

    private final MinecraftServer server;
    private final FabricConfig config;
    private final AutopilotEngine engine;
    private final AutopilotNotifications notifications;
    private final Object configLock = new Object();
    private final long jvmStart;
    private final ExecutorService manual = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Dash-Autopilot-Manual");
        thread.setDaemon(true);
        return thread;
    });
    private volatile boolean closed;

    public AutopilotHost(MinecraftServer server, FabricConfig config, IntelligenceManager manager) {
        this.server = server;
        this.config = config;
        long start;
        try {
            start = ManagementFactory.getRuntimeMXBean().getStartTime();
        } catch (RuntimeException ex) {
            start = System.currentTimeMillis();
        }
        this.jvmStart = start;
        this.notifications = new AutopilotNotifications(this::sendDiscord, this::sendInGame, this::audit,
                null, () -> TimeUnit.MINUTES.toMillis(engineCooldownMinutes()));
        this.engine = manager.createAutopilotEngine(this::config, new HostRuntime(), notifications, this::restart);
    }

    public AutopilotEngine engine() {
        return engine;
    }

    /** Starts the evaluation thread; the first pass runs once the log has had time to settle. */
    public void start() {
        if (closed) return;
        engine.start();
        AutopilotUi.setPresenceSource(this::presence);
        FabricDash.LOGGER.info("[Autopilot] Watching the server log (mode {}).", engine.settings().mode());
    }

    /** Stops the thread and withdraws the presence source; safe to call twice. */
    public void close() {
        if (closed) return;
        closed = true;
        AutopilotUi.setPresenceSource(null);
        engine.close();
        manual.shutdownNow();
    }

    // ------------------------------------------------------------------ configuration

    /**
     * Reads a key at the moment of use. Reads and the web layer's writes share one lock, so the evaluation thread
     * never sees a half-written section. Without the Intelligence feature the Autopilot stays off.
     */
    private String config(String key, String fallback) {
        if (Settings.KEY_MODE.equals(key) && !FeatureFlags.enabled("intelligence")) return "OFF";
        synchronized (configLock) {
            try {
                return config.getString(key, fallback);
            } catch (RuntimeException ex) {
                return fallback;
            }
        }
    }

    private int engineCooldownMinutes() {
        return engine == null ? 15 : engine.settings().cooldownMinutes();
    }

    /** Writes validated {@code autopilot.*} values and saves once. Switching to OFF also cancels the queue at once. */
    public void applyConfig(Map<String, Object> values, String actor) {
        synchronized (configLock) {
            for (Map.Entry<String, Object> entry : values.entrySet()) {
                config.set(entry.getKey(), entry.getValue());
            }
            config.save();
        }
        Object mode = values.get(Settings.KEY_MODE);
        if (mode != null && AutopilotModels.Mode.OFF.name().equalsIgnoreCase(String.valueOf(mode))) {
            // Cancelling takes the engine lock, which an evaluation may hold: wait only briefly for it, so the answer
            // normally already shows the cancelled queue, but a long evaluation never blocks the web thread.
            try {
                Future<?> cancelled = manual.submit(() -> engine.cancelQueued("Autopilot was switched off by " + actor + "."));
                try {
                    cancelled.get(1, TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException | TimeoutException ignored) {
                    // the next evaluation cancels the queue anyway
                }
            } catch (RuntimeException ignored) {
                // closing: the next evaluation cancels the queue anyway
            }
        }
    }

    // ------------------------------------------------------------------ manual evaluation

    /** Runs one evaluation now on the helper thread and waits briefly; the page keeps polling when it takes longer. */
    public String runNow(String actor) {
        if (closed) return "Autopilot is shutting down.";
        if (engine.settings().mode() == AutopilotModels.Mode.OFF) return "Autopilot is off. Switch it on to check now.";
        Future<Evaluation> future;
        try {
            future = manual.submit(engine::evaluate);
        } catch (RuntimeException ex) {
            return "Autopilot is busy. Try again in a moment.";
        }
        try {
            Evaluation evaluation = future.get(8, TimeUnit.SECONDS);
            if (evaluation.skipped()) return evaluation.skipReason();
            long issues = evaluation.analysis().diagnoses().stream().filter(AutopilotEngine::isIssue).count();
            return issues == 0 ? "Check finished: no issues found." : "Check finished: "
                    + issues + (issues == 1 ? " issue" : " issues") + " found.";
        } catch (TimeoutException ex) {
            return "The check is still running. The page updates when it is done.";
        } catch (Exception ex) {
            return "The check could not run: " + (ex.getMessage() == null ? "internal error" : ex.getMessage());
        }
    }

    // ------------------------------------------------------------------ presence

    private AutopilotUi.Presence presence() {
        AutopilotModels.Status status = engine.status();
        boolean off = status.mode() == AutopilotModels.Mode.OFF;
        return new AutopilotUi.Presence(true, off ? 0 : status.openDiagnoses(), AutopilotApi.badgeCount(status),
                status.mode().name(), status.headline());
    }

    // ------------------------------------------------------------------ platform callbacks

    private final class HostRuntime implements AutopilotModels.RuntimeInfo {
        @Override
        public String bootId() {
            return String.valueOf(jvmStart);
        }

        @Override
        public long bootStartedAt() {
            return jvmStart;
        }

        @Override
        public boolean busy() {
            dash.data.BackupManager backups = FabricDash.getBackupManager();
            return backups != null && backups.isBusy();
        }

        @Override
        public int onlinePlayers() {
            try {
                return server.getPlayerList().getPlayers().size();
            } catch (RuntimeException ex) {
                return 0;
            }
        }

        @Override
        public java.util.OptionalDouble tps() {
            try {
                double mspt = server.getAverageTickTimeNanos() / 1_000_000.0;
                return java.util.OptionalDouble.of(Math.min(20.0, 1000.0 / Math.max(50.0, mspt)));
            } catch (RuntimeException | LinkageError ex) {
                return java.util.OptionalDouble.empty();
            }
        }

        @Override
        public OptionalLong usableDiskBytes() {
            try {
                return OptionalLong.of(FabricDash.getServerRootDirectory().getUsableSpace());
            } catch (RuntimeException ex) {
                return OptionalLong.empty();
            }
        }
    }

    /**
     * The panel's restart: the same call the restart button uses ({@code server.halt(false)} from the mod scheduler),
     * a few seconds ahead. The server comes back only when its launcher script loops, exactly like the button.
     */
    private ActionOutcome restart(String actor) {
        FabricDash mod = FabricDash.getInstance();
        ScheduledExecutorService scheduler = mod == null ? null : mod.getScheduler();
        if (closed || scheduler == null || scheduler.isShutdown()) return ActionOutcome.fail("The mod is shutting down.");
        try {
            server.execute(() -> server.getPlayerList().broadcastSystemMessage(
                    Component.literal("[Dash] Autopilot: server is restarting...").withStyle(ChatFormatting.YELLOW), false));
            scheduler.schedule(() -> {
                WebActionLogger.log("RESTART", "Server restart initiated by the Autopilot (" + actor + ")", actor, null);
                dash.restart.NeoDashRestart.request();
                server.halt(false);
            }, 5L, TimeUnit.SECONDS);
            return ActionOutcome.ok("Restart scheduled in 5 seconds.");
        } catch (RuntimeException ex) {
            return ActionOutcome.fail("Restart could not be scheduled: " + ex.getMessage());
        }
    }

    // ------------------------------------------------------------------ notifications

    private List<String> secrets() {
        List<String> secrets = new ArrayList<>();
        try {
            synchronized (configLock) {
                secrets.add(config.getString("bridge.secret", ""));
                secrets.add(config.getString("setup-discord-webhook-url", ""));
                secrets.add(config.getString("discord.webhook_url", ""));
            }
            DiscordWebhookManager hooks = FabricDash.getDiscordWebhookManager();
            if (hooks != null) hooks.getWebhooks().forEach(entry -> secrets.add(entry.url()));
        } catch (RuntimeException ignored) {
            // best effort: the pattern based redaction still runs
        }
        return secrets;
    }

    /** Secrets the web layer must never print (bridge secret, webhook URLs). */
    public List<String> redactionList() {
        return secrets();
    }

    private static String clean(String value, int max) {
        if (value == null) return "";
        StringBuilder out = new StringBuilder(Math.min(value.length(), max));
        for (int i = 0; i < value.length() && out.length() < max; i++) {
            char c = value.charAt(i);
            out.append(Character.isISOControl(c) || c == '§' ? ' ' : c);
        }
        return out.toString().trim();
    }

    private void sendDiscord(AutopilotEvent event) {
        DiscordWebhookManager hooks = FabricDash.getDiscordWebhookManager();
        if (hooks == null) return;
        List<String> secrets = secrets();
        String title = AutopilotApi.redact(clean("Autopilot · " + event.title(), 240), secrets);
        String text = AutopilotApi.redact(clean(event.message(), 1_800), secrets);
        hooks.dispatchEmbed(DiscordWebhookManager.EVENT_AUTOPILOT, title, text, color(event));
    }

    private static int color(AutopilotEvent event) {
        return switch (event.kind()) {
            case ACTION_EXECUTED, VERIFIED -> 0x10B981;
            case APPROVAL_NEEDED -> 0x3B82F6;
            case UNDO -> 0x94A3B8;
            case ESCALATION, ACTION_FAILED -> 0xF43F5E;
            default -> "critical".equalsIgnoreCase(event.severity()) ? 0xF43F5E : 0xF59E0B;
        };
    }

    /** One short chat line to online operators; {@code server.execute} keeps the player list on the server thread. */
    private void sendInGame(AutopilotEvent event) {
        Recipients view = new Recipients();
        if (!view.enabled || closed) return;
        String text = AutopilotApi.redact(clean(event.title() + (event.message().isBlank() ? "" : ": " + event.message()),
                INGAME_TEXT_LIMIT), secrets());
        ChatFormatting tone = switch (event.kind()) {
            case ACTION_EXECUTED, VERIFIED -> ChatFormatting.GREEN;
            case ESCALATION, ACTION_FAILED -> ChatFormatting.RED;
            default -> ChatFormatting.YELLOW;
        };
        server.execute(() -> {
            for (ServerPlayer online : server.getPlayerList().getPlayers()) {
                if (!view.wants(online)) continue;
                online.sendSystemMessage(Component.literal("[Dash] ").withStyle(ChatFormatting.AQUA)
                        .append(Component.literal("Autopilot · " + text).withStyle(tone)));
            }
        });
    }

    /** Recipient rules: the configured names of the in-game routing form, else every online operator. */
    private final class Recipients {
        final boolean enabled;
        final List<String> names;

        Recipients() {
            boolean on;
            List<String> recipients;
            synchronized (configLock) {
                on = config.getBoolean("notifications.ingame.enabled", true) && config.getBoolean(INGAME_KEY, true);
                recipients = config.getStringList("notifications.ingame.users");
            }
            this.enabled = on;
            this.names = recipients;
        }

        boolean wants(ServerPlayer player) {
            if (!names.isEmpty()) {
                String name = player.getName().getString();
                return names.stream().anyMatch(candidate -> candidate.equalsIgnoreCase(name));
            }
            return server.getPlayerList().isOp(player.nameAndId());
        }
    }

    private void audit(String actor, String action, String detail) {
        WebActionLogger.log(action == null ? "AUTOPILOT" : action.toUpperCase(Locale.ROOT), detail, actor, "");
    }
}

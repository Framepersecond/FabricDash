package dash;

import dash.data.IntelligenceManager;
import dash.feature.FeatureHost;
import dash.security.ConsoleCommandPolicy;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Mod implementation of {@link FeatureHost} (identical in ForgeDash and FabricDash): the platform services of the feature
 * modules on top of the mod configuration, the audit log, Discord, the server thread ({@code server.execute}) and the
 * Intelligence guardrails. Created by AdminWebServer; permission and main-admin checks are passed in so modules get
 * exactly the rules the panel itself applies.
 */
public final class FeatureHostImpl implements FeatureHost {
    private static final Pattern MODULE_ID = Pattern.compile("[a-z][a-z0-9-]{1,31}");
    private static final int INGAME_TEXT_LIMIT = 220;

    private final MinecraftServer server;
    private final FabricConfig config;
    private final IntelligenceManager intelligence;
    private final BiPredicate<String, String> permissions;
    private final Predicate<String> mainAdmins;
    private final Predicate<String> existingUsers;
    private final Object configLock = new Object();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Dash-Feature-Timer");
        thread.setDaemon(true);
        return thread;
    });

    public FeatureHostImpl(MinecraftServer server, FabricConfig config, IntelligenceManager intelligence,
            BiPredicate<String, String> permissions, Predicate<String> mainAdmins,
            Predicate<String> existingUsers) {
        this.existingUsers = existingUsers;
        this.server = server;
        this.config = config;
        this.intelligence = intelligence;
        this.permissions = permissions;
        this.mainAdmins = mainAdmins;
    }

    /** Stops the shared timer thread (called when the features stop). */
    public void close() {
        timer.shutdownNow();
    }

    // ------------------------------------------------------------------ configuration

    @Override
    public String configString(String key, String fallback) {
        synchronized (configLock) {
            return config.getString(key, fallback);
        }
    }

    @Override
    public boolean configBoolean(String key, boolean fallback) {
        synchronized (configLock) {
            return config.getBoolean(key, fallback);
        }
    }

    @Override
    public long configLong(String key, long fallback) {
        synchronized (configLock) {
            return config.getLong(key, fallback);
        }
    }

    @Override
    public void configSet(String key, Object value) {
        synchronized (configLock) {
            config.set(key, value);
            config.save();
        }
    }

    // ------------------------------------------------------------------ folders

    @Override
    public Path dataDir() {
        return FabricDash.getDataDir();
    }

    @Override
    public Path moduleDataDir(String moduleId) {
        if (moduleId == null || !MODULE_ID.matcher(moduleId).matches()) {
            throw new IllegalArgumentException("invalid module id");
        }
        Path dir = dataDir().resolve("features").resolve(moduleId);
        try {
            Files.createDirectories(dir);
        } catch (IOException ex) {
            warn("Could not create the data folder of feature module " + moduleId, ex);
        }
        return dir;
    }

    @Override
    public Path serverRoot() {
        return FabricDash.getServerRootDirectory().toPath();
    }

    // ------------------------------------------------------------------ audit and notifications

    @Override
    public void audit(String action, String detail, String actor) {
        audit(action, detail, actor, null);
    }

    @Override
    public void audit(String action, String detail, String actor, String clientIp) {
        WebActionLogger.log(action == null ? "FEATURE" : action.toUpperCase(Locale.ROOT), detail == null ? "" : detail,
                actor == null || actor.isBlank() ? null : actor, clientIp == null || clientIp.isBlank() ? null : clientIp);
    }

    @Override
    public void notifyStaff(String title, String message, Severity severity) {
        Severity level = severity == null ? Severity.INFO : severity;
        String cleanTitle = clean(title, 240);
        String cleanMessage = clean(message, 1_800);
        try {
            DiscordWebhookManager hooks = FabricDash.getDiscordWebhookManager();
            if (hooks != null) {
                int color = switch (level) {
                    case CRITICAL -> 0xF43F5E;
                    case WARNING -> 0xF59E0B;
                    default -> 0x3B82F6;
                };
                hooks.dispatchEmbed(DiscordWebhookManager.EVENT_AUDIT, cleanTitle, cleanMessage, color);
            }
        } catch (RuntimeException ex) {
            warn("Feature notification could not be sent to Discord", ex);
        }
        boolean ingame;
        List<String> names;
        synchronized (configLock) {
            ingame = config.getBoolean("notifications.ingame.enabled", true);
            names = config.getStringList("notifications.ingame.users");
        }
        if (!ingame) {
            return;
        }
        String line = clean(cleanTitle + (cleanMessage.isBlank() ? "" : ": " + cleanMessage), INGAME_TEXT_LIMIT);
        ChatFormatting tone = level == Severity.CRITICAL ? ChatFormatting.RED
                : level == Severity.WARNING ? ChatFormatting.YELLOW : ChatFormatting.GREEN;
        try {
            server.execute(() -> {
                for (ServerPlayer online : server.getPlayerList().getPlayers()) {
                    String name = online.getName().getString();
                    boolean wanted = names.isEmpty() ? server.getPlayerList().isOp(online.nameAndId())
                            : names.stream().anyMatch(candidate -> candidate.equalsIgnoreCase(name));
                    if (wanted) {
                        online.sendSystemMessage(Component.literal("[Dash] ").withStyle(ChatFormatting.AQUA)
                                .append(Component.literal(line).withStyle(tone)));
                    }
                }
            });
        } catch (RuntimeException ex) {
            warn("Feature notification could not be sent in game", ex);
        }
    }

    private static String clean(String value, int max) {
        if (value == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(Math.min(value.length(), max));
        for (int i = 0; i < value.length() && out.length() < max; i++) {
            char c = value.charAt(i);
            out.append(Character.isISOControl(c) || c == '§' ? ' ' : c);
        }
        return out.toString().trim();
    }

    // ------------------------------------------------------------------ scheduling

    @Override
    public void runOnServerThread(Runnable task) {
        try {
            server.execute(task);
        } catch (RuntimeException ex) {
            warn("A feature task could not be scheduled on the server thread", ex);
        }
    }

    @Override
    public void runLater(Runnable task, long delayMillis) {
        try {
            timer.schedule(() -> {
                try {
                    task.run();
                } catch (RuntimeException ex) {
                    warn("A delayed feature task failed", ex);
                }
            }, Math.max(0L, delayMillis), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException ignored) {
            // shutting down
        }
    }

    // ------------------------------------------------------------------ people and permissions

    @Override
    public boolean isMainAdmin(String user) {
        return user != null && !user.isBlank() && mainAdmins.test(user);
    }

    @Override
    public boolean userExists(String user) {
        return user != null && !user.isBlank() && existingUsers.test(user);
    }

    @Override
    public boolean hasPermission(String user, String permission) {
        return user != null && !user.isBlank() && permission != null && !permission.isBlank()
                && permissions.test(user, permission);
    }

    @Override
    public String currentUser() {
        String actor = WebActionLogger.currentActor();
        return actor == null ? "" : actor;
    }

    @Override
    public List<String> onlinePlayers() {
        List<String> names = new ArrayList<>();
        try {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                names.add(player.getName().getString());
            }
        } catch (RuntimeException ex) {
            // the player list is not available during shutdown: report nobody
        }
        return names;
    }

    // ------------------------------------------------------------------ guarded operations

    @Override
    public Guard checkGuardrails(String action, String user, String reason, Map<String, String> params) {
        IntelligenceManager.GuardDecision decision = intelligence.authorizeAction(action, user, reason,
                server == null ? 0 : server.getPlayerList().getPlayers().size(), params == null ? Map.of() : params);
        if (decision.allowed()) {
            return Guard.allow();
        }
        String message = decision.message() == null ? "" : decision.message();
        return new Guard(false, message, message.toLowerCase(Locale.ROOT).contains("reason is required"));
    }

    @Override
    public CommandResult runConsoleCommand(String command, String actor, String reason) {
        String text = command == null ? "" : command.trim();
        while (text.startsWith("/")) {
            text = text.substring(1).trim();
        }
        String problem = ConsoleCommandPolicy.problem(text);
        if (problem != null) {
            return new CommandResult(false, problem);
        }
        String extra = ConsoleCommandPolicy.requiredExtraPermission(text);
        if (!hasPermission(actor, "dash.web.console.command") || (extra != null && !hasPermission(actor, extra))) {
            audit("COMMAND_BLOCKED", "missing=" + (extra == null ? "dash.web.console.command" : extra) + " command="
                    + ConsoleCommandPolicy.maskForLog(text), actor);
            return new CommandResult(false, "This command needs the additional permission "
                    + (extra == null ? "dash.web.console.command" : extra) + ".");
        }
        Guard guard = checkGuardrails("command", actor, reason, Map.of("cmd", text));
        if (!guard.allowed()) {
            audit("ACTION_GUARDRAIL", "action=command actor=" + actor + " result=" + guard.message(), actor);
            return new CommandResult(false, guard.message());
        }
        final String finalText = text;
        runOnServerThread(() -> {
            ConsoleLogAppender.recordCommand(finalText);
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), finalText);
            WebActionLogger.log("COMMAND", "cmd=" + ConsoleCommandPolicy.maskForLog(finalText) + " via feature module",
                    actor == null || actor.isBlank() ? null : actor, null);
        });
        return new CommandResult(true, "Command sent.");
    }

    // ------------------------------------------------------------------ logging

    @Override
    public void info(String message) {
        FabricDash.LOGGER.info(message);
    }

    @Override
    public void warn(String message, Throwable error) {
        if (error == null) {
            FabricDash.LOGGER.warn(message);
        } else {
            FabricDash.LOGGER.warn(message, error);
        }
    }
}

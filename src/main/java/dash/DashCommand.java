package dash;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.ChatFormatting;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import dash.cmd.Line;
import dash.cmd.Palette;
import dash.cmd.StaffNotifier;
import dash.cmd.Tr;
import dash.cmd.Ui;
import dash.web.PublicReportLinks;

public class DashCommand {

    private DashCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        registerGuarded(dispatcher,
                Commands.literal("dash")
                        .executes(ctx -> ModCmd.run(ctx, ""))
                        .then(Commands.literal("help")
                                .executes(ctx -> ModCmd.run(ctx, "help")))
                        .then(Commands.literal("update")
                                .executes(DashCommand::handleUpdate))
                        .then(Commands.literal("ticket")
                                .executes(ctx -> openPlayerReportPage(ctx, false, "")))
                        .then(Commands.literal("report")
                                .executes(ctx -> openPlayerReportPage(ctx, true, ""))
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .executes(ctx -> openPlayerReportPage(ctx, true,
                                                StringArgumentType.getString(ctx, "player")))))
                        .then(Commands.literal("ui")
                                .executes(ctx -> handleIngameUi(ctx, "menu"))
                                .then(Commands.argument("action", StringArgumentType.word())
                                        .executes(ctx -> handleIngameUi(ctx, StringArgumentType.getString(ctx, "action")))))
                        .then(Commands.literal("port")
                                .requires(DashCommand::canUseOwnerCommands)
                                .then(Commands.argument("port", IntegerArgumentType.integer(1, 65535))
                                        .executes(DashCommand::handlePort)))
                        .then(Commands.literal("api")
                                .requires(DashCommand::canUseOwnerCommands)
                                .executes(ctx -> printApi(ctx, dash.api.ApiKeyCommands.usage()))
                                .then(Commands.literal("list")
                                        .executes(ctx -> printApi(ctx,
                                                dash.api.ApiKeyCommands.list(FabricDash.getApiKeyStore()))))
                                .then(Commands.literal("revoke")
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .executes(ctx -> handleApiRevoke(ctx,
                                                        StringArgumentType.getString(ctx, "id")))))
                                .then(Commands.literal("create")
                                        .then(Commands.argument("label", StringArgumentType.word())
                                                .executes(ctx -> handleApiCreate(ctx,
                                                        StringArgumentType.getString(ctx, "label"), "*", 0))
                                                // string(): scope ids contain a colon (server:read), which word() refuses; quote them.
                                                .then(Commands.argument("scopes", StringArgumentType.string())
                                                        .executes(ctx -> handleApiCreate(ctx,
                                                                StringArgumentType.getString(ctx, "label"),
                                                                StringArgumentType.getString(ctx, "scopes"), 0))
                                                        .then(Commands.argument("days", IntegerArgumentType.integer(0, 3650))
                                                                .executes(ctx -> handleApiCreate(ctx,
                                                                        StringArgumentType.getString(ctx, "label"),
                                                                        StringArgumentType.getString(ctx, "scopes"),
                                                                        IntegerArgumentType.getInteger(ctx, "days"))))))))
                        // Lock-out recovery for two-step verification: console and owner-level senders only.
                        .then(Commands.literal("2fa")
                                .requires(DashCommand::canUseOwnerCommands)
                                .executes(ctx -> handleTwoFactor(ctx, "", ""))
                                .then(Commands.literal("status")
                                        .executes(ctx -> handleTwoFactor(ctx, "status", "")))
                                .then(Commands.literal("reset")
                                        .then(Commands.argument("user", StringArgumentType.word())
                                                .executes(ctx -> handleTwoFactor(ctx, "reset",
                                                        StringArgumentType.getString(ctx, "user")))))
                                .then(Commands.literal("reset-all")
                                        .executes(ctx -> handleTwoFactor(ctx, "reset-all", "")))
                                .then(Commands.literal("policy")
                                        .then(Commands.literal("off")
                                                .executes(ctx -> handleTwoFactor(ctx, "policy", "off")))))
                        // Operations (Wave 3): restart countdown and schedule, maintenance mode, offsite backups, update manager.
                        .then(Commands.literal("restart")
                                .requires(DashCommand::canUseOwnerCommands)
                                .executes(ctx -> handleOps(ctx, "restart", ""))
                                .then(Commands.argument("args", StringArgumentType.greedyString())
                                        .executes(ctx -> handleOps(ctx, "restart", StringArgumentType.getString(ctx, "args")))))
                        .then(Commands.literal("maintenance")
                                .requires(DashCommand::canUseOwnerCommands)
                                .executes(ctx -> handleOps(ctx, "maintenance", ""))
                                .then(Commands.argument("args", StringArgumentType.greedyString())
                                        .executes(ctx -> handleOps(ctx, "maintenance", StringArgumentType.getString(ctx, "args")))))
                        .then(Commands.literal("offsite")
                                .requires(DashCommand::canUseOwnerCommands)
                                .executes(ctx -> handleOps(ctx, "offsite", ""))
                                .then(Commands.argument("args", StringArgumentType.greedyString())
                                        .executes(ctx -> handleOps(ctx, "offsite", StringArgumentType.getString(ctx, "args")))))
                        // The public website: where to find it (console and owners).
                        .then(Commands.literal("site")
                                .requires(DashCommand::canUseOwnerCommands)
                                .executes(ctx -> handleOps(ctx, "site", "")))
                        // Emergency switch for the panel IP allow-list: server console only (a locked-out admin always has it).
                        .then(Commands.literal("allowlist")
                                .requires(DashCommand::isConsoleSource)
                                .executes(ctx -> handleAllowList(ctx, ""))
                                .then(Commands.literal("status")
                                        .executes(ctx -> handleAllowList(ctx, "status")))
                                .then(Commands.literal("off")
                                        .executes(ctx -> handleAllowList(ctx, "off"))))
                        .then(Commands.literal("register")
                                .requires(DashCommand::canUseOwnerCommands)
                                .executes(DashCommand::handleRegisterSelf)
                                .then(Commands.argument("user", StringArgumentType.word())
                                        .executes(ctx -> handleRegisterTarget(ctx, null))
                                        .then(Commands.argument("rank", StringArgumentType.word())
                                                .executes(ctx -> handleRegisterTarget(ctx,
                                                        StringArgumentType.getString(ctx, "rank"))))))
                        // Everything else is the in-game hub of dash.cmd (tickets, whitelist, appeals, status, ...). A literal
                        // above always wins; this catch-all hands the rest of the line to the engine, which checks the rights of
                        // the panel account itself and offers tab completion that follows them.
                        .then(Commands.argument("line", StringArgumentType.greedyString())
                                .suggests((ctx, builder) -> ModCmd.suggest(ctx, builder))
                                .executes(ctx -> ModCmd.run(ctx, StringArgumentType.getString(ctx, "line"))))
        );
    }

    /**
     * Registers {@code /dash}. The server side of Brigadier offers the name of every child node when it completes a line, also
     * the ones the sender may not use. Each first-level literal is therefore wrapped so that it only completes for senders
     * that pass its own {@code requires}; the engine words come from {@link ModCmd#suggest} and follow the panel rights.
     */
    private static void registerGuarded(CommandDispatcher<CommandSourceStack> dispatcher, LiteralArgumentBuilder<CommandSourceStack> root) {
        LiteralCommandNode<CommandSourceStack> built = root.build();
        LiteralCommandNode<CommandSourceStack> guarded = new LiteralCommandNode<>(built.getLiteral(), built.getCommand(),
                built.getRequirement(), built.getRedirect(), built.getRedirectModifier(), built.isFork());
        // words that anybody may run but that only make sense for some senders are completed for those senders only
        java.util.Map<String, java.util.function.Predicate<CommandSourceStack>> offered = java.util.Map.of(
                "ticket", s -> s.getPlayer() != null,
                "report", s -> s.getPlayer() != null,
                "ui", s -> s.getPlayer() != null && canUseOwnerCommands(s),
                "update", DashCommand::canUseOwnerCommands);
        for (CommandNode<CommandSourceStack> child : built.getChildren()) {
            guarded.addChild(child instanceof LiteralCommandNode<CommandSourceStack> literal
                    ? new GuardedLiteral(literal, offered.getOrDefault(literal.getLiteral(), s -> true)) : child);
        }
        dispatcher.getRoot().addChild(guarded);
    }

    /** A literal that completes only for the senders that may run it. */
    private static final class GuardedLiteral extends LiteralCommandNode<CommandSourceStack> {
        private final java.util.function.Predicate<CommandSourceStack> offered;

        GuardedLiteral(LiteralCommandNode<CommandSourceStack> source, java.util.function.Predicate<CommandSourceStack> offered) {
            super(source.getLiteral(), source.getCommand(), source.getRequirement(), source.getRedirect(), source.getRedirectModifier(),
                    source.isFork());
            this.offered = offered;
            for (CommandNode<CommandSourceStack> child : source.getChildren()) {
                addChild(child);
            }
        }

        @Override
        public CompletableFuture<Suggestions> listSuggestions(CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
            return getRequirement().test(context.getSource()) && offered.test(context.getSource())
                    ? super.listSuggestions(context, builder) : Suggestions.empty();
        }
    }

    private static final java.util.Map<java.util.UUID, Long> REPORT_COOLDOWN = new java.util.concurrent.ConcurrentHashMap<>();

    private static void fail(CommandSourceStack source, Tr tr, String english, Object... args) {
        source.sendFailure(Component.literal(tr.t(english, args)).withStyle(ChatFormatting.RED));
    }

    private static int openPlayerReportPage(CommandContext<CommandSourceStack> ctx, boolean report, String target) {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("This command can only be used by players.").withStyle(ChatFormatting.RED));
            return 0;
        }
        Tr tr = Tr.of(ModCmd.actorOf(player).locale());
        if (!FeatureFlags.enabled("tickets")) {
            fail(source, tr, "Tickets are currently disabled.");
            return 0;
        }
        // Anyone can run this command, so it is rate limited per player (every link is an open credential).
        long now = System.currentTimeMillis();
        Long lastReport = REPORT_COOLDOWN.get(player.getUUID());
        // Configurable on the "Cooldowns & limits" settings tab (0 = no cooldown).
        long cooldownMillis = dash.community.Cooldowns.windowMillis(dash.community.Cooldowns.INGAME_REPORT);
        if (lastReport != null && now - lastReport < cooldownMillis) {
            long wait = (cooldownMillis - (now - lastReport) + 999L) / 1000L;
            fail(source, tr, "Please wait {0} seconds before opening another report page.", wait);
            return 0;
        }
        String name = player.getName().getString();
        if (target != null && !target.isEmpty() && !dash.security.InputRules.isPlayerName(target)) {
            target = "";
        }
        // The report is filed as this player (name and UUID are kept in the link); only an operator may change the name on the page.
        boolean operator = player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
        PublicReportLinks.CreatedLink link = PublicReportLinks.createIngame(FabricDash.getDataDir(), name, player.getStringUUID(), operator, 30,
                target == null ? "" : target, report ? "player" : "other");
        if (!link.success()) {
            if (link.reason() == null || link.reason().isBlank()) {
                fail(source, tr, "The secure report page could not be created.");
            } else {
                fail(source, tr, link.reason());
            }
            return 0;
        }
        REPORT_COOLDOWN.put(player.getUUID(), now);
        String reportUrl = SetupNotifier.buildReportUrlStatic(FabricDash.getConfig(), link.token());
        if (reportUrl.isBlank()) {
            fail(source, tr, "Set Public Report URL to this {0} HTTPS domain in Mod Settings first.", ModCmdPlatform.INSTANCE.productName());
            return 0;
        }
        Ui ui = new Ui(tr);
        List<Line> lines = new ArrayList<>();
        lines.add(Line.empty());
        lines.add(Line.empty().text("\u258C ", Palette.ACCENT).add(ui.link(tr.t("Open secure report form"), Ui.Role.PRIMARY, reportUrl,
                tr.t("Secure report form"), tr.t("Opens a private page in your browser. The link works once."))));
        lines.add(Line.empty().text("  ", -1).interactive(reportUrl, Palette.MUTED, false, true, null, new Line.Click(Line.ClickKind.OPEN_URL, reportUrl)));
        Line as = Line.empty().text("  " + tr.t("Reporting as") + " ", Palette.MUTED).bold(name, Palette.TEXT);
        if (operator) {
            as.text("  " + tr.t("Operator: you can change the name on the page."), Palette.WARN);
        }
        lines.add(as);
        lines.add(Line.empty().text("  " + tr.t("This private one-time link expires in 30 minutes."), Palette.WARN));
        ModChat.send(player, lines);
        WebActionLogger.log("PUBLIC_REPORT_LINK_PLAYER", "reporter=" + name
                + (target == null || target.isBlank() ? "" : " target=" + target));
        return 1;
    }

    private static int handleIngameUi(CommandContext<CommandSourceStack> ctx, String action) {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("This UI can only be opened by a player."));
            return 0;
        }
        WebAuth webAuth = new WebAuth(FabricDash.getConfigDir(), FabricDash.LOGGER);
        if (!webAuth.isLinkedMainAdmin(player.getName().getString(), player.getStringUUID())) {
            source.sendFailure(Component.literal("Dash UI is restricted to the Minecraft account linked to MAIN_ADMIN.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }
        if ("confirm-restart".equalsIgnoreCase(action)) {
            WebActionLogger.log("INGAME_UI_RESTART", "linkedMainAdmin=" + player.getName().getString());
            source.sendSuccess(() -> Component.literal("[Dash] Restarting in two seconds.").withStyle(ChatFormatting.YELLOW), true);
            FabricDash.getInstance().getScheduler().schedule(() -> {
                dash.restart.NeoDashRestart.request();
                FabricDash.getServer().halt(false);
            }, 2,
                    java.util.concurrent.TimeUnit.SECONDS);
            return 1;
        }
        source.sendSuccess(() -> Component.literal("━━━━━━━━ Dash MAIN_ADMIN ━━━━━━━━").withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.literal("Server: online  |  Players: "
                + FabricDash.getServer().getPlayerList().getPlayers().size() + "/" + FabricDash.getServer().getMaxPlayers())
                .withStyle(ChatFormatting.GREEN), false);
        source.sendSuccess(() -> Component.literal("Tickets: open the web inbox with /dash ui tickets"), false);
        source.sendSuccess(() -> Component.literal("Refresh: /dash ui   Restart: /dash ui restart"), false);
        if ("tickets".equalsIgnoreCase(action)) {
            String base = FabricDash.getConfig().getString("panel-url", "").replaceAll("/+$", "");
            if (!base.isBlank()) source.sendSuccess(() -> Component.literal("Open Tickets: " + base + "/staff")
                    .withStyle(s -> s.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent.OpenUrl(URI.create(base + "/staff")))), false);
        } else if ("restart".equalsIgnoreCase(action)) {
            source.sendSuccess(() -> Component.literal("Confirmation required: /dash ui confirm-restart")
                    .withStyle(ChatFormatting.RED), false);
        }
        return 1;
    }

    /** A new ticket or report: the one notifier decides who is told (switches, panel permission, list) and adds the open button. */
    static void notifyTicketOperators(String title, String reporter) {
        String who = reporter == null || reporter.isBlank() ? "web" : reporter;
        StaffNotifier.live(StaffNotifier.TICKETS, "New ticket", who + (title == null || title.isBlank() ? "" : ": " + title),
                dash.feature.FeatureHost.Severity.INFO);
    }

    /** A security relevant action of the panel (restart, ban, backup delete...). */
    static void notifySecurityOperators(String action, String operator) {
        StaffNotifier.live(StaffNotifier.SECURITY, "Security action", action + " by " + operator,
                dash.feature.FeatureHost.Severity.WARNING);
    }

    private static int handleRegisterSelf(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("This command can only be used by players.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }

        if (!canUseOwnerCommands(source)) {
            source.sendFailure(Component.literal("Only OPs can use this command.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }

        RegistrationManager regManager = FabricDash.getRegistrationManager();
        String code = regManager.generateCode(player.getStringUUID(), player.getName().getString());
        String setupUrl = SetupNotifier.buildSetupUrlStatic(FabricDash.getConfig(), code);

        player.sendSystemMessage(Component.empty());
        player.sendSystemMessage(Component.literal("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━").withStyle(ChatFormatting.AQUA));
        player.sendSystemMessage(Component.literal(" Dash Web Registration").withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
        player.sendSystemMessage(Component.literal("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━").withStyle(ChatFormatting.AQUA));
        player.sendSystemMessage(Component.empty());
        player.sendSystemMessage(Component.literal(" Your registration code:").withStyle(ChatFormatting.GRAY));
        player.sendSystemMessage(Component.literal(" " + code).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD));
        player.sendSystemMessage(Component.empty());
        player.sendSystemMessage(Component.literal(" Setup URL: ").withStyle(ChatFormatting.GRAY)
                .append(link(setupUrl)));
        player.sendSystemMessage(Component.empty());
        player.sendSystemMessage(Component.literal(" This code expires in 5 minutes.").withStyle(ChatFormatting.YELLOW));
        player.sendSystemMessage(Component.literal("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━").withStyle(ChatFormatting.AQUA));
        player.sendSystemMessage(Component.empty());

        WebActionLogger.log("REGISTER_CODE_GENERATED",
                "Player " + player.getName().getString() + " generated registration code");
        return 1;
    }

    private static int handleRegisterTarget(CommandContext<CommandSourceStack> ctx, String rankArg) {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("This command can only be used by players.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }

        if (!canUseOwnerCommands(source)) {
            source.sendFailure(Component.literal("Only OPs can use this command.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }

        String targetName = StringArgumentType.getString(ctx, "user");
        String requestedRank = (rankArg != null) ? rankArg : "MODERATOR";
        String rank = requestedRank.toUpperCase(Locale.ROOT);

        RegistrationManager regManager = FabricDash.getRegistrationManager();
        String code = regManager.generateCode("UNBOUND", targetName, rank, List.of());
        String setupUrl = SetupNotifier.buildSetupUrlStatic(FabricDash.getConfig(), code);

        MinecraftServer server = FabricDash.getServer();
        ServerPlayer onlineTarget = server.getPlayerList().getPlayerByName(targetName);
        if (onlineTarget != null) {
            onlineTarget.sendSystemMessage(Component.empty());
            onlineTarget.sendSystemMessage(
                    Component.literal("[Dash] ").withStyle(ChatFormatting.AQUA)
                            .append(Component.literal("Du wurdest von " + player.getName().getString()
                                    + " in das Dash-Panel eingeladen! Dein Rang: " + rank
                                    + ". Klicke hier, um dich zu registrieren.")
                                    .withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD)
                                    .withStyle(s -> s.withClickEvent(
                                            new ClickEvent.OpenUrl(URI.create(setupUrl))))));
            onlineTarget.sendSystemMessage(Component.literal("Setup URL: ").withStyle(ChatFormatting.GRAY).append(link(setupUrl)));
            onlineTarget.sendSystemMessage(Component.literal("Code expires in 5 minutes.").withStyle(ChatFormatting.RED));
        }

        player.sendSystemMessage(Component.literal("Invite generated for " + targetName + " (" + rank + ").")
                .withStyle(ChatFormatting.GREEN));
        player.sendSystemMessage(Component.literal("Code: " + code).withStyle(ChatFormatting.AQUA));
        player.sendSystemMessage(Component.literal("Setup URL: ").withStyle(ChatFormatting.AQUA).append(link(setupUrl)));
        if (onlineTarget == null) {
            player.sendSystemMessage(Component.literal("Target player not online; invite remains code-based.")
                    .withStyle(ChatFormatting.YELLOW));
        }

        WebActionLogger.log("REGISTER_CODE_GENERATED",
                "Player " + player.getName().getString() + " generated invite for " + targetName + " role=" + rank);
        return 1;
    }

    private static int handlePort(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        int newPort = IntegerArgumentType.getInteger(ctx, "port");

        source.sendSuccess(() -> Component.literal("[ForgeDash] Changing web server port to " + newPort + "...")
                .withStyle(ChatFormatting.YELLOW), true);

        FabricDash.getInstance().changeWebPort(newPort);

        AdminWebServer ws = FabricDash.getInstance().getWebServer();
        if (ws != null && !ws.hasPortBindFailed()) {
            source.sendSuccess(() -> Component.literal("[ForgeDash] Web server now running on port " + newPort)
                    .withStyle(ChatFormatting.GREEN), true);
        } else {
            source.sendFailure(Component.literal("[ForgeDash] Failed to bind to port " + newPort + ". Try another port.")
                    .withStyle(ChatFormatting.RED));
        }
        return 1;
    }

    private static int handleUpdate(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        boolean isConsole = source.getEntity() == null;
        if (!isConsole && !canUseOwnerCommands(source)) {
            source.sendFailure(Component.literal("Only OPs or console can use /dash update.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }

        GithubUpdater updater = FabricDash.getGithubUpdater();
        if (updater == null || !updater.isEnabled()) {
            source.sendFailure(Component.literal("Updater is currently unavailable. Check console logs for details.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }

        source.sendSuccess(() -> Component.literal("Downloading Dash update...").withStyle(ChatFormatting.YELLOW), false);
        CompletableFuture.runAsync(() -> {
            boolean ok = updater.downloadUpdate();
            MinecraftServer server = FabricDash.getServer();
            if (server != null) {
                server.execute(() -> {
                    if (ok) {
                        source.sendSuccess(() -> Component.literal(
                                "Update downloaded! Dash will be updated on the next server restart.")
                                .withStyle(ChatFormatting.GREEN), false);
                    } else {
                        source.sendFailure(Component.literal(
                                "Update download failed. Check console logs for updater errors.")
                                .withStyle(ChatFormatting.RED));
                    }
                });
            }
        });
        return 1;
    }

    /** The server console only: no entity, not a command block or rcon (the console's source is named "Server"). */
    static boolean isConsoleSource(CommandSourceStack source) {
        return source.getEntity() == null && "Server".equals(source.getTextName());
    }

    private static int say(CommandContext<CommandSourceStack> ctx, String text) {
        ctx.getSource().sendSuccess(() -> linkify(text), false);
        return 1;
    }

    // ------------------------------------------------------------------ help and links

    private static final java.util.regex.Pattern URL = java.util.regex.Pattern.compile("https?://[^\\s<>\"]+");

    /** A clickable address (opens in the browser); an address the client could not open stays plain text. */
    static MutableComponent link(String linkUrl) {
        try {
            URI.create(linkUrl);
        } catch (IllegalArgumentException ex) {
            return Component.literal(linkUrl).withStyle(ChatFormatting.AQUA);
        }
        return Component.literal(linkUrl).withStyle(s -> s.withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent.OpenUrl(URI.create(linkUrl))));
    }

    /** A plain console line with every http(s) address in it made clickable. */
    static MutableComponent linkify(String line) {
        String text = line == null ? "" : line;
        java.util.regex.Matcher m = URL.matcher(text);
        MutableComponent out = Component.empty();
        int at = 0;
        while (m.find()) {
            String url = m.group();
            while (!url.isEmpty() && ".,;:)".indexOf(url.charAt(url.length() - 1)) >= 0) {
                url = url.substring(0, url.length() - 1);
            }
            out.append(Component.literal(text.substring(at, m.start()))).append(link(url));
            at = m.start() + url.length();
        }
        return out.append(Component.literal(text.substring(at)));
    }

    /**
     * {@code /dash restart|maintenance|offsite|updates ...}: console and owner-level senders (like {@code /dash api}); the
     * subcommands are the ones of the Paper plugin. The update manager can only change things from the server console.
     */
    static int handleOps(CommandContext<CommandSourceStack> ctx, String which, String argLine) {
        CommandSourceStack source = ctx.getSource();
        String actor = source.getEntity() == null ? "console" : source.getTextName();
        String[] rest = argLine == null || argLine.isBlank() ? new String[0] : argLine.trim().split("\\s+");
        List<String> lines;
        try {
            switch (which) {
                case "restart" -> lines = dash.restart.RestartConsole.run(dash.restart.RestartEngine.Holder.current(), actor, rest);
                case "maintenance" -> lines = dash.maintenance.MaintenanceConsole.run(dash.maintenance.MaintenanceEngine.Holder.current(), actor, rest);
                case "updates" -> lines = dash.update.UpdateConsole.run(rest, isConsoleSource(source));
                case "site" -> lines = dash.community.PublicSiteUi.consoleLines(dash.feature.PublicSite.any());
                default -> lines = offsite(actor, rest.length > 0 ? rest[0].toLowerCase(Locale.ROOT) : "");
            }
        } catch (RuntimeException ex) {
            source.sendFailure(Component.literal("Failed: " + ex.getMessage()).withStyle(ChatFormatting.RED));
            return 0;
        }
        for (String line : lines) {
            say(ctx, line);
        }
        return 1;
    }

    private static List<String> offsite(String actor, String action) {
        dash.offsite.OffsiteService service = dash.offsite.OffsiteService.Holder.current();
        if (service == null) {
            return List.of("Offsite backups are not running (the web panel is off).");
        }
        String who = "console:" + actor;
        return switch (action) {
            case "status" -> service.statusLines();
            case "upload-now" -> List.of(service.uploadNow(who).message());
            case "test" -> List.of(service.testNow(who).message());
            default -> List.of("Usage: /dash offsite status | upload-now | test");
        };
    }

    /** {@code /dash allowlist off | status}: console only; switching off keeps the list and is audited. */
    private static int handleAllowList(CommandContext<CommandSourceStack> ctx, String action) {
        CommandSourceStack source = ctx.getSource();
        if (!isConsoleSource(source)) {
            source.sendFailure(Component.literal("Only the server console can use /dash allowlist.").withStyle(ChatFormatting.RED));
            return 0;
        }
        dash.access.PanelAccess access = dash.access.PanelAccess.Holder.current();
        switch (action) {
            case "status" -> say(ctx, "Panel " + access.describe()
                    + (dash.access.PanelAccess.Holder.installed() ? "" : " (the panel is not running)") + ". The console is never affected.");
            case "off" -> {
                try {
                    boolean changed;
                    if (dash.access.PanelAccess.Holder.installed()) {
                        changed = access.disable();
                    } else {
                        FabricConfig config = FabricDash.getConfig();
                        changed = config.getBoolean("features.ip-allowlist.enabled", false);
                        config.set("features.ip-allowlist.enabled", false);
                        config.save();
                    }
                    WebActionLogger.log("IP_ALLOWLIST_DISABLED_CONSOLE", "was_enabled=" + changed + " by=console:" + source.getTextName(),
                            "console", null);
                    say(ctx, changed ? "The panel IP allow-list is now OFF (the list is kept). Everybody can reach the login page again."
                            : "The panel IP allow-list was already off.");
                } catch (Exception ex) {
                    source.sendFailure(Component.literal("Failed: " + ex.getMessage()).withStyle(ChatFormatting.RED));
                    return 0;
                }
            }
            default -> say(ctx, "Usage: /dash allowlist off | status");
        }
        return 1;
    }

    /** {@code /dash 2fa status | reset <user> | reset-all | policy off} (console and owner-level senders). */
    private static int handleTwoFactor(CommandContext<CommandSourceStack> ctx, String action, String arg) {
        CommandSourceStack source = ctx.getSource();
        if (!canUseOwnerCommands(source)) {
            source.sendFailure(Component.literal("Only OPs can manage two-step verification.").withStyle(ChatFormatting.RED));
            return 0;
        }
        dash.mfa.TwoFactorService service = dash.mfa.TwoFactorService.forDir(FabricDash.getDataDir());
        String actor = source.getTextName();
        try {
            switch (action) {
                case "status" -> say(ctx, "2FA store " + (service.usable() ? "ok" : "UNREADABLE (" + service.loadProblem() + ")")
                        + ", policy " + service.policy().mode() + ", " + service.usersWithMethod().size() + " account(s) with a second factor.");
                case "reset" -> say(ctx, service.adminReset(arg, "console:" + actor, null)
                        ? "Removed the second factors of " + arg + "." : "That user has no second factor.");
                case "reset-all" -> {
                    String moved = service.resetAll("console:" + actor);
                    say(ctx, "The 2FA store was reset" + (moved == null ? "." : " (old file kept as " + moved + ")."));
                }
                case "policy" -> {
                    service.setPolicy(dash.mfa.TwoFactorPolicy.OFF, "console:" + actor, null);
                    say(ctx, "The two-step verification requirement is switched off.");
                }
                default -> say(ctx, "Usage: /dash 2fa status | reset <user> | reset-all | policy off");
            }
        } catch (java.io.IOException | RuntimeException ex) {
            source.sendFailure(Component.literal("Failed: " + ex.getMessage()).withStyle(ChatFormatting.RED));
            return 0;
        }
        return 1;
    }

    static boolean canUseOwnerCommands(CommandSourceStack source) {
        return source.getEntity() == null || source.permissions().hasPermission(Permissions.COMMANDS_OWNER);
    }

    /**
     * {@code /dash api create|list|revoke} -- administration for the read-only
     * HTTP API, restricted to owner-level senders. A freshly issued token is
     * never printed here; {@link dash.api.ApiKeyCommands} writes it to an
     * owner-only file so it cannot end up in latest.log.
     */
    private static int printApi(CommandContext<CommandSourceStack> ctx, List<String> lines) {
        for (String line : lines) {
            ctx.getSource().sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }

    private static int handleApiCreate(CommandContext<CommandSourceStack> ctx,
                                       String label, String scopes, int days) {
        List<String> output = dash.api.ApiKeyCommands.create(
                FabricDash.getApiKeyStore(), FabricDash.getDataDir(), label, scopes, days);
        WebActionLogger.log("api.key.create",
                "label=" + label + " scopes=" + scopes + " days=" + days
                        + " by=" + ctx.getSource().getTextName());
        return printApi(ctx, output);
    }

    private static int handleApiRevoke(CommandContext<CommandSourceStack> ctx, String id) {
        List<String> output = dash.api.ApiKeyCommands.revoke(FabricDash.getApiKeyStore(), id);
        WebActionLogger.log("api.key.revoke", "id=" + id + " by=" + ctx.getSource().getTextName());
        return printApi(ctx, output);
    }

}

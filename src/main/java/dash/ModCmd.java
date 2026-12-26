package dash;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dash.cmd.Actor;
import dash.cmd.CmdPlatform;
import dash.cmd.Ctx;
import dash.cmd.DashCmd;
import dash.cmd.Line;
import dash.cmd.Palette;
import dash.cmd.StaffNotifier;
import dash.cmd.Tr;
import dash.cmd.Ui;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * The glue between the Brigadier tree of {@link DashCommand} and the platform-free {@code /dash} engine ({@code dash.cmd}):
 * who is asking, running a line, completing a line and the summary a staff member gets after joining.
 */
final class ModCmd {
    private static final CmdPlatform PLATFORM = ModCmdPlatform.INSTANCE;
    private static final DashCmd ENGINE = DashCmd.standard().legacyHelp(ModCmd::legacyHelp);

    private ModCmd() {
    }

    static DashCmd engine() {
        return ENGINE;
    }

    // ------------------------------------------------------------------ who is asking

    static Actor actorOf(ServerPlayer p) {
        String locale = "";
        try {
            locale = p.clientInformation().language();
        } catch (RuntimeException | LinkageError ex) {
            // no client information yet: English
        }
        return Actor.player(p.getName().getString(), p.getStringUUID(), DashCommand.canUseOwnerCommands(p.createCommandSourceStack()), locale);
    }

    /**
     * The player, or the console for the server console and rcon. Any other source without a player (a command block) is
     * nobody: it gets no staff rights from the hub.
     */
    static Actor actorOf(CommandSourceStack source) {
        ServerPlayer p = source.getPlayer();
        if (p != null) {
            return actorOf(p);
        }
        return DashCommand.isConsoleSource(source) || "Rcon".equals(source.getTextName()) ? Actor.ofConsole() : null;
    }

    // ------------------------------------------------------------------ running and completing

    /** Runs {@code /dash <line>} through the engine and sends the answer back to the sender. */
    static int run(CommandContext<CommandSourceStack> ctx, String line) {
        CommandSourceStack source = ctx.getSource();
        String trimmed = line == null ? "" : line.trim();
        String[] words = trimmed.isEmpty() ? new String[0] : trimmed.split("\\s+");
        Actor actor = actorOf(source);
        if (actor == null) {
            source.sendFailure(net.minecraft.network.chat.Component.literal("This command can only be used by a player or the console."));
            return 0;
        }
        if (words.length > 0 && words[0].equalsIgnoreCase("updates") && (actor.console() || actor.op()) && !engineHandles(actor, "updates")) {
            // an owner or the console without a panel account keeps the update commands of the console
            return DashCommand.handleOps(ctx, "updates", trimmed.substring("updates".length()));
        }
        List<Line> lines = ENGINE.run(actor, words, PLATFORM);
        ServerPlayer player = source.getPlayer();
        if (player != null) {
            ModChat.send(player, lines);
            return 1;
        }
        // console and rcon take one message: rcon glues separate messages together without a line break
        StringBuilder text = new StringBuilder();
        for (Line l : lines) {
            if (text.length() > 0) {
                text.append('\n');
            }
            text.append(l.console());
        }
        String all = text.toString();
        source.sendSuccess(() -> net.minecraft.network.chat.Component.literal(all), false);
        return 1;
    }

    /** True when the engine's own sub command {@code word} answers this actor (visible to the panel account). */
    static boolean engineHandles(Actor actor, String word) {
        if (actor.console()) {
            return false;
        }
        dash.cmd.Sub sub = ENGINE.find(word);
        return sub != null && sub.visible(ENGINE.context(actor, PLATFORM));
    }

    /** Tab completion of the words after {@code /dash } (the engine only offers what this sender may use). */
    static CompletableFuture<Suggestions> suggest(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        try {
            String typed = builder.getRemaining();
            String[] words = typed.split(" ", -1);
            String last = words[words.length - 1];
            Actor actor = actorOf(ctx.getSource());
            if (actor == null) {
                return builder.buildFuture();
            }
            List<String> options = ENGINE.complete(actor, words, PLATFORM,
                    actor.console() || actor.op() ? List.of("updates") : List.of());
            SuggestionsBuilder at = builder.createOffset(builder.getStart() + builder.getRemaining().length() - last.length());
            for (String option : options) {
                at.suggest(option);
            }
            return at.buildFuture();
        } catch (RuntimeException ex) {
            return builder.buildFuture();
        }
    }

    // ------------------------------------------------------------------ the legacy part of /dash help

    /** One entry of the legacy part of {@code /dash help}: what to type, what it does, and who may see it. */
    private record HelpEntry(String usage, String suggest, String description, Predicate<Actor> visible) {
    }

    private static boolean owner(Actor a) {
        return a.console() || a.op();
    }

    private static final List<HelpEntry> HELP = List.of(
            new HelpEntry("/dash ticket", "/dash ticket", "Open a private support ticket form", Actor::isPlayer),
            new HelpEntry("/dash report [player]", "/dash report ", "Report a player to the staff", Actor::isPlayer),
            new HelpEntry("/dash ui", "/dash ui", "In-game admin menu", a -> a.isPlayer() && a.op()),
            new HelpEntry("/dash register [user] [rank]", "/dash register", "Panel login code or invite", a -> a.isPlayer() && a.op()),
            new HelpEntry("/dash site", "/dash site", "Addresses of the public website", ModCmd::owner),
            new HelpEntry("/dash updates", "/dash updates", "Mod updates (list, check, install)", ModCmd::owner),
            new HelpEntry("/dash restart", "/dash restart ", "Restart countdown and schedule", ModCmd::owner),
            new HelpEntry("/dash maintenance", "/dash maintenance ", "Maintenance mode on or off", ModCmd::owner),
            new HelpEntry("/dash offsite", "/dash offsite ", "Offsite backups", ModCmd::owner),
            new HelpEntry("/dash api", "/dash api ", "API keys", ModCmd::owner),
            new HelpEntry("/dash 2fa", "/dash 2fa ", "Two-step verification recovery", ModCmd::owner),
            new HelpEntry("/dash port <port>", "/dash port ", "Change the web panel port", ModCmd::owner),
            new HelpEntry("/dash update", "/dash update", "Update Dash itself", ModCmd::owner),
            new HelpEntry("/dash allowlist", "/dash allowlist ", "Panel IP allow-list emergency switch", Actor::console));

    /** The entries that stay in {@link DashCommand}, for {@code /dash help}: every entry puts its command into the chat box when clicked. */
    private static List<Line> legacyHelp(Ctx c) {
        List<Line> out = new ArrayList<>();
        for (HelpEntry e : HELP) {
            if (!e.visible().test(c.actor)) {
                continue;
            }
            if (e.usage().equals("/dash updates") && engineHandles(c.actor, "updates")) {
                continue;
            }
            Line hover = Ui.hover(e.usage(), c.t(e.description()), c.t("Click to type {0}", e.suggest().trim() + "..."));
            Line l = Line.empty().text("  ", -1);
            l.interactive(e.usage(), Palette.ACCENT_SOFT, false, false, hover, new Line.Click(Line.ClickKind.SUGGEST, e.suggest()));
            out.add(l.text("  " + c.t(e.description()), Palette.MUTED));
        }
        return out;
    }

    // ------------------------------------------------------------------ the summary after joining

    /** Long enough for the join messages to be out of the way. */
    private static final long JOIN_DELAY_SECONDS = 3L;

    /** Tells a staff member what waits for them a few seconds after they join (see {@link StaffNotifier#joinSummary}). */
    static void onJoin(ServerPlayer player) {
        MinecraftServer server = FabricDash.getServer();
        FabricDash mod = FabricDash.getInstance();
        if (server == null || mod == null || mod.getScheduler() == null) {
            return;
        }
        String name = player.getName().getString();
        try {
            mod.getScheduler().schedule(() -> server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayerByName(name);
                if (p == null) {
                    return;
                }
                List<Line> lines = StaffNotifier.joinSummary(actorOf(p));
                if (!lines.isEmpty()) {
                    ModChat.send(p, lines);
                }
                // a player whose ticket got an answer is told that staff wait for a reply
                Actor who = actorOf(p);
                List<Line> tickets = dash.cmd.TicketNotice.forPlayer(FabricDash.getDataDir(), who, trOf(who));
                if (!tickets.isEmpty()) {
                    ModChat.send(p, tickets);
                }
            }), JOIN_DELAY_SECONDS, TimeUnit.SECONDS);
        } catch (RuntimeException ex) {
            // best effort: a missing summary must never break a login
        }
    }

    /** The translation table of a player (for the few strings that are built outside the engine). */
    static Tr trOf(Actor actor) {
        return Tr.of(actor.locale());
    }

    static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }
}

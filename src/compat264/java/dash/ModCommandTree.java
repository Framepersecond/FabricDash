package dash;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandBox;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.ParseBox;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;

/** Minecraft 26.4 keeps two trees: one that runs commands and one that players see. A command has a node in each. */
final class ModCommandTree {
    private ModCommandTree() {
    }

    interface Handler {
        boolean mayUse(UUID player);

        void run(UUID player, List<String> arguments);

        List<String> complete(UUID player, List<String> arguments);
    }

    private static CommandNode<?> root(CommandBox<?> box) {
        try {
            Field field = CommandBox.class.getDeclaredField("dispatcher");
            field.setAccessible(true);
            return ((CommandDispatcher<?>) field.get(box)).getRoot();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            throw new IllegalStateException("The commands of this server cannot be changed", ex);
        }
    }

    static boolean known(MinecraftServer server, String name) {
        return root(server.getCommands().parseBox()).getChild(name) != null;
    }

    static List<CommandNode<?>> take(MinecraftServer server, String name) {
        CommandNode<?> run = ModCommandNodes.take(root(server.getCommands().parseBox()), name);
        CommandNode<?> show = ModCommandNodes.take(root(server.getCommands().suggestionBox()), name);
        return run == null || show == null ? null : List.of(run, show);
    }

    static void put(MinecraftServer server, List<CommandNode<?>> nodes) {
        ModCommandNodes.put(root(server.getCommands().parseBox()), nodes.get(0));
        ModCommandNodes.put(root(server.getCommands().suggestionBox()), nodes.get(1));
    }

    static List<CommandNode<?>> build(String name, Handler handler) {
        CommandDispatcher<CommandSourceStack> own = new CommandDispatcher<>();
        own.register(Commands.literal(name)
                .executes(ctx -> {
                    handler.run(id(ctx.getSource()), List.of());
                    return 1;
                })
                .then(Commands.argument("arguments", StringArgument.greedyString())
                        .executes(ctx -> {
                            handler.run(id(ctx.getSource()), ModCommandNodes.split(StringArgument.getString(ctx, "arguments")));
                            return 1;
                        })));
        CommandNode<SuggestionContext> show = LiteralArgumentBuilder.<SuggestionContext>literal(name)
                .requires(ctx -> handler.mayUse(id(ctx)))
                .executes(ctx -> 1)
                .then(RequiredArgumentBuilder.<SuggestionContext, String>argument("arguments", StringArgument.greedyString())
                        .suggests((ctx, builder) -> {
                            UUID player = id(ctx.getSource());
                            return ModCommandNodes.suggest(player == null ? null : arguments -> handler.complete(player, arguments), builder);
                        })
                        .executes(ctx -> 1))
                .build();
        return List.of(root(ParseBox.fromFullTree(own)).getChild(name), show);
    }

    /** Every tree of commands. */
    static List<CommandNode<?>> roots(MinecraftServer server) {
        return List.of(root(server.getCommands().parseBox()), root(server.getCommands().suggestionBox()));
    }

    /** The player behind the source of a command, or null. */
    static ServerPlayer player(Object source) {
        return source instanceof CommandSourceStack s && s.getEntity() instanceof ServerPlayer p ? p
                : source instanceof SuggestionContext c && c.entity() instanceof ServerPlayer q ? q : null;
    }

    private static UUID id(CommandSourceStack source) {
        return source.getEntity() instanceof ServerPlayer p ? p.getUUID() : null;
    }

    private static UUID id(SuggestionContext context) {
        return context.entity() instanceof ServerPlayer p ? p.getUUID() : null;
    }
}

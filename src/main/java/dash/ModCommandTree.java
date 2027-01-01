package dash;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Adds commands to the running server and takes them away again. Minecraft 26.4 has its own version of this class (src/compat264). */
final class ModCommandTree {
    private ModCommandTree() {
    }

    interface Handler {
        boolean mayUse(UUID player);

        void run(UUID player, List<String> arguments);

        List<String> complete(UUID player, List<String> arguments);
    }

    /** Takes a command away; the result gives it back in {@link #put}. Null when there is no such command. */
    static boolean known(MinecraftServer server, String name) {
        return server.getCommands().getDispatcher().getRoot().getChild(name) != null;
    }

    static List<CommandNode<?>> take(MinecraftServer server, String name) {
        CommandNode<?> node = ModCommandNodes.take(server.getCommands().getDispatcher().getRoot(), name);
        return node == null ? null : List.of(node);
    }

    static void put(MinecraftServer server, List<CommandNode<?>> nodes) {
        ModCommandNodes.put(server.getCommands().getDispatcher().getRoot(), nodes.get(0));
    }

    static List<CommandNode<?>> build(String name, Handler handler) {
        CommandDispatcher<CommandSourceStack> own = new CommandDispatcher<>();
        return List.of(own.register(Commands.literal(name)
                // the console may try everything: the answer "only players" says more than "unknown command"
                .requires(source -> id(source) == null || handler.mayUse(id(source)))
                .executes(ctx -> {
                    handler.run(id(ctx.getSource()), List.of());
                    return 1;
                })
                .then(Commands.argument("arguments", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> suggest(handler, id(ctx.getSource()), builder))
                        .executes(ctx -> {
                            handler.run(id(ctx.getSource()), ModCommandNodes.split(StringArgumentType.getString(ctx, "arguments")));
                            return 1;
                        }))));
    }

    private static CompletableFuture<Suggestions> suggest(Handler handler, UUID player, SuggestionsBuilder builder) {
        return ModCommandNodes.suggest(player == null ? null : arguments -> handler.complete(player, arguments), builder);
    }

    /** Every tree of commands. */
    static List<CommandNode<?>> roots(MinecraftServer server) {
        return List.of(server.getCommands().getDispatcher().getRoot());
    }

    /** The player behind the source of a command, or null. */
    static ServerPlayer player(Object source) {
        return source instanceof CommandSourceStack s && s.getEntity() instanceof ServerPlayer p ? p : null;
    }

    private static UUID id(CommandSourceStack source) {
        return source.getEntity() instanceof ServerPlayer p ? p.getUUID() : null;
    }
}

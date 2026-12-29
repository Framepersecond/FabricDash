package dash;

import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.CommandNode;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** The parts of {@link ModCommandTree} that are the same for every version of the game. Brigadier can only add commands, not remove them. */
final class ModCommandNodes {
    private ModCommandNodes() {
    }

    static CommandNode<?> take(CommandNode<?> root, String name) {
        CommandNode<?> node = root.getChild(name);
        if (node != null) {
            for (String field : new String[]{"children", "literals", "arguments"}) {
                try {
                    Field f = CommandNode.class.getDeclaredField(field);
                    f.setAccessible(true);
                    ((Map<?, ?>) f.get(root)).remove(name);
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    throw new IllegalStateException("The commands of this server cannot be changed", ex);
                }
            }
        }
        return node;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void put(CommandNode<?> root, CommandNode<?> node) {
        ((CommandNode) root).addChild((CommandNode) node);
    }

    static List<String> split(String arguments) {
        return new ArrayList<>(Arrays.asList(arguments.trim().split("\\s+")));
    }

    /** Suggests for the last word of what was typed so far. */
    static CompletableFuture<Suggestions> suggest(Function<List<String>, List<String>> complete, SuggestionsBuilder builder) {
        if (complete == null) {
            return builder.buildFuture();
        }
        String typed = builder.getRemaining();
        SuggestionsBuilder last = builder.createOffset(builder.getStart() + typed.lastIndexOf(' ') + 1);
        for (String s : complete.apply(Arrays.asList(typed.split(" ", -1)))) {
            last.suggest(s);
        }
        return last.buildFuture();
    }
}

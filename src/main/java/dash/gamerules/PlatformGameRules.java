package dash.gamerules;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.serialization.DataResult;
import dash.FabricDash;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleType;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Mod gamerules (Minecraft 1.21.11 and 26.x: the game rule registry of {@code net.minecraft.world.level.gamerules}).
 * Vanilla keeps one set of gamerules for the whole server, so there is a single scope. Every rule the registry holds is
 * listed, including rules added by other mods. Targets before 1.21.11 build {@code src/legacy/java}'s version instead
 * (see build.gradle).
 */
public final class PlatformGameRules implements GameRuleAccess {
    /** The one scope of a server-wide rule set. */
    public static final String SERVER_SCOPE = "server";
    private static final PlatformGameRules INSTANCE = new PlatformGameRules();

    public static GameRuleAccess get() {
        return INSTANCE;
    }

    private PlatformGameRules() {
    }

    private static GameRules gameRules() {
        MinecraftServer server = FabricDash.getServer();
        ServerLevel overworld = server == null ? null : server.overworld();
        return overworld == null ? null : overworld.getGameRules();
    }

    @Override
    public List<String> worlds() {
        return gameRules() == null ? List.of() : List.of(SERVER_SCOPE);
    }

    @Override
    public boolean perWorld() {
        return false;
    }

    @Override
    public List<Rule> rules(String world) {
        GameRules rules = gameRules();
        if (rules == null) {
            return List.of();
        }
        List<Rule> out = new ArrayList<>();
        rules.availableRules().forEach(rule -> {
            try {
                Rule read = read(rules, rule);
                if (read != null) {
                    out.add(read);
                }
            } catch (RuntimeException ignored) {
                // a rule that cannot be read is left out
            }
        });
        return out;
    }

    private static <T> Rule read(GameRules rules, GameRule<T> rule) {
        String key = rule.id();
        String category = rule.category() == null ? "" : String.valueOf(rule.category().id());
        Object value = rules.get(rule);
        Object defaultValue = rule.defaultValue();
        if (rule.gameRuleType() == GameRuleType.BOOL) {
            return Rule.bool(key, Boolean.TRUE.equals(value), defaultValue instanceof Boolean b ? b : null, category);
        }
        if (rule.gameRuleType() == GameRuleType.INT) {
            long min = Integer.MIN_VALUE;
            long max = Integer.MAX_VALUE;
            ArgumentType<T> argument = rule.argument();
            if (argument instanceof IntegerArgumentType integer) {
                min = integer.getMinimum();
                max = integer.getMaximum();
            }
            return Rule.integer(key, value instanceof Number n ? n.intValue() : 0,
                    defaultValue instanceof Number n ? n.intValue() : null, category, min, max);
        }
        return null;
    }

    @Override
    public String apply(String world, String key, String value) {
        MinecraftServer server = FabricDash.getServer();
        GameRules rules = gameRules();
        if (server == null || rules == null) {
            return "No world is loaded yet.";
        }
        Optional<GameRule<?>> match = rules.availableRules().filter(rule -> rule.id().equals(key)).findFirst();
        if (match.isEmpty()) {
            return "Unknown gamerule.";
        }
        return set(rules, match.get(), value, server);
    }

    private static <T> String set(GameRules rules, GameRule<T> rule, String value, MinecraftServer server) {
        DataResult<T> parsed = rule.deserialize(value);
        Optional<T> result = parsed.result();
        if (result.isEmpty()) {
            return "Invalid value.";
        }
        rules.set(rule, result.get(), server);
        return null;
    }
}

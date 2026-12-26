package dash.gamerules;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import dash.FabricDash;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Mod gamerules for Minecraft 1.21 to 1.21.10 (the {@code GameRules.Key} API before the game rule registry). build.gradle
 * puts this file in place of {@code src/main/java/dash/gamerules/PlatformGameRules.java} for those targets. Vanilla
 * keeps one set of gamerules for the whole server, so there is a single scope.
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

    private static String category(GameRules.Key<?> key) {
        return key.getCategory() == null ? "" : key.getCategory().name().toLowerCase(Locale.ROOT);
    }

    @Override
    public List<Rule> rules(String world) {
        GameRules rules = gameRules();
        if (rules == null) {
            return List.of();
        }
        List<Rule> out = new ArrayList<>();
        rules.visitGameRuleTypes(new GameRules.GameRuleTypeVisitor() {
            @Override
            public void visitBoolean(GameRules.Key<GameRules.BooleanValue> key, GameRules.Type<GameRules.BooleanValue> type) {
                try {
                    out.add(Rule.bool(key.getId(), rules.getBoolean(key), type.createRule().get(), category(key)));
                } catch (RuntimeException ignored) {
                    // a rule that cannot be read is left out
                }
            }

            @Override
            public void visitInteger(GameRules.Key<GameRules.IntegerValue> key, GameRules.Type<GameRules.IntegerValue> type) {
                try {
                    long min = Integer.MIN_VALUE;
                    long max = Integer.MAX_VALUE;
                    ArgumentType<?> argument = type.createArgument("value").getType();
                    if (argument instanceof IntegerArgumentType integer) {
                        min = integer.getMinimum();
                        max = integer.getMaximum();
                    }
                    out.add(Rule.integer(key.getId(), rules.getInt(key), type.createRule().get(), category(key), min, max));
                } catch (RuntimeException ignored) {
                    // a rule that cannot be read is left out
                }
            }
        });
        return out;
    }

    @Override
    public String apply(String world, String key, String value) {
        MinecraftServer server = FabricDash.getServer();
        GameRules rules = gameRules();
        if (server == null || rules == null) {
            return "No world is loaded yet.";
        }
        String[] problem = {"Unknown gamerule."};
        rules.visitGameRuleTypes(new GameRules.GameRuleTypeVisitor() {
            @Override
            public void visitBoolean(GameRules.Key<GameRules.BooleanValue> ruleKey, GameRules.Type<GameRules.BooleanValue> type) {
                if (ruleKey.getId().equals(key)) {
                    rules.getRule(ruleKey).set(Boolean.parseBoolean(value), server);
                    problem[0] = null;
                }
            }

            @Override
            public void visitInteger(GameRules.Key<GameRules.IntegerValue> ruleKey, GameRules.Type<GameRules.IntegerValue> type) {
                if (ruleKey.getId().equals(key)) {
                    try {
                        rules.getRule(ruleKey).set(Integer.parseInt(value), server);
                        problem[0] = null;
                    } catch (NumberFormatException ex) {
                        problem[0] = "Invalid value.";
                    }
                }
            }
        });
        return problem[0];
    }
}

package dash;

import com.mojang.brigadier.tree.CommandNode;
import dash.modules.ModulePlatform;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The ranks of Dash on NeoForge and Fabric. The game itself has no rights with names, so every command gets one:
 * {@code minecraft.command.<name>}, as on Paper. Mods that use the Fabric Permissions API ask the ranks too. Identical in both projects.
 */
final class ModRanks {
    static final String COMMAND = "minecraft.command.";
    private static final String TEAM = "dash";
    private static final Set<String> FOR_ALL = Set.of("help", "list", "me", "msg", "random", "teammsg", "tell", "tm", "trigger", "w");
    private static volatile ModRanks active;
    private static boolean asked;

    private final MinecraftServer server;
    private final ModulePlatform.Listener engine;

    ModRanks(MinecraftServer server, ModulePlatform.Listener engine) {
        this.server = server;
        this.engine = engine;
        active = this;
        clear();
        permissionsApi();
    }

    void stop() {
        active = null;
        clear();
    }

    private Boolean ask(ServerPlayer p, String node) {
        return engine.right(p.getUUID(), ModModulePlatform.world(p.level()), node);
    }

    // ------------------------------------------------------------------ commands

    /** The ranks decide first, then what the command always asked for. */
    private record Asks(String name, Predicate<Object> before) implements Predicate<Object> {
        @Override
        public boolean test(Object source) {
            ModRanks r = active;
            ServerPlayer p = r == null ? null : ModCommandTree.player(source);
            Boolean set = p == null ? null : r.ask(p, COMMAND + name);
            return set != null ? set : before.test(source);
        }
    }

    /** Lets every command ask; new ones after a reload are added, the others stay. */
    @SuppressWarnings("unchecked")
    void commands() {
        try {
            Field requirement = CommandNode.class.getDeclaredField("requirement");
            requirement.setAccessible(true);
            for (CommandNode<?> root : ModCommandTree.roots(server)) {
                for (CommandNode<?> node : root.getChildren()) {
                    Object before = requirement.get(node);
                    if (!(before instanceof Asks)) {
                        requirement.set(node, new Asks(node.getName().toLowerCase(Locale.ROOT), (Predicate<Object>) before));
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ex) {
            FabricDash.LOGGER.warn("[Modules] The ranks cannot decide about commands on this server: {}", ex.toString());
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            server.getCommands().sendCommands(p);
        }
    }

    List<ModulePlatform.Known> known(Set<String> game, List<String> ours) {
        Map<String, ModulePlatform.Known> out = new TreeMap<>();
        for (CommandNode<?> root : ModCommandTree.roots(server)) {
            for (CommandNode<?> node : root.getChildren()) {
                String name = node.getName().toLowerCase(Locale.ROOT);
                if (!ours.contains(name) && !name.startsWith("dash")) {
                    out.put(name, new ModulePlatform.Known(COMMAND + name, "/" + name, game.contains(name) ? "Minecraft" : "Mods", game.contains(name) && !FOR_ALL.contains(name) ? "team" : "everyone"));
                }
            }
        }
        return new ArrayList<>(out.values());
    }

    /** me.lucko.fabric.api.permissions, which many Fabric mods bring along; without it nothing happens. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void permissionsApi() {
        if (asked) {
            return;
        }
        asked = true;
        try {
            Class<?> check = Class.forName("me.lucko.fabric.api.permissions.v0.PermissionCheckEvent");
            Object event = check.getField("EVENT").get(null);
            Method answers = null;
            for (Method m : check.getMethods()) {
                answers = m.getParameterCount() == 2 && m.getParameterTypes()[1] == String.class && m.getReturnType().isEnum() ? m : answers;
            }
            Class state = answers.getReturnType();
            Object listener = Proxy.newProxyInstance(check.getClassLoader(), new Class<?>[]{check}, (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    return method.getName().equals("equals") ? (Object) (proxy == args[0]) : method.getName().equals("hashCode") ? (Object) System.identityHashCode(proxy) : "Dash";
                }
                ModRanks r = active;
                ServerPlayer p = r == null ? null : ModCommandTree.player(args[0]);
                Boolean set = p == null ? null : r.ask(p, String.valueOf(args[1]));
                return Enum.valueOf(state, set == null ? "DEFAULT" : set ? "TRUE" : "FALSE");
            });
            Class.forName("net.fabricmc.fabric.api.event.Event").getMethod("register", Object.class).invoke(event, listener);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            FabricDash.LOGGER.debug("[Modules] No Fabric Permissions API: {}", ex.toString());
        }
    }

    // ------------------------------------------------------------------ around the name

    /** player → the other name above the head, or null */
    java.util.function.Function<UUID, String> names = id -> null;

    /** The name others see above the head has changed; null is the real one. */
    void renamed(ServerPlayer p, String before, String now) {
        Scoreboard board = server.getScoreboard();
        PlayerTeam t = board.getPlayersTeam(p.getScoreboardName());
        if (t == null || !t.getName().startsWith(TEAM) || java.util.Objects.equals(before, now)) {
            return;
        }
        if (before != null && board.getPlayersTeam(before) == t) {
            board.removePlayerFromTeam(before, t);
        }
        if (now != null) {
            board.addPlayerToTeam(now, t);
        }
    }

    void tag(ServerPlayer p, Map<String, Object> v) {
        tag(p.getScoreboardName(), p.getUUID(), v);
    }

    void left(ServerPlayer p) {
        tag(p.getScoreboardName(), p.getUUID(), Map.of("reset", ""));
    }

    private void tag(String name, UUID id, Map<String, Object> v) {
        Scoreboard board = server.getScoreboard();
        boolean off = v.containsKey("reset");
        String wanted = off ? "" : TEAM + String.format(Locale.ROOT, "%03d", (int) Math.max(0, Math.min(999, ((Number) v.get("order")).doubleValue()))) + "_" + id.toString().substring(0, 8);
        PlayerTeam now = board.getPlayersTeam(name);
        if (now != null && !now.getName().startsWith(TEAM)) {
            return; // the server put this player into a team
        }
        if (now != null && !now.getName().equals(wanted)) {
            board.removePlayerTeam(now);
        }
        if (off) {
            return;
        }
        PlayerTeam t = board.getPlayerTeam(wanted);
        if (t == null) {
            t = board.addPlayerTeam(wanted);
        }
        String prefix = String.valueOf(v.get("prefix"));
        t.setPlayerPrefix(ModModulePlatform.component(prefix));
        t.setPlayerSuffix(ModModulePlatform.component(String.valueOf(v.get("suffix"))));
        paint(t, color(prefix));
        if (board.getPlayersTeam(name) != t) {
            board.addPlayerToTeam(name, t);
        }
        String other = names.apply(id);
        if (other != null && board.getPlayersTeam(other) != t) {
            board.addPlayerToTeam(other, t); // players who see this name look for it here
        }
    }

    /** Minecraft 26.2 has an own type for the colour of a team ({@code Optional<TeamColor>}); before, it was the one of the chat. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void paint(PlayerTeam team, ChatFormatting color) {
        try {
            for (Method m : PlayerTeam.class.getMethods()) {
                if (m.getParameterCount() != 1 || m.getReturnType() != void.class) {
                    continue;
                }
                if (m.getParameterTypes()[0] == ChatFormatting.class) {
                    m.invoke(team, color);
                    return;
                }
                if (m.getGenericParameterTypes()[0] instanceof ParameterizedType p && p.getRawType() == Optional.class
                        && p.getActualTypeArguments()[0] instanceof Class<?> type && type.isEnum()) {
                    m.invoke(team, Optional.of(Enum.valueOf((Class) type, color.name())));
                    return;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ex) {
            FabricDash.LOGGER.debug("[Modules] The colour of a name could not be set: {}", ex.toString());
        }
    }

    /** The colour the name gets: the last one of the text before it. */
    private static ChatFormatting color(String prefix) {
        ChatFormatting out = ChatFormatting.WHITE;
        for (int i = 0; i + 1 < prefix.length(); i++) {
            if (prefix.charAt(i) != '§') {
                continue;
            }
            char c = Character.toLowerCase(prefix.charAt(i + 1));
            if (c == 'x' && i + 14 <= prefix.length()) {
                out = nearest(Integer.parseInt(prefix.substring(i + 2, i + 14).replace("§", ""), 16));
                i += 13;
            } else if (Character.digit(c, 16) >= 0) {
                out = ChatFormatting.getByCode(c);
            } else if (c == 'r') {
                out = ChatFormatting.WHITE;
            }
        }
        return out;
    }

    private static ChatFormatting nearest(int rgb) {
        ChatFormatting best = ChatFormatting.WHITE;
        double least = Double.MAX_VALUE;
        for (int i = 0; i < 16; i++) {
            int c = ModModulePlatform.COLORS[i];
            double far = Math.pow((c >> 16 & 255) - (rgb >> 16 & 255), 2) + Math.pow((c >> 8 & 255) - (rgb >> 8 & 255), 2) + Math.pow((c & 255) - (rgb & 255), 2);
            if (far < least) {
                least = far;
                best = ChatFormatting.getByCode(Character.forDigit(i, 16));
            }
        }
        return best;
    }

    private void clear() {
        Scoreboard board = server.getScoreboard();
        for (PlayerTeam t : new ArrayList<>(board.getPlayerTeams())) {
            if (t.getName().matches(TEAM + "\\d{3}_[0-9a-f]{8}")) {
                board.removePlayerTeam(t);
            }
        }
    }
}

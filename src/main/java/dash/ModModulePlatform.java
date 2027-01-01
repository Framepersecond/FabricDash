package dash;

import com.google.gson.JsonParser;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.serialization.JsonOps;
import dash.modules.ModuleExpr;
import dash.modules.ModuleExpr.Problem;
import dash.modules.ModulePlatform;
import dash.modules.ModuleText;
import dash.modules.ModuleWords;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.chat.numbers.BlankFormat;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundResetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

import java.lang.reflect.Method;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Dash modules on NeoForge and Fabric. Commands, looks and effects use the game itself; what the game cannot do on its own (invisible
 * players, join and leave messages) comes through the small hooks in {@code dash.mixin}, which call the public methods below.
 * Identical in ForgeDash and FabricDash. Worlds are called "world", "world_nether" and "world_the_end" as on Paper, so a module file
 * works everywhere; worlds of other mods have their full name.
 */
public final class ModModulePlatform implements ModulePlatform {
    private static final int SPREAD_TRIES = 16;
    static final int[] COLORS = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA, 0x555555, 0x5555FF,
            0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};
    /** Commands of the game a module may take the place of; commands of other mods stay theirs. */
    private static final Set<String> GAME = Set.of("advancement", "attribute", "ban", "ban-ip", "banlist", "bossbar", "clear", "clone", "damage", "data", "datapack",
            "debug", "defaultgamemode", "deop", "dialog", "difficulty", "effect", "enchant", "execute", "experience", "fill", "fillbiome", "forceload", "function", "gamemode",
            "gamerule", "give", "help", "item", "jfr", "kick", "kill", "list", "locate", "loot", "me", "msg", "op", "pardon", "pardon-ip", "particle", "perf", "place",
            "playsound", "publish", "random", "recipe", "reload", "return", "ride", "rotate", "save-all", "save-off", "save-on", "say", "schedule", "scoreboard", "seed",
            "setblock", "setidletimeout", "setworldspawn", "spawnpoint", "spectate", "spreadplayers", "stop", "stopsound", "summon", "tag", "team", "teammsg", "teleport",
            "tell", "tellraw", "tick", "time", "title", "tm", "tp", "transfer", "trigger", "version", "w", "waypoint", "weather", "whitelist", "worldborder", "xp");

    private static volatile ModModulePlatform active;

    private final MinecraftServer server;
    private final Runnable tick;
    private Listener engine;
    private ModRanks ranks;
    private ModFaces faces;
    /** Someone who is shown anew to one player, at this moment. */
    private UUID blinks;
    private UUID blinksFor;
    private int ticks;
    /** The sky changes slowly; until then the weather a module has just made counts. */
    private String sky;
    private long skyUntil;

    private List<ModulePlatform.Command> wanted = List.of();
    private Object commandsOf;
    private final List<String> ours = new ArrayList<>();
    private final Map<String, List<CommandNode<?>>> replaced = new HashMap<>();
    private List<String> taken = List.of();

    private final Map<String, Set<UUID>> given = new HashMap<>();
    /** vanished player → module that hides them; read by the hooks, partly on network threads */
    private final Map<UUID, String> vanished = new ConcurrentHashMap<>();
    /** vanished player → who cannot see them */
    private final Map<UUID, Set<UUID>> hiddenFrom = new ConcurrentHashMap<>();
    private final Map<UUID, Component> tabNames = new ConcurrentHashMap<>();
    private final Map<UUID, Board> boards = new HashMap<>();
    private final Map<UUID, Seen> seen = new HashMap<>();
    private final Map<UUID, Map<String, Object>> teleports = new HashMap<>();
    private final Set<UUID> left = new HashSet<>();
    /** Work for the end of the tick: only then may chunks be loaded, in the middle of the game's own work that stops the server. */
    private final Queue<Task> later = new ConcurrentLinkedQueue<>();
    /** "module/player" → bar at the top */
    private final Map<String, ServerBossEvent> bars = new HashMap<>();
    private final Map<UUID, Hit> hits = new HashMap<>();
    private final Map<UUID, Integer> clicked = new HashMap<>();
    private Component joinMessage;
    private String deathMessage;
    private boolean pass;

    private static final class Seen {
        private ServerLevel level;
        private Vec3 at;
        private float yaw;
        private float pitch;
        private long since;
        private boolean sneaking;
        private boolean sleeping;
    }

    /** The last damage of a player: the game asks again every tick while something keeps burning or biting. */
    private record Hit(int tick, float amount, String cause, boolean stopped) {
    }

    private record Board(Objective objective, List<String> lines, String[] title) {
    }

    ModModulePlatform(MinecraftServer server, Runnable tick) {
        this.server = server;
        this.tick = tick;
    }

    // ------------------------------------------------------------------ entry points

    /** Every tick of the server, from the main class. */
    static void serverTick() {
        ModModulePlatform p = active;
        if (p != null) {
            p.tick();
        }
    }

    /** A chat message that chat moderation let through. True: Dash showed it (or a module stopped it), the game must not. */
    static boolean chat(ServerPlayer player, String text) {
        ModModulePlatform p = active;
        return p != null && player != null && p.said(player, text);
    }

    public static void joined(ServerPlayer player) {
        guard(p -> p.onJoin(player));
    }

    public static void left(ServerPlayer player) {
        guard(p -> p.onLeft(player));
    }

    public static void respawned(ServerPlayer player) {
        guard(p -> {
            boolean bed = player.getRespawnConfig() != null;
            UUID id = player.getUUID();
            p.later.add(now -> {
                ServerPlayer current = now.player(id);
                if (current != null) {
                    now.again(current);
                    now.engine.event("respawn", id, values("bed", bed));
                }
            });
        });
    }

    public static void died(ServerPlayer player) {
        guard(p -> {
            Entity killer = player.getKillCredit();
            Map<String, Object> v = values("place", place(player), "text", ModuleText.plain(player.getCombatTracker().getDeathMessage().getString()),
                    "killer", killer instanceof ServerPlayer k && k != player ? k.getScoreboardName() : null);
            if (killer instanceof ServerPlayer k && k != player) {
                p.tell("kill", k, about(player));
            }
            p.engine.event("death", player.getUUID(), v);
            p.deathMessage = v.get("message") instanceof String text ? text : null;
        });
    }

    /** A message to everyone. True: a module changed it, the game must not send it. */
    public static boolean message(Component message) {
        ModModulePlatform p = active;
        try {
            return p != null && p.onMessage(message);
        } catch (RuntimeException ex) {
            FabricDash.LOGGER.warn("[Modules] A message was not passed to the modules: {}", ex.toString());
            return false;
        }
    }

    public static boolean vanished(UUID player) {
        ModModulePlatform p = active;
        return p != null && p.vanished.containsKey(player);
    }

    public static boolean hidden(UUID player, UUID viewer) {
        ModModulePlatform p = active;
        if (p != null && player.equals(p.blinks) && viewer.equals(p.blinksFor)) {
            return true;
        }
        return p != null && p.vanished.containsKey(player) && p.hiddenFrom.getOrDefault(player, Set.of()).contains(viewer);
    }

    public static Component tabName(UUID player) {
        ModModulePlatform p = active;
        return p == null ? null : p.tabNames.get(player);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static ServerStatus.Players count(ServerStatus.Players players) {
        ModModulePlatform p = active;
        if (p == null || players == null || p.vanished.isEmpty()) {
            return players;
        }
        List<Object> sample = new ArrayList<>(players.sample());
        sample.removeIf(one -> p.vanished.keySet().stream().anyMatch(id -> String.valueOf(one).contains(id.toString())));
        return new ServerStatus.Players(players.max(), Math.max(0, players.online() - p.vanished.size()), (List) sample);
    }

    public static List<ServerPlayer> seen(List<ServerPlayer> players, Entity viewer) {
        ModModulePlatform p = active;
        if (p == null || p.vanished.isEmpty() || !(viewer instanceof ServerPlayer v)) {
            return players;
        }
        return players.stream().filter(one -> one == v || !hidden(one.getUUID(), v.getUUID())).toList();
    }

    public static Collection<String> seenNames(Collection<String> names, Entity viewer) {
        ModModulePlatform p = active;
        if (p == null || p.vanished.isEmpty() || !(viewer instanceof ServerPlayer v)) {
            return names;
        }
        List<String> out = new ArrayList<>(names);
        for (ServerPlayer one : p.server.getPlayerList().getPlayers()) {
            if (one != v && hidden(one.getUUID(), v.getUUID())) {
                out.remove(one.getScoreboardName());
            }
        }
        return out;
    }

    public static void teleporting(Entity target) {
        if (target instanceof ServerPlayer player) {
            guard(p -> p.teleports.put(player.getUUID(), place(player)));
        }
    }

    public static void teleported(Entity target) {
        if (target instanceof ServerPlayer player) {
            guard(p -> p.moved(player, p.teleports.remove(player.getUUID())));
        }
    }

    // ------------------------------------------------------------------ what players do; true: a module stopped it

    private interface Question {
        boolean ask(ModModulePlatform platform);
    }

    private static boolean asked(String type, Object who, Question question) {
        ModModulePlatform p = active;
        if (p == null || !(who instanceof ServerPlayer) || !p.engine.listens(type)) {
            return false;
        }
        try {
            return question.ask(p);
        } catch (RuntimeException ex) {
            FabricDash.LOGGER.warn("[Modules] An event was not passed to the modules", ex);
            return false;
        }
    }

    private boolean tell(String type, Object player, Object... pairs) {
        if (!(player instanceof ServerPlayer p) || !engine.listens(type)) {
            return false;
        }
        Map<String, Object> v = values(pairs);
        engine.event(type, p.getUUID(), v);
        return Boolean.TRUE.equals(v.get("cancelled"));
    }

    private static Object[] about(Entity e) {
        Component own = e.getCustomName();
        return new Object[]{"type", bare(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType())), "name", e instanceof ServerPlayer p ? p.getScoreboardName() : own == null ? "" : ModuleText.plain(own.getString()),
                "player", e instanceof ServerPlayer p ? p.getUUID() : null, "place", place(e.level(), e.getX(), e.getY(), e.getZ())};
    }

    /** The game already took the item from the picture the player sees. */
    private static void again(Player player, boolean stopped) {
        if (stopped) {
            player.containerMenu.sendAllDataToRemote();
        }
    }

    public static boolean breaks(ServerPlayer player, BlockPos at) {
        return asked("break", player, p -> p.tell("break", player, "block", bare(player.level().getBlockState(at)), "place", place(player.level(), at), "item", bare(player.getMainHandItem())));
    }

    public static boolean places(Player player, BlockPos at, BlockState state) {
        return asked("place", player, p -> {
            boolean stopped = p.tell("place", player, "block", bare(state), "place", place(player.level(), at));
            again(player, stopped);
            return stopped;
        });
    }

    /** {@code at} null: the click went into the air. */
    public static boolean clicks(ServerPlayer player, BlockPos at, ItemStack item) {
        return asked("click", player, p -> {
            Integer last = p.clicked.get(player.getUUID());
            if (at != null) {
                p.clicked.put(player.getUUID(), p.ticks);
            } else if (last != null && Math.abs(p.ticks - last) <= 1) {
                return false; // the second half of a click on a block
            }
            boolean stopped = p.tell("click", player, "block", at == null ? "" : bare(player.level().getBlockState(at)), "place", at == null ? place(player) : place(player.level(), at), "item", bare(item));
            again(player, stopped);
            return stopped;
        });
    }

    public static boolean talks(Player player, Entity entity) {
        return asked("talk", player, p -> p.tell("talk", player, about(entity)));
    }

    public static boolean attacks(Player player, Entity entity) {
        return asked("attack", player, p -> p.tell("attack", player, about(entity)));
    }

    public static boolean hurts(ServerPlayer player, DamageSource source, float amount) {
        return asked("hurt", player, p -> {
            String cause = source.getMsgId();
            if (amount <= 0 || player.getAbilities().invulnerable || player.isDeadOrDying()) {
                return false;
            }
            Hit last = p.hits.get(player.getUUID());
            if (last != null && p.ticks - last.tick() < 10 && p.ticks >= last.tick() && (last.stopped() ? last.cause().equals(cause) : amount <= last.amount())) {
                return last.stopped();
            }
            Entity by = source.getEntity();
            boolean stopped = p.tell("hurt", player, "amount", Math.round(amount * 10) / 10.0, "cause", cause.toLowerCase(Locale.ROOT), "type", by == null ? "" : bare(BuiltInRegistries.ENTITY_TYPE.getKey(by.getType())),
                    "player", by instanceof ServerPlayer a ? a.getUUID() : null);
            p.hits.put(player.getUUID(), new Hit(p.ticks, amount, cause, stopped));
            return stopped;
        });
    }

    public static void killed(Player player, LivingEntity victim) {
        asked("kill", player, p -> !(victim instanceof ServerPlayer) && p.tell("kill", player, about(victim)));
    }

    /** eat, craft, pickup, drop and fish */
    public static void item(String type, Entity player, ItemStack item, int amount) {
        if (!item.isEmpty()) {
            asked(type, player, p -> p.tell(type, player, "item", bare(item), "amount", (double) amount));
        }
    }

    public static void advanced(ServerPlayer player, String id, String title) {
        asked("advancement", player, p -> p.tell("advancement", player, "id", id.replaceFirst("^minecraft:", ""), "title", ModuleText.plain(title.replaceFirst("^\\[(.*)]$", "$1"))));
    }

    public static boolean types(ServerPlayer player, String command) {
        return asked("typed", player, p -> p.tell("typed", player, ModuleWords.typed(command)));
    }

    private interface Task {
        void run(ModModulePlatform platform);
    }

    /** A mistake in a module or in Dash must never stop a player from joining or a server from ticking. */
    private static void guard(Task task) {
        ModModulePlatform p = active;
        if (p != null) {
            try {
                task.run(p);
            } catch (RuntimeException ex) {
                FabricDash.LOGGER.warn("[Modules] An event was not passed to the modules", ex);
            }
        }
    }

    // ------------------------------------------------------------------ life

    @Override
    public void start(Listener listener) {
        engine = listener;
        ranks = new ModRanks(server, listener);
        faces = new ModFaces(server, listener, ranks, this::anew);
        ranks.names = faces::name;
        active = this;
    }

    @Override
    public void stop() {
        for (UUID id : new ArrayList<>(menus.keySet())) {
            menu(id, "", null);
        }
        for (UUID id : new ArrayList<>(vanished.keySet())) {
            vanish(id, null);
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            for (String effect : List.of("god", "freeze", "fly", "speed", "sidebar", "tablist", "tabname", "bossbar", "nick", "skin")) {
                effect(p.getUUID(), effect, Map.of("reset", ""));
            }
        }
        commands(List.of());
        faces.stop();
        ranks.stop();
        active = null;
    }

    private void tick() {
        for (int i = later.size(); i > 0; i--) {
            guard(later.poll());
        }
        long now = System.currentTimeMillis();
        if (commandsOf != null && commandsOf != server.getCommands()) {
            // /reload builds all commands anew
            ours.clear();
            replaced.clear();
            commands(wanted);
            ranks.commands();
        }
        for (ServerPlayer p : new ArrayList<>(server.getPlayerList().getPlayers())) {
            UUID id = p.getUUID();
            Seen s = seen.computeIfAbsent(id, k -> new Seen());
            boolean first = s.level == null;
            if (p.isShiftKeyDown() != s.sneaking) {
                s.sneaking = !s.sneaking;
                engine.event("sneak", id, values("sneaking", s.sneaking));
            }
            if (p.isSleeping() != s.sleeping) {
                s.sleeping = !s.sleeping;
                if (s.sleeping) {
                    engine.event("bed", id, values());
                }
            }
            Vec3 at = p.position();
            // being pushed by water or riding a cart is no activity, looking around or walking is
            if (first || s.yaw != p.getYRot() || s.pitch != p.getXRot()
                    || !p.isPassenger() && !p.isInWater() && !p.isInLava() && (s.level != p.level() || s.at.distanceToSqr(at) > 0.0025)) {
                s.since = now;
            }
            s.level = (ServerLevel) p.level();
            s.at = at;
            s.yaw = p.getYRot();
            s.pitch = p.getXRot();
        }
        if (++ticks % 5 == 0) {
            tick.run();
        }
        if (ticks % 20 == 0) {
            vanished.forEach(this::applyVanish);
            faces.check();
            server.getPlayerList().getPlayers().forEach(this::again);
        }
    }

    /** A new game mode or a respawn resets what the game keeps per player. */
    private void again(ServerPlayer p) {
        UUID id = p.getUUID();
        boolean change = false;
        if (has("god", id) && !p.getAbilities().invulnerable) {
            p.getAbilities().invulnerable = true;
            change = true;
        }
        if (has("fly", id) && !p.getAbilities().mayfly) {
            p.getAbilities().mayfly = true;
            change = true;
        }
        if (change) {
            p.onUpdateAbilities();
        }
    }

    // ------------------------------------------------------------------ commands

    @Override
    public List<String> commands(List<ModulePlatform.Command> commands) {
        wanted = List.copyOf(commands);
        if (ours.isEmpty() && commands.isEmpty()) {
            commandsOf = null;
            return List.of();
        }
        commandsOf = server.getCommands();
        for (String name : ours) {
            ModCommandTree.take(server, name);
            List<CommandNode<?>> before = replaced.get(name);
            if (before != null) {
                ModCommandTree.put(server, before);
            }
        }
        ours.clear();
        replaced.clear();
        List<String> foreign = new ArrayList<>();
        for (ModulePlatform.Command c : commands) {
            ModCommandTree.Handler handler = new ModCommandTree.Handler() {
                @Override
                public boolean mayUse(UUID player) {
                    return engine.mayUse(c.module(), c.name(), player);
                }

                @Override
                public void run(UUID player, List<String> arguments) {
                    Seen s = player == null ? null : seen.get(player);
                    if (s != null) {
                        s.since = System.currentTimeMillis();
                    }
                    engine.run(c.module(), c.name(), player, arguments);
                }

                @Override
                public List<String> complete(UUID player, List<String> arguments) {
                    return engine.complete(c.module(), c.name(), player, arguments);
                }
            };
            List<String> names = new ArrayList<>(List.of(c.name()));
            names.addAll(c.aliases());
            names.add("dash:" + c.name()); // always there, also when another mod has the short name
            for (String name : names) {
                if (ours.contains(name)) {
                    ModCommandTree.take(server, name);
                } else {
                    List<CommandNode<?>> before = ModCommandTree.take(server, name);
                    if (before != null && (!GAME.contains(name) || ModulePlatform.GUARDED.contains(name) || c.test())) {
                        if (name.equals(c.name())) {
                            foreign.add(name);
                        }
                        if (!c.first()) {
                            ModCommandTree.put(server, before);
                            continue;
                        }
                    }
                    if (before != null) {
                        replaced.put(name, before);
                    }
                    ours.add(name);
                }
                ModCommandTree.put(server, ModCommandTree.build(name, handler));
            }
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            server.getCommands().sendCommands(p);
        }
        taken = foreign;
        return taken;
    }

    // ------------------------------------------------------------------ looking things up

    @Override
    public boolean supports(String effect) {
        return EFFECTS.contains(effect) && (!Set.of("vanish", "tabname", "nick", "skin").contains(effect) || ModuleHook.class.isAssignableFrom(ServerPlayer.class));
    }

    private ServerPlayer player(UUID id) {
        return id == null ? null : server.getPlayerList().getPlayer(id);
    }

    @Override
    public List<UUID> online() {
        List<UUID> out = new ArrayList<>();
        server.getPlayerList().getPlayers().forEach(p -> out.add(p.getUUID()));
        return out;
    }

    @Override
    public UUID find(String name) {
        ServerPlayer p = server.getPlayerList().getPlayerByName(name);
        return p == null ? null : p.getUUID();
    }

    @Override
    public void rights() {
        ranks.commands();
    }

    @Override
    public String otherRights() {
        try {
            Class.forName("net.luckperms.api.LuckPermsProvider");
            return "LuckPerms";
        } catch (ClassNotFoundException | LinkageError ex) {
            return null;
        }
    }

    @Override
    public List<Known> knownRights() {
        return ranks.known(GAME, ours);
    }

    /** LuckPerms, if it is installed: the only permission tool that is the same on NeoForge and Fabric. */
    @Override
    public Boolean permission(UUID player, String node) {
        try {
            Object user = call(call(Class.forName("net.luckperms.api.LuckPermsProvider").getMethod("get").invoke(null), "getUserManager"), "getUser", player);
            if (user == null) {
                return null;
            }
            String answer = String.valueOf(call(call(call(user, "getCachedData"), "getPermissionData"), "checkPermission", node));
            return answer.equalsIgnoreCase("true") ? Boolean.TRUE : answer.equalsIgnoreCase("false") ? Boolean.FALSE : null;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            return null;
        }
    }

    /** Calls a public method of an API whose classes are only known at run time, through the interface that declares it. */
    private static Object call(Object on, String method, Object... with) throws ReflectiveOperationException {
        List<Class<?>> types = new ArrayList<>(List.of(on.getClass()));
        for (int i = 0; i < types.size(); i++) {
            Class<?> type = types.get(i);
            types.addAll(List.of(type.getInterfaces()));
            if (type.getSuperclass() != null) {
                types.add(type.getSuperclass());
            }
            if (type.isInterface() && type.getName().startsWith("net.luckperms.api.")) {
                for (Method m : type.getMethods()) {
                    if (m.getName().equals(method) && m.getParameterCount() == with.length && (with.length == 0 || m.getParameterTypes()[0].isInstance(with[0]))) {
                        return m.invoke(on, with);
                    }
                }
            }
        }
        throw new NoSuchMethodException(method);
    }

    static String world(Level level) {
        String id = level.dimension().identifier().toString();
        return switch (id) {
            case "minecraft:overworld" -> "world";
            case "minecraft:the_nether" -> "world_nether";
            case "minecraft:the_end" -> "world_the_end";
            default -> id;
        };
    }

    private ServerLevel level(String name) {
        for (ServerLevel level : server.getAllLevels()) {
            if (world(level).equals(name) || level.dimension().identifier().toString().equals(name)) {
                return level;
            }
        }
        return null;
    }

    private static Map<String, Object> place(ServerPlayer p) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("world", world(p.level()));
        out.put("x", Math.round(p.getX() * 100) / 100.0);
        out.put("y", Math.round(p.getY() * 100) / 100.0);
        out.put("z", Math.round(p.getZ() * 100) / 100.0);
        out.put("yaw", Math.round(p.getYRot() * 10) / 10.0);
        out.put("pitch", Math.round(p.getXRot() * 10) / 10.0);
        return out;
    }

    private static Map<String, Object> place(Level level, double x, double y, double z) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("world", world(level));
        out.put("x", Math.round(x * 100) / 100.0);
        out.put("y", Math.round(y * 100) / 100.0);
        out.put("z", Math.round(z * 100) / 100.0);
        out.put("yaw", 0.0);
        out.put("pitch", 0.0);
        return out;
    }

    private static Map<String, Object> place(Level level, BlockPos at) {
        return place(level, at.getX(), at.getY(), at.getZ());
    }

    /** A name of the game without "minecraft:". */
    private static String bare(Object id) {
        return String.valueOf(id).replaceFirst("^minecraft:", "");
    }

    private static String bare(BlockState state) {
        return bare(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    private static String bare(ItemStack item) {
        return item.isEmpty() ? "" : bare(BuiltInRegistries.ITEM.getKey(item.getItem()));
    }

    private static BlockPos looksAt(ServerPlayer p, double far) {
        return p.pick(far, 1, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
    }

    private static String language(ServerPlayer p) {
        return p.clientInformation().language();
    }

    @Override
    public Object property(UUID player, String key) {
        ServerPlayer p = player(player);
        if (p == null) {
            return null;
        }
        return switch (key) {
            case "name" -> p.getScoreboardName();
            case "world" -> world(p.level());
            case "x" -> (double) p.getBlockX();
            case "y" -> (double) p.getBlockY();
            case "z" -> (double) p.getBlockZ();
            case "place" -> place(p);
            case "health" -> Math.ceil(p.getHealth());
            case "maxhealth" -> (double) p.getMaxHealth();
            case "food" -> (double) p.getFoodData().getFoodLevel();
            case "level" -> (double) p.experienceLevel;
            case "ping" -> (double) p.connection.latency();
            case "mode" -> p.gameMode.getGameModeForPlayer().getName();
            case "op" -> server.getPlayerList().isOp(p.nameAndId());
            case "flying" -> p.getAbilities().flying;
            case "canfly" -> p.getAbilities().mayfly;
            case "sneaking" -> p.isShiftKeyDown();
            case "sleeping" -> p.isSleeping();
            case "vanished" -> vanished.containsKey(player);
            case "frozen" -> FreezeManager.isFrozen(player);
            case "god" -> has("god", player);
            case "idle" -> (double) (seen.containsKey(player) ? (System.currentTimeMillis() - seen.get(player).since) / 1000 : 0);
            case "biome" -> biome((ServerLevel) p.level(), p.blockPosition());
            case "item" -> bare(p.getMainHandItem());
            case "itemname" -> p.getMainHandItem().isEmpty() ? "" : ModuleText.plain(p.getMainHandItem().getHoverName().getString());
            case "itemamount" -> (double) p.getMainHandItem().getCount();
            case "offhand" -> bare(p.getOffhandItem());
            case "below" -> bare(p.level().getBlockState(p.getY() % 1 == 0 ? p.blockPosition().below() : p.blockPosition()));
            case "target" -> {
                BlockPos at = looksAt(p, 6);
                yield at == null ? "" : bare(p.level().getBlockState(at));
            }
            case "targetplace" -> {
                BlockPos at = looksAt(p, 64);
                yield at == null ? null : place(p.level(), at);
            }
            case "sprinting" -> p.isSprinting();
            case "swimming" -> p.isSwimming();
            case "gliding" -> p.isFallFlying();
            case "burning" -> p.getRemainingFireTicks() > 0;
            case "wet" -> p.isInWater();
            case "ground" -> p.onGround();
            case "riding" -> p.isPassenger();
            case "exp" -> (double) Math.round(p.experienceProgress * 100);
            case "freeslots" -> {
                int free = 0;
                for (int i = 0; i < 36; i++) {
                    free += p.getInventory().getItem(i).isEmpty() ? 1 : 0;
                }
                yield (double) free;
            }
            case "mobkills" -> (double) p.getStats().getValue(Stats.CUSTOM.get(Stats.MOB_KILLS));
            case "language" -> language(p);
            case "playtime" -> p.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) / 20.0;
            case "kills" -> (double) p.getStats().getValue(Stats.CUSTOM.get(Stats.PLAYER_KILLS));
            case "deaths" -> (double) p.getStats().getValue(Stats.CUSTOM.get(Stats.DEATHS));
            default -> null;
        };
    }

    @Override
    public Object server(String key) {
        long time = Math.floorMod(server.overworld().getDefaultClockTime(), 24000L);
        return switch (key) {
            case "max" -> (double) server.getMaxPlayers();
            case "tps" -> Math.min(20, Math.round(1e10 / Math.max(1, server.getAverageTickTimeNanos())) / 10.0);
            case "world" -> world(server.overworld());
            case "worlds" -> {
                List<Object> out = new ArrayList<>();
                server.getAllLevels().forEach(l -> out.add(world(l)));
                yield out;
            }
            case "time" -> String.format(Locale.ROOT, "%02d:%02d", (time / 1000 + 6) % 24, time % 1000 * 60 / 1000);
            case "night" -> time >= 12542 && time <= 23459;
            case "weather" -> System.nanoTime() < skyUntil ? sky : server.overworld().isThundering() ? "thunder" : server.overworld().isRaining() ? "rain" : "clear";
            default -> null;
        };
    }

    // ------------------------------------------------------------------ text

    static MutableComponent component(String text) {
        MutableComponent out = Component.empty();
        for (ModuleText.Piece piece : ModuleText.pieces(text)) {
            MutableComponent part = colored(piece.text());
            String v = piece.click();
            if (v != null) {
                Component hoverText = Component.literal(v);
                ClickEvent click;
                if (v.startsWith("/")) {
                    click = new ClickEvent.RunCommand(v);
                } else {
                    click = new ClickEvent.OpenUrl(URI.create(v));
                }
                Style style = Style.EMPTY.withClickEvent(click);
                style = style.withHoverEvent(new HoverEvent.ShowText(hoverText));
                part.withStyle(style);
            }
            out.append(part);
        }
        return out;
    }

    private static MutableComponent colored(String text) {
        MutableComponent out = Component.empty();
        Style style = Style.EMPTY;
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) != '§' || i + 1 == text.length()) {
                run.append(text.charAt(i));
                continue;
            }
            if (!run.isEmpty()) {
                out.append(Component.literal(run.toString()).withStyle(style));
                run.setLength(0);
            }
            char code = Character.toLowerCase(text.charAt(++i));
            int color = Character.digit(code, 16);
            if (code == 'x' && i + 12 < text.length()) {
                style = Style.EMPTY.withColor(TextColor.fromRgb(Integer.parseInt(text.substring(i + 1, i + 13).replace("§", ""), 16)));
                i += 12;
            } else if (color >= 0) {
                style = Style.EMPTY.withColor(TextColor.fromRgb(COLORS[color]));
            } else {
                style = switch (code) {
                    case 'k' -> style.withObfuscated(true);
                    case 'l' -> style.withBold(true);
                    case 'm' -> style.withStrikethrough(true);
                    case 'n' -> style.withUnderlined(true);
                    case 'o' -> style.withItalic(true);
                    default -> Style.EMPTY;
                };
            }
        }
        return out.append(Component.literal(run.toString()).withStyle(style));
    }

    @Override
    public void tell(UUID player, String text) {
        ServerPlayer p = player(player);
        for (String line : text.split("\n")) {
            if (player == null) {
                server.sendSystemMessage(component(line));
            } else if (p != null) {
                p.sendSystemMessage(component(line));
            }
        }
    }

    @Override
    public void console(String command) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
    }

    // ------------------------------------------------------------------ effects

    private boolean has(String effect, UUID id) {
        return given.getOrDefault(effect, Set.of()).contains(id);
    }

    private void give(String effect, UUID id, boolean on) {
        Set<UUID> set = given.computeIfAbsent(effect, k -> new HashSet<>());
        if (on) {
            set.add(id);
        } else {
            set.remove(id);
        }
    }

    private static double number(Map<String, Object> v, String key, double standard, double min, double max) {
        return v.get(key) == null ? standard : Math.max(min, Math.min(max, ModuleExpr.number(v.get(key))));
    }

    @Override
    public void effect(UUID id, String effect, Map<String, Object> v) {
        if (effect.equals("skipnight")) {
            // the game wakes everybody up as soon as it is day
            silent("time set day");
            silent("weather clear");
            return;
        }
        if (id == null) {
            world(effect, v);
            return;
        }
        ServerPlayer p = player(id);
        if (p == null) {
            return;
        }
        boolean reset = v.containsKey("reset");
        boolean on = !reset && ModuleExpr.truthy(v.get("value"));
        switch (effect) {
            case "teleport" -> teleport(p, v.get("place"));
            case "spread" -> spread(p, v);
            case "give" -> items(v.get("value")).forEach(item -> {
                p.getInventory().add(item);
                if (!item.isEmpty()) {
                    ItemEntity rest = new ItemEntity(p.level(), p.getX(), p.getY(), p.getZ(), item.copy());
                    rest.setPickUpDelay(20);
                    p.level().addFreshEntity(rest);
                }
            });
            case "heal" -> {
                if (on && !p.isDeadOrDying()) {
                    p.setHealth(p.getMaxHealth());
                    p.clearFire();
                }
            }
            case "feed" -> {
                if (on) {
                    p.getFoodData().setFoodLevel(20);
                    p.getFoodData().setSaturation(10);
                }
            }
            case "fly" -> {
                if (reset && !has("fly", id)) {
                    return;
                }
                give("fly", id, on);
                GameType mode = p.gameMode.getGameModeForPlayer();
                boolean always = mode == GameType.CREATIVE || mode == GameType.SPECTATOR;
                p.getAbilities().mayfly = on || always;
                if (!on && !always) {
                    p.getAbilities().flying = false;
                    p.resetFallDistance();
                }
                p.onUpdateAbilities();
            }
            case "speed" -> {
                if (reset && !has("speed", id)) {
                    return;
                }
                double s = reset ? 1 : number(v, "value", 1, 1, 10);
                float walk = (float) (0.1 + (s - 1) * 0.4 / 9);
                p.getAbilities().setWalkingSpeed(walk);
                p.getAbilities().setFlyingSpeed((float) (0.05 + (s - 1) * 0.45 / 9));
                AttributeInstance attribute = p.getAttribute(Attributes.MOVEMENT_SPEED);
                if (attribute != null) {
                    attribute.setBaseValue(walk);
                }
                p.onUpdateAbilities();
                give("speed", id, s != 1);
            }
            case "god" -> {
                if (reset && !has("god", id)) {
                    return;
                }
                give("god", id, on);
                GameType mode = p.gameMode.getGameModeForPlayer();
                p.getAbilities().invulnerable = on || mode == GameType.CREATIVE || mode == GameType.SPECTATOR;
                p.onUpdateAbilities();
            }
            case "freeze" -> {
                if (reset && !has("freeze", id)) {
                    return;
                }
                if (on) {
                    FreezeManager.freeze(id);
                } else {
                    FreezeManager.unfreeze(id);
                }
                give("freeze", id, on);
            }
            case "vanish" -> {
                if (!reset || vanished.containsKey(id)) {
                    vanish(id, on ? (String) v.get("module") : null);
                }
            }
            case "mode" -> {
                GameType mode = GameType.byName(ModuleText.plain(v.get("mode")).toLowerCase(Locale.ROOT), null);
                if (mode == null) {
                    throw new Problem("'" + v.get("mode") + "' is not a game mode");
                }
                p.setGameMode(mode);
                again(p);
            }
            case "effect" -> potion(p, v);
            case "kick" -> p.connection.disconnect(component(String.valueOf(v.get("reason"))));
            case "sound" -> {
                String name = ModuleText.plain(v.get("sound")).toLowerCase(Locale.ROOT);
                if (name.isEmpty()) {
                    return;
                }
                Identifier id2 = Identifier.tryParse(name);
                if (id2 == null) {
                    throw new Problem("'" + name + "' is not a sound");
                }
                p.connection.send(new ClientboundSoundPacket(Holder.direct(SoundEvent.createVariableRangeEvent(id2)), SoundSource.MASTER, p.getX(), p.getY(), p.getZ(),
                        (float) number(v, "volume", 1, 0, 10), (float) number(v, "pitch", 1, 0.5, 2), ThreadLocalRandom.current().nextLong()));
            }
            case "title" -> {
                p.connection.send(new ClientboundSetTitlesAnimationPacket(6, (int) (number(v, "seconds", 3, 0.5, 60) * 20), 12));
                p.connection.send(new ClientboundSetSubtitleTextPacket(component(String.valueOf(v.getOrDefault("subtitle", "")))));
                p.connection.send(new ClientboundSetTitleTextPacket(component(String.valueOf(v.get("title")))));
            }
            case "actionbar" -> p.connection.send(new ClientboundSetActionBarTextPacket(component(String.valueOf(v.get("text")))));
            case "xp" -> p.giveExperiencePoints((int) number(v, "value", 0, -1_000_000, 1_000_000));
            case "levels" -> p.setExperienceLevels((int) number(v, "value", 0, 0, 100_000));
            case "health" -> {
                if (!p.isDeadOrDying()) {
                    double health = number(v, "value", 20, 0, p.getMaxHealth());
                    if (health > 0) {
                        p.setHealth((float) health);
                    } else {
                        silent(at(p), "kill " + id);
                    }
                }
            }
            case "food" -> p.getFoodData().setFoodLevel((int) number(v, "value", 20, 0, 20));
            case "hurt" -> {
                double amount = number(v, "value", 0, 0, 10_000);
                if (amount > 0) {
                    silent(at(p), "damage " + id + " " + String.format(Locale.ROOT, "%.2f", amount));
                }
            }
            case "burn" -> p.setRemainingFireTicks((int) (number(v, "value", 0, 0, 3600) * 20));
            case "push" -> {
                double forward = number(v, "forward", 0, -10, 10);
                double yaw = Math.toRadians(p.getYRot());
                p.setDeltaMovement(-Math.sin(yaw) * forward, number(v, "value", 0, -10, 10), Math.cos(yaw) * forward);
                p.connection.send(new ClientboundSetEntityMotionPacket(p));
                p.resetFallDistance();
            }
            case "clearitems" -> {
                if (on) {
                    p.getInventory().clearContent();
                }
            }
            case "respawnpoint" -> {
                Spot to = spot(v.get("value"));
                silent(server.createCommandSourceStack().withLevel(to.level()), "spawnpoint " + id + " " + to.pos().getX() + " " + to.pos().getY() + " " + to.pos().getZ());
            }
            case "equip" -> equip(p, v);
            case "particle" -> particle(p, v);
            case "bossbar" -> bar(p, v);
            case "sidebar" -> sidebar(p, v);
            case "nametag" -> ranks.tag(p, v);
            case "nick" -> faces.nick(p, reset ? null : v);
            case "skin" -> faces.skin(p, reset ? null : v);
            case "tablist" -> {
                if (reset && !has("tablist", id)) {
                    return;
                }
                p.connection.send(new ClientboundTabListPacket(component(reset ? "" : String.valueOf(v.get("header"))), component(reset ? "" : String.valueOf(v.get("footer")))));
                give("tablist", id, !reset);
            }
            case "tabname" -> {
                String text = reset ? "" : String.valueOf(v.get("text"));
                if (text.isEmpty() ? tabNames.remove(id) == null : component(text).equals(tabNames.put(id, component(text)))) {
                    return;
                }
                toViewers(p, new ClientboundPlayerInfoUpdatePacket(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME, p));
            }
            case "open" -> open(p, ModuleText.plain(v.get("what")));
            default -> throw new Problem("'" + effect + "' does not work on this server");
        }
    }

    private void silent(String command) {
        silent(server.createCommandSourceStack(), command);
    }

    private void silent(CommandSourceStack source, String command) {
        server.getCommands().performPrefixedCommand(source.withSuppressedOutput(), command);
    }

    private CommandSourceStack at(ServerPlayer p) {
        return server.createCommandSourceStack().withLevel((ServerLevel) p.level()).withPosition(p.position());
    }

    // ------------------------------------------------------------------ the world

    private record Spot(ServerLevel level, Vec3 at) {
        BlockPos pos() {
            return BlockPos.containing(at);
        }

        String text() {
            return String.format(Locale.ROOT, "%.2f %.2f %.2f", at.x, at.y, at.z);
        }
    }

    private Spot spot(Object value) {
        if (!(value instanceof Map<?, ?> m) || m.get("world") == null) {
            throw new Problem("this is not a place");
        }
        ServerLevel level = level(String.valueOf(m.get("world")));
        if (level == null) {
            throw new Problem("the world '" + m.get("world") + "' is not loaded");
        }
        Vec3 at = new Vec3(ModuleExpr.number(m.get("x")), ModuleExpr.number(m.get("y")), ModuleExpr.number(m.get("z")));
        if (Math.abs(at.x) > 29_999_984 || Math.abs(at.z) > 29_999_984) {
            throw new Problem("this place is outside the world");
        }
        return new Spot(level, at);
    }

    private static String biome(ServerLevel level, BlockPos at) {
        return bare(level.getBiome(at).getRegisteredName());
    }

    @Override
    public Object look(String what, Map<String, Object> place, double radius, String type) {
        Spot s = spot(place);
        BlockPos at = s.pos();
        if (!s.level().hasChunk(at.getX() >> 4, at.getZ() >> 4)) {
            return null;
        }
        return switch (what) {
            case "block" -> bare(s.level().getBlockState(at));
            case "biome" -> biome(s.level(), at);
            case "surface" -> {
                Map<String, Object> out = new LinkedHashMap<>(place);
                out.put("y", (double) s.level().getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()));
                yield out;
            }
            case "mobs" -> (double) s.level().getEntitiesOfClass(Entity.class, new AABB(at).inflate(radius), e -> !(e instanceof Player) && e.position().distanceToSqr(s.at()) <= radius * radius
                    && (type.isEmpty() ? e instanceof LivingEntity : bare(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType())).equals(type))).size();
            default -> null;
        };
    }

    @Override
    public int count(UUID player, String item) {
        ServerPlayer p = player(player);
        int sum = 0;
        if (p != null) {
            String wanted = item.trim().toLowerCase(Locale.ROOT).replaceFirst("^minecraft:", "");
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                ItemStack one = p.getInventory().getItem(i);
                sum += bare(one).equals(wanted) ? one.getCount() : 0;
            }
        }
        return sum;
    }

    private BlockState blockState(Object value) {
        String name = ModuleText.plain(value).toLowerCase(Locale.ROOT).trim();
        BlockState state;
        try {
            state = BlockStateParser.parseForBlock(server.registryAccess().lookupOrThrow(Registries.BLOCK), name, false).blockState();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ex) {
            throw new Problem("the block '" + name + "' does not exist");
        }
        if (bare(state).matches(".*command_block|structure_block|jigsaw|test_block|test_instance_block")) {
            throw new Problem("the block '" + name + "' is not allowed in modules");
        }
        return state;
    }

    private static void inHeight(Spot s) {
        if (s.level().isOutsideBuildHeight(s.pos())) {
            throw new Problem("this place is above or below the world");
        }
    }

    /** The full name of something the game knows, or null. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private <T> Holder<T> known(net.minecraft.resources.ResourceKey<? extends net.minecraft.core.Registry<T>> registry, String name) {
        Identifier id = Identifier.tryParse(name);
        for (Holder<T> one : (List<Holder<T>>) (List) server.registryAccess().lookupOrThrow(registry).listElements().toList()) {
            if (id != null && one.is(id)) {
                return one;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private void world(String effect, Map<String, Object> v) {
        String name = v.get("world") == null ? "" : ModuleExpr.text(v.get("world"));
        ServerLevel world = name.isEmpty() ? server.overworld() : level(name);
        if (world == null) {
            throw new Problem("the world '" + name + "' is not loaded");
        }
        switch (effect) {
            case "block" -> {
                Spot s = spot(v.get("at"));
                inHeight(s);
                s.level().setBlock(s.pos(), blockState(v.get("value")), 3);
            }
            case "fill" -> {
                BlockState state = blockState(v.get("value"));
                Spot a = spot(v.get("from"));
                Spot b = spot(v.get("to"));
                inHeight(a);
                inHeight(b);
                for (BlockPos at : BlockPos.betweenClosed(a.pos(), b.pos())) {
                    a.level().setBlock(at, state, 2 | 16);
                }
            }
            case "summon" -> {
                String type = ModuleText.plain(v.get("value")).toLowerCase(Locale.ROOT).trim();
                Spot s = spot(v.get("at"));
                if (known(Registries.ENTITY_TYPE, type) == null || type.contains("command_block") || bare(type).equals("player")) {
                    throw new Problem("'" + type + "' cannot be summoned");
                }
                s.level().getChunk(s.pos().getX() >> 4, s.pos().getZ() >> 4);
                for (int i = (int) number(v, "count", 1, 1, 50); i > 0; i--) {
                    silent(server.createCommandSourceStack().withLevel(s.level()), "summon " + type + " " + s.text());
                }
                String called = v.get("name") == null ? "" : String.valueOf(v.get("name"));
                if (!called.isEmpty()) {
                    for (Entity made : s.level().getEntitiesOfClass(Entity.class, new AABB(s.pos()).inflate(1.5), e -> e.tickCount == 0 && !(e instanceof Player) && e.getCustomName() == null)) {
                        made.setCustomName(component(called));
                        made.setCustomNameVisible(true);
                    }
                }
            }
            case "drop" -> {
                Spot s = spot(v.get("at"));
                items(v.get("value")).forEach(item -> s.level().addFreshEntity(new ItemEntity(s.level(), s.at().x, s.at().y, s.at().z, item)));
            }
            case "explode" -> {
                Spot s = spot(v.get("at"));
                s.level().explode(null, s.at().x, s.at().y, s.at().z, (float) number(v, "value", 2, 0, 10),
                        ModuleExpr.truthy(v.get("breaks")) ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
            }
            case "lightning" -> {
                Spot s = spot(v.get("value"));
                LightningBolt bolt = new LightningBolt((EntityType<? extends LightningBolt>) known(Registries.ENTITY_TYPE, "lightning_bolt").value(), s.level());
                bolt.setPos(s.at().x, s.at().y, s.at().z);
                bolt.setVisualOnly(!ModuleExpr.truthy(v.get("harm")));
                s.level().addFreshEntity(bolt);
            }
            case "weather" -> {
                String to = String.valueOf(v.get("value"));
                if (!List.of("clear", "rain", "thunder").contains(to)) {
                    throw new Problem("the weather is clear, rain or thunder");
                }
                silent(server.createCommandSourceStack().withLevel(world), "weather " + to + " 600s");
                if (world == server.overworld()) {
                    sky = to;
                    skyUntil = System.nanoTime() + 5_000_000_000L;
                }
            }
            case "clock" -> silent(server.createCommandSourceStack().withLevel(world), "time set " + ModuleWords.ticks(String.valueOf(v.get("value"))));
            default -> throw new Problem("'" + effect + "' does not work on this server");
        }
    }

    private void equip(ServerPlayer p, Map<String, Object> v) {
        List<ItemStack> items = items(v.get("value"));
        String slot = v.get("slot") == null ? "hand" : ModuleExpr.text(v.get("slot"));
        EquipmentSlot where = switch (slot) {
            case "hand" -> EquipmentSlot.MAINHAND;
            case "offhand" -> EquipmentSlot.OFFHAND;
            case "head" -> EquipmentSlot.HEAD;
            case "chest" -> EquipmentSlot.CHEST;
            case "legs" -> EquipmentSlot.LEGS;
            case "feet" -> EquipmentSlot.FEET;
            default -> throw new Problem("the slot is hand, offhand, head, chest, legs or feet");
        };
        ItemStack before = p.getItemBySlot(where).copy();
        p.setItemSlot(where, items.isEmpty() ? ItemStack.EMPTY : items.get(0));
        if (!before.isEmpty()) {
            p.getInventory().add(before);
            if (!before.isEmpty()) {
                p.level().addFreshEntity(new ItemEntity(p.level(), p.getX(), p.getY(), p.getZ(), before));
            }
        }
    }

    private void particle(ServerPlayer p, Map<String, Object> v) {
        String name = ModuleText.plain(v.get("particle")).toLowerCase(Locale.ROOT).trim();
        if (known(Registries.PARTICLE_TYPE, name) == null) {
            throw new Problem("the particle '" + name + "' does not exist");
        }
        Spot s = v.get("at") == null ? new Spot((ServerLevel) p.level(), p.position().add(0, 1, 0)) : spot(v.get("at"));
        if (s.level() != p.level()) {
            return;
        }
        String full = bare(name).equals("dust") ? "minecraft:dust{color:[1.0,0.0,0.0],scale:1.0}" : name;
        String spread = String.format(Locale.ROOT, "%.2f", number(v, "spread", 0.3, 0, 32));
        silent(server.createCommandSourceStack().withLevel(s.level()), "particle " + full + " " + s.text() + " " + spread + " " + spread + " " + spread + " "
                + String.format(Locale.ROOT, "%.3f", number(v, "motion", 0, 0, 10)) + " " + (int) number(v, "count", 10, 1, 500) + " force " + p.getUUID());
    }

    /** The game wants an own id for a bar since 26.1. */
    private static ServerBossEvent newBar(Component title) {
        try {
            java.lang.reflect.Constructor<?> c = ServerBossEvent.class.getConstructors()[0];
            BossEvent.BossBarColor color = BossEvent.BossBarColor.WHITE;
            BossEvent.BossBarOverlay overlay = BossEvent.BossBarOverlay.PROGRESS;
            return (ServerBossEvent) (c.getParameterCount() == 4 ? c.newInstance(UUID.randomUUID(), title, color, overlay) : c.newInstance(title, color, overlay));
        } catch (ReflectiveOperationException ex) {
            throw new Problem("'bossbar' does not work on this server");
        }
    }

    private void bar(ServerPlayer p, Map<String, Object> v) {
        String module = String.valueOf(v.containsKey("reset") ? v.get("reset") : v.get("module"));
        if (!v.containsKey("text")) {
            bars.entrySet().removeIf(e -> {
                boolean gone = e.getKey().endsWith("/" + p.getUUID()) && (module.isEmpty() || e.getKey().startsWith(module + "/"));
                if (gone) {
                    e.getValue().removeAllPlayers();
                }
                return gone;
            });
            return;
        }
        BossEvent.BossBarColor color = null;
        for (BossEvent.BossBarColor one : BossEvent.BossBarColor.values()) {
            color = one.getName().equalsIgnoreCase(ModuleText.plain(v.get("color"))) ? one : color;
        }
        if (color == null) {
            throw new Problem("the colour of the bar is pink, blue, red, green, yellow, purple or white");
        }
        Component title = component(String.valueOf(v.get("text")));
        ServerBossEvent bar = bars.computeIfAbsent(module + "/" + p.getUUID(), k -> newBar(title));
        bar.setName(title);
        bar.setColor(color);
        bar.setProgress((float) (number(v, "progress", 100, 0, 100) / 100));
        bar.addPlayer(p);
    }

    private void toViewers(ServerPlayer about, Packet<?> packet) {
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (other == about || !hidden(about.getUUID(), other.getUUID())) {
                other.connection.send(packet);
            }
        }
    }

    private void potion(ServerPlayer p, Map<String, Object> v) {
        String name = ModuleText.plain(v.get("effect")).toLowerCase(Locale.ROOT);
        Identifier id = Identifier.tryParse(name);
        Holder<MobEffect> type = null;
        for (Holder<MobEffect> one : server.registryAccess().lookupOrThrow(Registries.MOB_EFFECT).listElements().toList()) {
            if (id != null && one.is(id)) {
                type = one;
            }
        }
        if (type == null) {
            throw new Problem("the potion effect '" + name + "' does not exist");
        }
        double seconds = number(v, "seconds", 30, 0, 86_400);
        if (seconds == 0) {
            p.removeEffect(type);
        } else {
            p.addEffect(new MobEffectInstance(type, (int) (seconds * 20), (int) number(v, "level", 1, 1, 256) - 1));
        }
    }

    private static void open(ServerPlayer p, String what) {
        switch (what) {
            case "workbench" -> p.openMenu(new SimpleMenuProvider((id, inventory, who) -> new CraftingMenu(id, inventory, ContainerLevelAccess.create(p.level(), p.blockPosition())) {
                @Override
                public boolean stillValid(Player player) {
                    return true;
                }
            }, Component.translatable("container.crafting")));
            case "enderchest" -> p.openMenu(new SimpleMenuProvider((id, inventory, who) -> ChestMenu.threeRows(id, inventory, p.getEnderChestInventory()),
                    Component.translatable("container.enderchest")));
            case "trash" -> p.openMenu(new SimpleMenuProvider((id, inventory, who) -> ChestMenu.sixRows(id, inventory), Component.literal("Trash")));
            default -> throw new Problem("'" + what + "' cannot be opened (workbench, enderchest or trash)");
        }
    }

    // ------------------------------------------------------------------ teleport

    private void teleport(ServerPlayer p, Object value) {
        if (!(value instanceof Map<?, ?> m) || m.get("world") == null) {
            throw new Problem("this is not a place");
        }
        ServerLevel level = level(String.valueOf(m.get("world")));
        if (level == null) {
            throw new Problem("the world '" + m.get("world") + "' is not loaded");
        }
        double x = ModuleExpr.number(m.get("x"));
        double z = ModuleExpr.number(m.get("z"));
        if (Math.abs(x) > 29_999_984 || Math.abs(z) > 29_999_984) {
            throw new Problem("this place is outside the world");
        }
        move(p, level, x, ModuleExpr.number(m.get("y")), z, (float) ModuleExpr.number(m.get("yaw")), (float) ModuleExpr.number(m.get("pitch")));
    }

    private void move(ServerPlayer p, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        Map<String, Object> from = place(p);
        p.stopRiding();
        p.teleportTo(level, x, y, z, Set.of(), yaw, pitch, true);
        p.resetFallDistance();
        moved(p, from);
    }

    private void moved(ServerPlayer p, Map<String, Object> from) {
        Map<String, Object> to = place(p);
        if (from == null) {
            return;
        }
        double dx = (double) from.get("x") - (double) to.get("x");
        double dy = (double) from.get("y") - (double) to.get("y");
        double dz = (double) from.get("z") - (double) to.get("z");
        if (!from.get("world").equals(to.get("world")) || dx * dx + dy * dy + dz * dz > 25) {
            engine.event("teleport", p.getUUID(), values("from", from, "to", to));
        }
    }

    private void spread(ServerPlayer p, Map<String, Object> v) {
        String name = v.get("world") == null ? "" : ModuleExpr.text(v.get("world"));
        ServerLevel level = name.isEmpty() ? (ServerLevel) p.level() : level(name);
        if (level == null || level.dimension() == Level.NETHER) {
            throw new Problem(level == null ? "the world '" + name + "' is not loaded" : "a random teleport does not work in the Nether");
        }
        double border = level.getWorldBorder().getSize() / 2 - 16;
        double max = Math.max(1, Math.min(border, number(v, "value", 1000, 1, 1_000_000)));
        attempt(p.getUUID(), level, number(v, "min", 0, 0, max), max, SPREAD_TRIES);
    }

    private void attempt(UUID id, ServerLevel level, double min, double max, int tries) {
        ServerPlayer p = player(id);
        if (p == null || active != this) {
            return;
        }
        if (tries == 0) {
            tell(id, ModuleWords.get(language(p), "nospot"));
            return;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double angle = random.nextDouble(Math.PI * 2);
        double away = Math.sqrt(min * min + random.nextDouble() * (max * max - min * min));
        int x = (int) Math.floor(level.getWorldBorder().getCenterX() + Math.cos(angle) * away);
        int z = (int) Math.floor(level.getWorldBorder().getCenterZ() + Math.sin(angle) * away);
        // asked from another thread, the game builds the chunk without making the server wait for it
        CompletableFuture.supplyAsync(() -> level.getChunkSource().getChunkFuture(x >> 4, z >> 4, ChunkStatus.FULL, true)).thenCompose(f -> f)
                .whenComplete((chunk, error) -> later.add(now -> {
                    level.getChunk(x >> 4, z >> 4); // is there already, but may have been put away again
                    BlockPos feet = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
                    ServerPlayer current = player(id);
                    if (current != null && error == null && safe(level, feet)) {
                        move(current, level, x + 0.5, feet.getY(), z + 0.5, current.getYRot(), 0);
                    } else {
                        attempt(id, level, min, max, tries - 1);
                    }
                }));
    }

    private static boolean safe(ServerLevel level, BlockPos feet) {
        BlockState ground = level.getBlockState(feet.below());
        for (Block bad : List.of(Blocks.MAGMA_BLOCK, Blocks.CACTUS, Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE, Blocks.POWDER_SNOW, Blocks.POINTED_DRIPSTONE)) {
            if (ground.is(bad)) {
                return false;
            }
        }
        return ground.isFaceSturdy(level, feet.below(), Direction.UP) && !ground.is(BlockTags.LEAVES) && free(level, feet) && free(level, feet.above());
    }

    private static boolean free(ServerLevel level, BlockPos at) {
        BlockState state = level.getBlockState(at);
        return state.getCollisionShape(level, at).isEmpty() && state.getFluidState().isEmpty() && !state.is(BlockTags.FIRE);
    }

    // ------------------------------------------------------------------ items

    /** "diamond_sword 1 sharpness:3 name:My_Sword", or an item saved by {@link #inventory}. */
    private List<ItemStack> items(Object value) {
        List<ItemStack> out = new ArrayList<>();
        Collection<?> all = value instanceof Collection<?> c ? c : value == null ? List.of() : List.of(value);
        int entries = 0;
        for (Object one : all) {
            String text = ModuleExpr.text(one).trim();
            if (text.isEmpty()) {
                continue;
            }
            if (++entries > 100) {
                throw new Problem("more than 100 items at once");
            }
            if (text.startsWith("saved:")) {
                out.add(saved(text));
            } else {
                written(text, out);
            }
        }
        return out;
    }

    private void written(String text, List<ItemStack> out) {
        String[] parts = text.split("\\s+");
        int amount = 1;
        String name = null;
        List<String> enchantments = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            int colon = parts[i].indexOf(':');
            String key = colon < 0 ? parts[i] : parts[i].substring(0, colon).toLowerCase(Locale.ROOT);
            String rest = colon < 0 ? "" : parts[i].substring(colon + 1);
            if (colon < 0) {
                amount = (int) Math.max(1, Math.min(2304, ModuleExpr.number(key)));
            } else if (key.equals("name")) {
                name = rest.replace('_', ' ');
            } else if (key.matches("[a-z_]+")) {
                enchantments.add("\"minecraft:" + key + "\":" + (int) Math.max(1, Math.min(255, ModuleExpr.number(rest))));
            } else {
                throw new Problem("the enchantment '" + key + "' does not exist");
            }
        }
        String item = ModuleText.plain(parts[0]).toLowerCase(Locale.ROOT);
        if (Identifier.tryParse(item) == null) {
            throw new Problem("the item '" + item + "' does not exist");
        }
        ItemStack made;
        try {
            made = new ModPlayerEditPlatform(server).parse(item + (enchantments.isEmpty() ? "" : "[enchantments={" + String.join(",", enchantments) + "}]"));
        } catch (IllegalArgumentException ex) {
            throw new Problem("the item '" + text + "' cannot be made: " + ex.getMessage());
        }
        if (name != null) {
            made.set(DataComponents.CUSTOM_NAME, Component.empty().withStyle(Style.EMPTY.withItalic(false)).append(component(name)));
        }
        for (int left = amount; left > 0; left -= made.getMaxStackSize()) {
            ItemStack stack = made.copy();
            stack.setCount(Math.min(left, made.getMaxStackSize()));
            out.add(stack);
        }
    }

    private ItemStack saved(String text) {
        try {
            if (text.startsWith("saved:json:")) {
                String json = new String(Base64.getDecoder().decode(text.substring("saved:json:".length())), StandardCharsets.UTF_8);
                return ItemStack.CODEC.parse(server.registryAccess().createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(json)).getOrThrow();
            }
        } catch (RuntimeException ex) {
            // reported below
        }
        throw new Problem("a saved item cannot be read");
    }

    @Override
    public List<Object> inventory(UUID player) {
        List<Object> out = new ArrayList<>();
        ServerPlayer p = player(player);
        if (p != null) {
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                ItemStack item = p.getInventory().getItem(i);
                if (!item.isEmpty()) {
                    String json = ItemStack.CODEC.encodeStart(server.registryAccess().createSerializationContext(JsonOps.INSTANCE), item).getOrThrow().toString();
                    out.add("saved:json:" + Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8)));
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ sidebar

    /** player → the menu of a module they look at */
    private final Map<UUID, Menu> menus = new HashMap<>();

    /** A chest that only shows buttons: nothing can be put in or taken out. */
    private final class Menu extends ChestMenu {
        private final UUID owner;
        private final String title;
        private final SimpleContainer buttons;

        private Menu(MenuType<?> type, int id, net.minecraft.world.entity.player.Inventory inventory, SimpleContainer buttons, UUID owner, String title) {
            super(type, id, inventory, buttons, buttons.getContainerSize() / 9);
            this.owner = owner;
            this.title = title;
            this.buttons = buttons;
        }

        @Override
        public void clicked(int slot, int button, ContainerInput actionType, Player who) {
            if (slot < 0 || slot >= buttons.getContainerSize() || button != 0 && button != 1) {
                return;
            }
            String kind = switch (actionType.name()) {
                case "QUICK_MOVE" -> "shift";
                case "PICKUP" -> button == 1 ? "right" : "left";
                default -> null;
            };
            if (kind != null) {
                // the game must finish the click before another menu may open
                later.add(platform -> {
                    if (menus.get(owner) == this) {
                        engine.click(owner, slot, kind);
                    }
                });
            }
        }

        @Override
        public ItemStack quickMoveStack(Player who, int slot) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player who) {
            return true;
        }

        @Override
        public void removed(Player who) {
            super.removed(who);
            if (menus.get(owner) == this) {
                menus.remove(owner);
                engine.closed(owner);
            }
        }
    }

    @Override
    public void menu(UUID player, String title, List<MenuItem> slots) {
        ServerPlayer p = player(player);
        Menu open = menus.get(player);
        if (slots == null) {
            if (menus.remove(player) != null && p != null) {
                p.closeContainer();
            }
            return;
        }
        if (p == null) {
            return;
        }
        if (open != null && open.title.equals(title) && open.buttons.getContainerSize() == slots.size()) {
            fill(open.buttons, slots);
            return;
        }
        SimpleContainer buttons = new SimpleContainer(slots.size());
        fill(buttons, slots);
        MenuType<?> type = switch (slots.size() / 9) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
        menus.remove(player); // the menu before is closed by the game and must not count as closed by the player
        p.openMenu(new SimpleMenuProvider((id, inventory, who) -> {
            Menu menu = new Menu(type, id, inventory, buttons, player, title);
            menus.put(player, menu);
            return menu;
        }, component(title)));
    }

    private void fill(SimpleContainer buttons, List<MenuItem> slots) {
        for (int i = 0; i < slots.size(); i++) {
            buttons.setItem(i, slots.get(i) == null ? ItemStack.EMPTY : button(slots.get(i)));
        }
    }

    private ItemStack button(MenuItem b) {
        ItemStack item;
        try {
            item = items(b.item()).get(0);
        } catch (Problem | IndexOutOfBoundsException ex) {
            item = new ItemStack(Items.BARRIER); // an item of another version must not break the whole menu
        }
        if (!b.name().isEmpty()) {
            item.set(DataComponents.CUSTOM_NAME, Component.empty().withStyle(Style.EMPTY.withItalic(false)).append(component(b.name())));
        }
        if (!b.lore().isEmpty()) {
            List<Component> lines = new ArrayList<>();
            for (String line : b.lore().split("\n", -1)) {
                lines.add(Component.empty().withStyle(Style.EMPTY.withItalic(false)).append(component("§7" + line)));
            }
            item.set(DataComponents.LORE, new ItemLore(lines));
        }
        return item;
    }

    @Override
    public boolean take(UUID player, List<Object> wanted) {
        ServerPlayer p = player(player);
        List<ItemStack> items = items(wanted);
        if (p == null || items.isEmpty()) {
            return false;
        }
        int size = Math.min(36, p.getInventory().getContainerSize());
        int[] used = new int[size];
        for (ItemStack item : items) {
            int left = item.getCount();
            for (int i = 0; i < size && left > 0; i++) {
                ItemStack has = p.getInventory().getItem(i);
                if (!has.isEmpty() && ItemStack.isSameItemSameComponents(has, item)) {
                    int now = Math.min(left, has.getCount() - used[i]);
                    left -= now;
                    used[i] += now;
                }
            }
            if (left > 0) {
                return false; // nothing was changed yet
            }
        }
        for (int i = 0; i < size; i++) {
            if (used[i] > 0) {
                p.getInventory().removeItem(i, used[i]);
            }
        }
        return true;
    }

    @Override
    public boolean known(String command) {
        return ModCommandTree.known(server, command);
    }

    @Override
    public void perform(UUID player, String command) {
        ServerPlayer p = player(player);
        if (p != null) {
            server.getCommands().performPrefixedCommand(p.createCommandSourceStack(), command);
        }
    }

    private void sidebar(ServerPlayer p, Map<String, Object> v) {
        UUID id = p.getUUID();
        Board board = boards.get(id);
        if (v.containsKey("reset") || !v.containsKey("title")) {
            if (board != null) {
                boards.remove(id);
                p.connection.send(new ClientboundSetObjectivePacket(board.objective(), ClientboundSetObjectivePacket.METHOD_REMOVE));
            }
            return;
        }
        if (board == null) {
            if (server.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR) != null) {
                throw new Problem("the server already shows a scoreboard");
            }
            Objective objective = new Objective(new Scoreboard(), "dash_sidebar", ObjectiveCriteria.DUMMY, Component.empty(), ObjectiveCriteria.RenderType.INTEGER, false, BlankFormat.INSTANCE);
            board = new Board(objective, new ArrayList<>(), new String[]{""});
            boards.put(id, board);
            p.connection.send(new ClientboundSetObjectivePacket(objective, ClientboundSetObjectivePacket.METHOD_ADD));
            p.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, objective));
        }
        String title = String.valueOf(v.get("title"));
        if (!title.equals(board.title()[0])) {
            board.title()[0] = title;
            board.objective().setDisplayName(component(title));
            p.connection.send(new ClientboundSetObjectivePacket(board.objective(), ClientboundSetObjectivePacket.METHOD_CHANGE));
        }
        List<String> lines = new ArrayList<>();
        if (v.get("lines") instanceof Collection<?> c) {
            c.stream().limit(15).forEach(l -> lines.add(ModuleExpr.text(l)));
        }
        if (lines.size() != board.lines().size()) {
            for (int i = 0; i < board.lines().size(); i++) {
                p.connection.send(new ClientboundResetScorePacket("dash_line_" + i, "dash_sidebar"));
            }
            board.lines().clear();
        }
        for (int i = 0; i < lines.size(); i++) {
            if (i < board.lines().size() && board.lines().get(i).equals(lines.get(i))) {
                continue; // only changes are sent
            }
            p.connection.send(new ClientboundSetScorePacket("dash_line_" + i, "dash_sidebar", lines.size() - i, Optional.of(component(lines.get(i))), Optional.empty()));
            if (i < board.lines().size()) {
                board.lines().set(i, lines.get(i));
            } else {
                board.lines().add(lines.get(i));
            }
        }
    }

    // ------------------------------------------------------------------ vanish

    private void vanish(UUID id, String module) {
        ServerPlayer p = player(id);
        if (module != null) {
            vanished.put(id, module);
            applyVanish(id, module);
        } else if (vanished.remove(id) != null) {
            Set<UUID> before = hiddenFrom.remove(id);
            if (p != null && before != null) {
                before.forEach(other -> show(p, player(other)));
                ((ServerLevel) p.level()).getChunkSource().move(p);
            }
        }
    }

    private static void show(ServerPlayer p, ServerPlayer to) {
        if (to != null) {
            to.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(p)));
        }
    }

    /** Takes a player away from another one and shows them again, so the other game reads the name and the skin anew. */
    private void anew(ServerPlayer p, ServerPlayer viewer) {
        if (hidden(p.getUUID(), viewer.getUUID())) {
            return;
        }
        var chunks = ((ServerLevel) p.level()).getChunkSource();
        blinks = p.getUUID();
        blinksFor = viewer.getUUID();
        try {
            viewer.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(p.getUUID())));
            chunks.move(p);
        } finally {
            blinks = null;
            blinksFor = null;
        }
        viewer.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(p)));
        chunks.move(p);
    }

    private void applyVanish(UUID id, String module) {
        ServerPlayer p = player(id);
        if (p == null) {
            return;
        }
        Set<UUID> hidden = hiddenFrom.computeIfAbsent(id, k -> ConcurrentHashMap.newKeySet());
        boolean change = false;
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (other == p) {
                continue;
            }
            if (engine.can(module, other.getUUID(), "see")) {
                if (hidden.remove(other.getUUID())) {
                    show(p, other);
                    change = true;
                }
            } else if (hidden.add(other.getUUID())) {
                other.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(id)));
                change = true;
            }
        }
        if (change) {
            ((ServerLevel) p.level()).getChunkSource().move(p); // the game decides again who sees whom
        }
    }

    // ------------------------------------------------------------------ events

    private static Map<String, Object> values(Object... pairs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            out.put((String) pairs[i], pairs[i + 1]);
        }
        return out;
    }

    private void broadcast(Component message) {
        pass = true;
        try {
            server.getPlayerList().broadcastSystemMessage(message, false);
        } finally {
            pass = false;
        }
    }

    private boolean onMessage(Component message) {
        if (pass || !(message.getContents() instanceof TranslatableContents words)) {
            return false;
        }
        String key = words.getKey();
        if (key.startsWith("multiplayer.player.joined")) {
            joinMessage = message; // sent (or not) as soon as the player is there
            return true;
        }
        if (key.equals("multiplayer.player.left") && words.getArgs().length > 0) {
            String name = words.getArgs()[0] instanceof Component c ? c.getString() : String.valueOf(words.getArgs()[0]);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.getDisplayName().getString().equals(name) && left.add(p.getUUID())) {
                    Map<String, Object> v = values();
                    engine.event("quit", p.getUUID(), v);
                    return instead(v.get("message"));
                }
            }
        }
        if (key.startsWith("death.") && deathMessage != null) {
            String text = deathMessage;
            deathMessage = null;
            return instead(text);
        }
        return false;
    }

    private boolean instead(Object message) {
        if (!(message instanceof String text)) {
            return false;
        }
        if (!text.isEmpty()) {
            broadcast(component(text));
        }
        return true;
    }

    private void onJoin(ServerPlayer p) {
        Component original = joinMessage;
        joinMessage = null;
        UUID id = p.getUUID();
        left.remove(id);
        // the speed of a module would stay with the player after a crash
        AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && !has("speed", id) && p.getAbilities().getWalkingSpeed() == 0.1F && speed.getBaseValue() > 0.1001) {
            speed.setBaseValue(0.1);
        }
        vanished.forEach(this::applyVanish);
        faces.joined(p);
        Map<String, Object> v = values("first", p.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) == 0);
        try {
            engine.event("join", id, v);
        } finally {
            if (!instead(v.get("message")) && original != null) {
                broadcast(original);
            }
        }
    }

    private void onLeft(ServerPlayer p) {
        UUID id = p.getUUID();
        if (left.add(id)) {
            engine.event("quit", id, values());
        }
        left.remove(id);
        faces.left(p);
        ranks.left(p);
        for (String effect : List.of("speed", "god")) {
            effect(id, effect, Map.of("reset", ""));
        }
        given.values().forEach(s -> s.remove(id));
        vanished.remove(id);
        hiddenFrom.remove(id);
        hiddenFrom.values().forEach(s -> s.remove(id));
        tabNames.remove(id);
        boards.remove(id);
        menus.remove(id);
        seen.remove(id);
        teleports.remove(id);
        hits.remove(id);
        clicked.remove(id);
        bars.entrySet().removeIf(e -> {
            if (e.getKey().endsWith("/" + id)) {
                e.getValue().removeAllPlayers();
                return true;
            }
            return false;
        });
    }

    private boolean said(ServerPlayer p, String text) {
        UUID id = p.getUUID();
        Seen s = seen.get(id);
        if (s != null) {
            s.since = System.currentTimeMillis();
        }
        Map<String, Object> v = values("message", ModuleText.plain(text));
        try {
            engine.event("chat", id, v);
        } catch (RuntimeException ex) {
            FabricDash.LOGGER.warn("[Modules] A chat message was not passed to the modules: {}", ex.toString());
            return false;
        }
        if (Boolean.TRUE.equals(v.get("cancelled"))) {
            return true;
        }
        if (!(v.get("format") instanceof String format)) {
            return false;
        }
        Component line = component(format);
        if (v.get("audience") instanceof Collection<?> only) {
            // test mode: the testers see the new look, everybody else the usual one
            for (ServerPlayer other : server.getPlayerList().getPlayers()) {
                other.sendSystemMessage(only.contains(other.getUUID()) ? line : Component.literal("<" + p.getScoreboardName() + "> " + ModOperations.clean(text, 256)));
            }
            server.sendSystemMessage(Component.literal("<" + p.getScoreboardName() + "> " + ModOperations.clean(text, 256)));
        } else {
            broadcast(line);
        }
        return true;
    }
}

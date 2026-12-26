package dash;

import dash.playeredit.EntityMapTiles;
import dash.playeredit.PlayerEditPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Walks the entities and reads the ground of the loaded chunks with the game's own classes; the same file serves NeoForge and
 * Fabric. The web thread asks for one slice after the other and every slice stops when its time is used up, so the server
 * thread is never held for a whole world. A chunk that is not loaded is never loaded or generated.
 */
final class ModEntityWorld {
    /** Time one slice may take on the server thread. */
    static final long SCAN_NANOS = 4_000_000L;
    static final long GROUND_NANOS = 2_000_000L;
    /** Chunks the search for loaded chunks looks at in one slice before it checks the clock. */
    private static final int CLOCK = 64;
    private static final int MAX_CHUNKS = 60_000;
    private static final int NOTHING = -1;

    private final MinecraftServer server;
    private final Function<ServerLevel, String> names;

    ModEntityWorld(MinecraftServer server, Function<ServerLevel, String> names) {
        this.server = server;
        this.names = names;
    }

    // ------------------------------------------------------------------ entities

    /**
     * Hands every loaded entity of {@code world} (empty = all) with the name of its world to {@code visitor}, on the server
     * thread; the walk ends early when it answers false. {@code worlds} collects the names of all worlds. False when the server
     * did not answer.
     */
    boolean walk(String world, Collection<String> worlds, BiPredicate<Entity, String> visitor) {
        record Part(String name, List<Entity> entities) {
        }
        List<Part> parts = ModOperations.onServer(server, () -> {
            List<Part> out = new ArrayList<>();
            for (ServerLevel level : server.getAllLevels()) {
                String name = names.apply(level);
                worlds.add(name);
                if (world != null && !world.isEmpty() && !world.equals(name)) {
                    continue;
                }
                List<Entity> all = new ArrayList<>();
                for (Entity e : level.getAllEntities()) {
                    all.add(e);
                }
                out.add(new Part(name, all));
            }
            return out;
        }, null);
        if (parts == null) {
            return false;
        }
        for (Part p : parts) {
            int pos = 0;
            while (pos < p.entities.size()) {
                int from = pos;
                Integer next = ModOperations.onServer(server, () -> {
                    long end = System.nanoTime() + SCAN_NANOS;
                    int i = from;
                    while (i < p.entities.size()) {
                        Entity e = p.entities.get(i++);
                        if (e.isAlive() && !visitor.test(e, p.name)) {
                            return -1;
                        }
                        if ((i & 15) == 0 && System.nanoTime() >= end) {
                            break;
                        }
                    }
                    return i;
                }, null);
                if (next == null) {
                    return false;
                }
                if (next < 0) {
                    return true;
                }
                pos = next;
            }
        }
        return true;
    }

    Entity find(String id) {
        UUID uuid = UUID.fromString(id);
        for (ServerLevel level : server.getAllLevels()) {
            Entity e = level.getEntity(uuid);
            if (e != null) {
                return e;
            }
        }
        return null;
    }

    PlayerEditPlatform.Batch removeBatch(List<String> ids, Predicate<PlayerEditPlatform.EntityView> allowed, long budgetNanos, Function<Entity, PlayerEditPlatform.EntityView> view) {
        return ModOperations.onServer(server, () -> {
            long end = System.nanoTime() + budgetNanos;
            int handled = 0;
            int removed = 0;
            int missing = 0;
            int skipped = 0;
            java.util.Map<String, Integer> types = new java.util.LinkedHashMap<>();
            for (String id : ids) {
                if (handled > 0 && System.nanoTime() >= end) {
                    break;
                }
                handled++;
                Entity e = find(id);
                if (e == null || !e.isAlive()) {
                    missing++;
                    continue;
                }
                if (e instanceof ServerPlayer) {
                    skipped++;
                    continue;
                }
                PlayerEditPlatform.EntityView v = view.apply(e);
                if (!allowed.test(v)) {
                    skipped++;
                    continue;
                }
                e.discard();
                removed++;
                types.merge(v.type(), 1, Integer::sum);
            }
            return new PlayerEditPlatform.Batch(handled, removed, missing, skipped, types);
        }, null);
    }

    List<PlayerEditPlatform.DeathSpot> deathSpots() {
        return ModOperations.onServer(server, () -> {
            List<PlayerEditPlatform.DeathSpot> out = new ArrayList<>();
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                GlobalPos at = p.getLastDeathLocation().orElse(null);
                ServerLevel level = at == null ? null : server.getLevel(at.dimension());
                if (level != null) {
                    out.add(new PlayerEditPlatform.DeathSpot(p.getName().getString(), names.apply(level), at.pos().getX(), at.pos().getY(), at.pos().getZ()));
                }
            }
            return out;
        }, List.of());
    }

    // ------------------------------------------------------------------ ground

    private ServerLevel level(String world) {
        for (ServerLevel level : server.getAllLevels()) {
            if (names.apply(level).equals(world)) {
                return level;
            }
        }
        return null;
    }

    /**
     * The loaded chunks. The game has no public list of them, but chunks are loaded in connected areas around players, forced
     * chunks and everything else that keeps an area alive: starting there and at every chunk with an entity, the search follows
     * the loaded neighbours. An area without any player, entity or forced chunk stays unknown.
     * Null when the server did not answer.
     */
    long[] loaded(String world) {
        ArrayDeque<long[]> open = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        List<Long> found = new ArrayList<>();
        Boolean started = ModOperations.onServer(server, () -> {
            ServerLevel level = level(world);
            if (level == null) {
                return false;
            }
            for (ServerPlayer p : level.players()) {
                seed(open, seen, p.getBlockX() >> 4, p.getBlockZ() >> 4);
            }
            for (long c : level.getForceLoadedChunks().toLongArray()) {
                seed(open, seen, (int) c, (int) (c >>> 32));
            }
            for (Entity e : level.getAllEntities()) {
                seed(open, seen, e.getBlockX() >> 4, e.getBlockZ() >> 4);
            }
            return true;
        }, null);
        if (started == null) {
            return null;
        }
        while (started && !open.isEmpty() && found.size() < MAX_CHUNKS) {
            Boolean ok = ModOperations.onServer(server, () -> {
                ServerLevel level = level(world);
                if (level == null) {
                    return false;
                }
                long end = System.nanoTime() + GROUND_NANOS;
                for (int n = 1; !open.isEmpty() && found.size() < MAX_CHUNKS; n++) {
                    long[] c = open.poll();
                    int x = (int) c[0];
                    int z = (int) c[1];
                    if (level.getChunkSource().getChunkNow(x, z) != null) {
                        found.add(EntityMapTiles.pack(x, z));
                        seed(open, seen, x + 1, z);
                        seed(open, seen, x - 1, z);
                        seed(open, seen, x, z + 1);
                        seed(open, seen, x, z - 1);
                    }
                    if (n % CLOCK == 0 && System.nanoTime() >= end) {
                        break;
                    }
                }
                return true;
            }, null);
            if (ok == null) {
                return null;
            }
            if (!ok) {
                break;
            }
        }
        return found.stream().mapToLong(Long::longValue).toArray();
    }

    private static void seed(ArrayDeque<long[]> open, Set<Long> seen, int x, int z) {
        if (seen.add(EntityMapTiles.pack(x, z))) {
            open.add(new long[]{x, z});
        }
    }

    /** Null when the server did not answer. */
    List<EntityMapTiles.Ground> read(String world, int x0, int z0, int size) {
        List<EntityMapTiles.Ground> out = new ArrayList<>();
        int pos = 0;
        while (pos < size * size) {
            int from = pos;
            Integer next = ModOperations.onServer(server, () -> {
                ServerLevel level = level(world);
                if (level == null) {
                    return size * size;
                }
                long end = System.nanoTime() + GROUND_NANOS;
                int i = from;
                while (i < size * size) {
                    int cx = x0 + i % size;
                    int cz = z0 + i / size;
                    i++;
                    LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk != null) {
                        out.add(top(level, chunk, cx, cz));
                    }
                    if (System.nanoTime() >= end) {
                        break;
                    }
                }
                return i;
            }, null);
            if (next == null) {
                return null;
            }
            pos = next;
        }
        return out;
    }

    /** Where somebody can stand in this column; null when its chunk is not loaded or the server did not answer. */
    Integer standing(String world, int x, int z) {
        return ModOperations.onServer(server, () -> {
            ServerLevel level = level(world);
            LevelChunk chunk = level == null ? null : level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null) {
                return null;
            }
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            return EntityMapTiles.standing(level.dimensionType().minY(), chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15),
                    level.dimensionType().hasCeiling(), y -> footing(level, chunk.getBlockState(at.set(x, y, z)), at));
        }, null);
    }

    private static EntityMapTiles.Footing footing(ServerLevel level, BlockState b, BlockPos at) {
        if (EntityMapTiles.hurts(BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath())) {
            return EntityMapTiles.Footing.BAD;
        }
        if (!b.getCollisionShape(level, at).isEmpty()) {
            return EntityMapTiles.Footing.GROUND;
        }
        return b.getFluidState().is(FluidTags.WATER) ? EntityMapTiles.Footing.WATER : EntityMapTiles.Footing.OPEN;
    }

    private static EntityMapTiles.Ground top(ServerLevel level, LevelChunk chunk, int cx, int cz) {
        int minY = level.dimensionType().minY();
        int maxY = minY + level.dimensionType().height();
        boolean roof = level.dimensionType().hasCeiling();
        int[] colour = new int[256];
        int[] height = new int[256];
        int[] water = new int[256];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 256; i++) {
            int x = (cx << 4) + (i & 15);
            int z = (cz << 4) + (i >> 4);
            int y = Math.min(maxY - 1, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15));
            if (roof) {
                // under the bedrock ceiling: go down to the first open space, then on to the ground below it
                y = Math.min(y, 122);
                while (y > minY && !chunk.getBlockState(at.set(x, y, z)).isAir()) {
                    y--;
                }
            }
            colour[i] = NOTHING;
            for (; y >= minY; y--) {
                BlockState b = chunk.getBlockState(at.set(x, y, z));
                if (b.isAir()) {
                    continue;
                }
                MapColor c = b.getMapColor(level, at);
                if (c == MapColor.NONE) {
                    continue; // glass and the like: look through
                }
                colour[i] = c.col;
                height[i] = y;
                if (b.getFluidState().is(FluidTags.WATER) && c == MapColor.WATER) {
                    int depth = 1;
                    while (depth < 20 && y - depth >= minY && chunk.getBlockState(at.set(x, y - depth, z)).getFluidState().is(FluidTags.WATER)) {
                        depth++;
                    }
                    water[i] = depth;
                }
                break;
            }
        }
        return new EntityMapTiles.Ground(cx, cz, colour, height, water);
    }
}

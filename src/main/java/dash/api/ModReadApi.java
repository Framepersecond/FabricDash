package dash.api;

import dash.FabricDash;
import dash.StatsCollector;
import dash.data.PlayerDataManager;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerChunkCache;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.Person;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Fabric implementation of {@link DashReadApi}.
 *
 * <p>This class is compiled against 13 different Minecraft versions. It uses
 * only call shapes already proven across that range by the rest of the
 * codebase, and the build's source-rewriting compatibility layer
 * (see {@code build.gradle}) translates the few that differ on older targets.
 * Reflection is deliberately avoided: Fabric remaps Minecraft names at runtime,
 * so a reflective lookup by field or method name would silently return nothing
 * in production.
 *
 * <p>Read-only throughout: nothing here mutates the server, and no secret,
 * seed or player address is ever read.
 */
public final class ModReadApi implements DashReadApi {

    private final long startedAtEpochMillis = System.currentTimeMillis();

    @Override
    public String apiVersion() {
        return API_VERSION;
    }

    @Override
    public ServerSnapshot server() {
        MinecraftServer server = FabricDash.getServer();
        if (server == null) {
            return new ServerSnapshot("fabric", "Fabric", "unknown", "unknown",
                    dashVersion(), 0, 0, 0L, false);
        }
        String version = safe(server.getServerVersion(), "unknown");
        boolean whitelist = false;
        try {
            whitelist = server.getPlayerList().isUsingWhitelist();
        } catch (Throwable ignored) {
            // Treated as "not enforced" when unavailable.
        }
        return new ServerSnapshot(
                "fabric",
                "Fabric",
                version,
                version,
                dashVersion(),
                server.getPlayerList().getPlayers().size(),
                server.getMaxPlayers(),
                System.currentTimeMillis() - startedAtEpochMillis,
                whitelist);
    }

    @Override
    public PerformanceSnapshot performance() {
        MinecraftServer server = FabricDash.getServer();
        Runtime runtime = Runtime.getRuntime();
        long heapUsed = runtime.totalMemory() - runtime.freeMemory();

        double mspt = 0.0;
        double tps = 20.0;
        int chunks = 0;
        int entities = 0;

        if (server != null) {
            try {
                mspt = server.getAverageTickTimeNanos() / 1_000_000.0;
                tps = mspt > 0 ? Math.min(20.0, 1000.0 / mspt) : 20.0;
            } catch (Throwable ignored) {
                // Keep the neutral defaults.
            }
            refreshCounts(server);
            chunks = cachedChunks;
            entities = cachedEntities;
        }

        return new PerformanceSnapshot(
                System.currentTimeMillis(), tps, mspt,
                heapUsed, runtime.maxMemory(), cpuLoad(), chunks, entities);
    }

    @Override
    public List<PerformanceSnapshot> performanceHistory(int maxPoints) {
        if (maxPoints < 1) {
            return List.of();
        }
        StatsCollector collector = FabricDash.getStatsCollector();
        if (collector == null) {
            return List.of();
        }
        List<StatsCollector.StatsSample> history;
        try {
            history = collector.getHistory();
        } catch (Throwable ignored) {
            return List.of();
        }
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        int from = Math.max(0, history.size() - maxPoints);
        List<PerformanceSnapshot> out = new ArrayList<>(history.size() - from);
        for (int i = from; i < history.size(); i++) {
            StatsCollector.StatsSample sample = history.get(i);
            out.add(new PerformanceSnapshot(
                    sample.timestamp,
                    Math.min(20.0, sample.tps),
                    sample.mspt,
                    sample.ramUsed * 1024L * 1024L,
                    sample.ramMax * 1024L * 1024L,
                    sample.cpuUsage / 100.0,
                    sample.overworldChunks + sample.netherChunks + sample.endChunks,
                    0));
        }
        return List.copyOf(out);
    }

    @Override
    public List<PlayerSnapshot> players() {
        MinecraftServer server = FabricDash.getServer();
        if (server == null) {
            return List.of();
        }
        List<PlayerSnapshot> out = new ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            out.add(snapshot(server, player));
        }
        return List.copyOf(out);
    }

    @Override
    public Optional<PlayerSnapshot> player(UUID uuid) {
        if (uuid == null) {
            return Optional.empty();
        }
        MinecraftServer server = FabricDash.getServer();
        if (server != null) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (uuid.equals(player.getUUID())) {
                    return Optional.of(snapshot(server, player));
                }
            }
        }
        return offlineSnapshot(uuid.toString());
    }

    @Override
    public Optional<PlayerSnapshot> playerByName(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        MinecraftServer server = FabricDash.getServer();
        if (server != null) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (name.equalsIgnoreCase(player.getName().getString())) {
                    return Optional.of(snapshot(server, player));
                }
            }
        }
        return offlineSnapshot(name);
    }

    @Override
    public List<WorldSnapshot> worlds() {
        MinecraftServer server = FabricDash.getServer();
        if (server == null) {
            return List.of();
        }
        List<WorldSnapshot> out = new ArrayList<>();
        try {
            for (ServerLevel level : server.getAllLevels()) {
                String id = "unknown";
                try {
                    id = level.dimension().identifier().toString();
                } catch (Throwable ignored) {
                    // Dimension naming moved between versions.
                }
                out.add(new WorldSnapshot(
                        id,
                        environmentOf(id),
                        ((ServerChunkCache) level.getChunkSource()).getLoadedChunksCount(),
                        entityCount(level),
                        level.players().size(),
                        level.getDifficulty().name()));
            }
        } catch (Throwable ignored) {
            // Return what was gathered.
        }
        return List.copyOf(out);
    }

    @Override
    public List<ExtensionSnapshot> extensions() {
        List<ExtensionSnapshot> out = new ArrayList<>();
        try {
            for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
                List<String> authors = new ArrayList<>();
                for (Person person : mod.getMetadata().getAuthors()) {
                    authors.add(person.getName());
                }
                out.add(new ExtensionSnapshot(
                        mod.getMetadata().getId(),
                        safe(mod.getMetadata().getName(), mod.getMetadata().getId()),
                        safe(mod.getMetadata().getVersion().getFriendlyString(), "unknown"),
                        true,
                        authors));
            }
        } catch (Throwable ignored) {
            // A loader that will not enumerate is reported as no extensions.
        }
        return List.copyOf(out);
    }

    // ------------------------------------------------------------------

    private PlayerSnapshot snapshot(MinecraftServer server, ServerPlayer player) {
        PlayerDataManager.PlayerInfo stored = lookup(player.getUUID().toString());

        String world = null;
        try {
            world = player.level().dimension().identifier().toString();
        } catch (Throwable ignored) {
            // Leave null rather than guessing.
        }

        boolean operator = false;
        try {
            operator = server.getPlayerList().isOp(player.nameAndId());
        } catch (Throwable ignored) {
            // Not fatal for a read API.
        }

        double maxHealth = 20.0;
        try {
            maxHealth = player.getMaxHealth();
        } catch (Throwable ignored) {
            // Attribute lookup differs across versions; 20 is the vanilla default.
        }

        return new PlayerSnapshot(
                player.getUUID(),
                player.getName().getString(),
                true,
                world,
                gameModeOf(player),
                player.experienceLevel,
                player.getHealth(),
                maxHealth,
                operator,
                stored == null ? 0L : stored.firstJoin(),
                stored == null ? 0L : stored.lastJoin(),
                stored == null ? 0L : stored.totalPlaytime());
    }

    private Optional<PlayerSnapshot> offlineSnapshot(String uuidOrName) {
        PlayerDataManager.PlayerInfo stored = lookup(uuidOrName);
        if (stored == null) {
            return Optional.empty();
        }
        UUID uuid;
        try {
            uuid = UUID.fromString(stored.uuid());
        } catch (IllegalArgumentException malformed) {
            return Optional.empty();
        }
        return Optional.of(new PlayerSnapshot(
                uuid, stored.name(), false, null, null, 0, 0.0, 0.0, false,
                stored.firstJoin(), stored.lastJoin(), stored.totalPlaytime()));
    }

    private static PlayerDataManager.PlayerInfo lookup(String uuidOrName) {
        PlayerDataManager manager = FabricDash.getPlayerDataManager();
        if (manager == null) {
            return null;
        }
        try {
            return manager.getPlayerInfo(uuidOrName);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String gameModeOf(ServerPlayer player) {
        try {
            return player.gameMode.getGameModeForPlayer().getName().toUpperCase(Locale.ROOT);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Entity and chunk totals, refreshed at most once every few seconds.
     *
     * <p>Enumerating entities is O(n) and touches structures the server mutates
     * on its own thread. Caching keeps a polled API from turning into a source
     * of load -- or of ConcurrentModificationException -- no matter how often
     * it is called.
     */
    private static final long COUNT_CACHE_MILLIS = 5_000L;
    private volatile long countsRefreshedAt;
    private volatile int cachedChunks;
    private volatile int cachedEntities;

    private void refreshCounts(MinecraftServer server) {
        long now = System.currentTimeMillis();
        if (now - countsRefreshedAt < COUNT_CACHE_MILLIS) {
            return;
        }
        int chunks = 0;
        int entities = 0;
        try {
            for (ServerLevel level : server.getAllLevels()) {
                chunks += ((ServerChunkCache) level.getChunkSource()).getLoadedChunksCount();
                entities += entityCount(level);
            }
        } catch (Throwable ignored) {
            // Keep whatever the previous refresh produced.
            return;
        }
        cachedChunks = chunks;
        cachedEntities = entities;
        countsRefreshedAt = now;
    }

    /** Counts entities in a level. */
    private static int entityCount(ServerLevel level) {
        int count = 0;
        try {
            for (Object ignored : level.getAllEntities()) {
                count++;
            }
        } catch (Throwable ignored) {
            return 0;
        }
        return count;
    }

    private static String environmentOf(String dimensionId) {
        String id = dimensionId == null ? "" : dimensionId.toLowerCase(Locale.ROOT);
        if (id.endsWith("the_nether")) {
            return "NETHER";
        }
        if (id.endsWith("the_end")) {
            return "THE_END";
        }
        if (id.endsWith("overworld")) {
            return "NORMAL";
        }
        return "CUSTOM";
    }

    private static String dashVersion() {
        try {
            return safe(FabricDash.getModVersion(), "unknown");
        } catch (Throwable ignored) {
            return "unknown";
        }
    }

    private static double cpuLoad() {
        try {
            java.lang.management.OperatingSystemMXBean bean =
                    java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            if (bean instanceof com.sun.management.OperatingSystemMXBean sunBean) {
                double load = sunBean.getCpuLoad();
                return load < 0.0 ? -1.0 : load;
            }
        } catch (Throwable ignored) {
            // Not available on every JVM.
        }
        return -1.0;
    }

    private static String safe(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}

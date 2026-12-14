package dash;

import dash.lag.LagCollector;
import dash.lag.LagEvidence;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Mod adapter of the lag detective: reads the levels, loaded chunks and entities on the server thread (one short pass,
 * entity scan capped) and, when the spark mod is installed, runs its profiler through the console command and reads the saved
 * {@code .sparkprofile}. Nothing here changes the server; the spark command only profiles.
 *
 * Honest limits compared with Paper: a mod server has no per-plugin scheduler and no event listener lists, so the "tasks" and
 * "listeners" hints are empty; without spark the diagnosis is based on entity and chunk counts and the TPS and heap history
 * only. The spark path (a separate mod) was not exercised against a real spark install on the test servers.
 */
final class ModLagCollector implements LagCollector {
    private static final int ENTITY_SCAN_CAP = 60_000;
    private static final int HISTORY_POINTS = 30;
    private static final long MAX_PROFILE_BYTES = 64L * 1024 * 1024;

    private final MinecraftServer server;

    ModLagCollector(MinecraftServer server) {
        this.server = server;
    }

    // ------------------------------------------------------------------ facts

    @Override
    public LagEvidence collect(String trigger) {
        Facts facts = ModOperations.onServer(server, this::serverFacts, null);
        if (facts == null) {
            facts = new Facts(List.of(), List.of(), List.of(), 0);
        }
        String version;
        try {
            version = ModOperations.loaderName() + " " + server.getServerVersion();
        } catch (RuntimeException | LinkageError ex) {
            version = ModOperations.loaderName();
        }
        return new LagEvidence(System.currentTimeMillis(), trigger, version, facts.players, history(), facts.worlds, facts.chunks, facts.types,
                List.of(), List.of(), LagEvidence.SparkStatus.absent());
    }

    private record Facts(List<LagEvidence.WorldStat> worlds, List<LagEvidence.ChunkStat> chunks, List<LagEvidence.TypeCount> types, int players) {
    }

    private List<LagEvidence.TpsPoint> history() {
        List<LagEvidence.TpsPoint> out = new ArrayList<>();
        StatsCollector stats = FabricDash.getStatsCollector();
        if (stats == null) {
            return out;
        }
        List<StatsCollector.StatsSample> samples = stats.getHistory();
        for (int i = Math.max(0, samples.size() - HISTORY_POINTS); i < samples.size(); i++) {
            StatsCollector.StatsSample s = samples.get(i);
            out.add(new LagEvidence.TpsPoint(s.timestamp, s.tps, s.mspt, s.ramMax > 0 ? s.ramUsed * 100.0 / s.ramMax : 0));
        }
        return out;
    }

    /** Runs on the server thread. */
    private Facts serverFacts() {
        List<LagEvidence.WorldStat> worlds = new ArrayList<>();
        Map<String, Integer> chunkCounts = new HashMap<>();
        Map<String, Map<String, Integer>> chunkTypes = new HashMap<>();
        Map<String, Integer> types = new HashMap<>();
        int scanned = 0;
        int players = 0;
        for (ServerLevel level : server.getAllLevels()) {
            String name = levelName(level);
            int total = 0;
            int living = 0;
            for (Entity entity : level.getAllEntities()) {
                total++;
                if (entity instanceof LivingEntity) {
                    living++;
                }
                if (scanned++ >= ENTITY_SCAN_CAP) {
                    continue;
                }
                String type = typeName(entity);
                types.merge(type, 1, Integer::sum);
                int cx = entity.blockPosition().getX() >> 4;
                int cz = entity.blockPosition().getZ() >> 4;
                String key = name + "|" + cx + "|" + cz;
                chunkCounts.merge(key, 1, Integer::sum);
                chunkTypes.computeIfAbsent(key, k -> new HashMap<>()).merge(type, 1, Integer::sum);
            }
            int inLevel = level.players().size();
            players += inLevel;
            worlds.add(new LagEvidence.WorldStat(name, ((ServerChunkCache) level.getChunkSource()).getLoadedChunksCount(), total, living, inLevel));
        }
        List<LagEvidence.ChunkStat> chunks = new ArrayList<>();
        chunkCounts.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(5).forEach(e -> {
            String[] parts = e.getKey().split("\\|");
            List<LagEvidence.TypeCount> top = new ArrayList<>();
            chunkTypes.get(e.getKey()).entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(3)
                    .forEach(t -> top.add(new LagEvidence.TypeCount(t.getKey(), t.getValue())));
            chunks.add(new LagEvidence.ChunkStat(parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), e.getValue(), top));
        });
        List<LagEvidence.TypeCount> typeList = new ArrayList<>();
        types.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(8)
                .forEach(t -> typeList.add(new LagEvidence.TypeCount(t.getKey(), t.getValue())));
        return new Facts(worlds, chunks, typeList, players);
    }

    private static String levelName(ServerLevel level) {
        try {
            return level.dimension().identifier().toString();
        } catch (Throwable ex) {
            return "world";
        }
    }

    /** "entity.minecraft.zombie" gives ZOMBIE (the translation key exists in every version, unlike the registry helpers). */
    private static String typeName(Entity entity) {
        try {
            String key = entity.getType().getDescriptionId();
            int dot = key.lastIndexOf('.');
            return (dot >= 0 ? key.substring(dot + 1) : key).toUpperCase(Locale.ROOT);
        } catch (RuntimeException ex) {
            return "UNKNOWN";
        }
    }

    @Override
    public Optional<LagEvidence.TpsPoint> current() {
        try {
            double mspt = server.getAverageTickTimeNanos() / 1_000_000.0;
            double tps = mspt <= 0 ? 20.0 : Math.min(20.0, 1000.0 / mspt);
            double heap = 0;
            Runtime rt = Runtime.getRuntime();
            if (rt.maxMemory() > 0) {
                heap = (rt.totalMemory() - rt.freeMemory()) * 100.0 / rt.maxMemory();
            }
            return Optional.of(new LagEvidence.TpsPoint(System.currentTimeMillis(), tps, mspt, heap));
        } catch (RuntimeException | LinkageError ex) {
            return Optional.empty();
        }
    }

    // ------------------------------------------------------------------ spark

    @Override
    public boolean sparkInstalled() {
        Boolean found = ModOperations.onServer(server, () -> server.getCommands().getDispatcher().getRoot().getChild("spark") != null, Boolean.FALSE);
        return found != null && found;
    }

    @Override
    public SparkRun profile(int seconds) {
        List<Path> dirs = sparkDirs();
        long started = System.currentTimeMillis();
        Map<Path, Long> before = new HashMap<>();
        for (Path dir : dirs) {
            before.putAll(profiles(dir));
        }
        String command = "spark profiler start --timeout " + seconds + " --save-to-file";
        Boolean sent = ModOperations.onServer(server, () -> {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
            return Boolean.TRUE;
        }, Boolean.FALSE);
        if (sent == null || !sent) {
            return SparkRun.failed("spark could not be started: the server did not run the command.");
        }
        long deadline = started + (seconds + 45L) * 1000L;
        while (System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(500);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return SparkRun.failed("The diagnosis was interrupted.");
            }
            if (System.currentTimeMillis() < started + seconds * 1000L) {
                continue;
            }
            Path found = null;
            for (Path dir : dirs) {
                Path candidate = newest(dir, before, started - 2_000L);
                if (candidate != null) {
                    found = candidate;
                    break;
                }
            }
            if (found != null) {
                try {
                    long size = Files.size(found);
                    Thread.sleep(800);
                    if (Files.size(found) != size) {
                        continue;
                    }
                    if (size > MAX_PROFILE_BYTES) {
                        return SparkRun.failed("The profile file is too large to read.");
                    }
                    return new SparkRun(true, "", Files.readAllBytes(found));
                } catch (IOException ex) {
                    return SparkRun.failed("The profile file could not be read: " + ex.getMessage());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    return SparkRun.failed("The diagnosis was interrupted.");
                }
            }
        }
        return SparkRun.failed("spark did not save a profile in time. Another profile may be running (stop it with /spark profiler stop), or spark cannot write to its folder.");
    }

    /** The spark mod keeps its files in config/spark on Fabric and NeoForge; the server root is checked too. */
    private static List<Path> sparkDirs() {
        Path root = FabricDash.getServerRootDirectory().toPath().toAbsolutePath().normalize();
        return List.of(root.resolve("config").resolve("spark"), root.resolve("spark"));
    }

    private static Map<Path, Long> profiles(Path dir) {
        Map<Path, Long> out = new HashMap<>();
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (Stream<Path> walk = Files.walk(dir, 3)) {
            walk.filter(p -> p.getFileName().toString().endsWith(".sparkprofile")).forEach(p -> {
                try {
                    out.put(p, Files.getLastModifiedTime(p).toMillis());
                } catch (IOException ignored) {
                    // skip
                }
            });
        } catch (IOException ignored) {
            // empty
        }
        return out;
    }

    private static Path newest(Path dir, Map<Path, Long> before, long notBefore) {
        Path best = null;
        long bestTime = 0;
        for (Map.Entry<Path, Long> e : profiles(dir).entrySet()) {
            Long old = before.get(e.getKey());
            if ((old == null || e.getValue() > old) && e.getValue() >= notBefore && e.getValue() >= bestTime) {
                best = e.getKey();
                bestTime = e.getValue();
            }
        }
        return best;
    }
}

package dash;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.fabricmc.loader.api.FabricLoader;

import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class StatsCollector {

    private static final int MAX_SAMPLES = 60_480;
    // 200 ticks = 10 seconds at 20 TPS
    private static final long SAMPLE_INTERVAL_SECONDS = 10;

    private final String dashVersion;
    private final List<StatsSample> history = new CopyOnWriteArrayList<>();
    private ScheduledFuture<?> task;

    public StatsCollector() {
        this.dashVersion = FabricLoader.getInstance().getModContainer(FabricDash.MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("unknown");
    }

    private static final int PERSIST_EVERY_SAMPLES = 60; // every 10 minutes at one sample per 10 s
    private static final int PERSIST_POINTS = 2_000;
    private int samplesSincePersist = 0;

    public void start() {
        loadPersisted();
        ScheduledExecutorService scheduler = FabricDash.getInstance().getScheduler();
        if (scheduler != null) {
            task = scheduler.scheduleAtFixedRate(this::collectSample,
                    SAMPLE_INTERVAL_SECONDS, SAMPLE_INTERVAL_SECONDS, TimeUnit.SECONDS);
        }
    }

    private java.nio.file.Path persistFile() {
        return FabricDash.getDataDir().resolve("server-graphs.json");
    }

    /** Reads the history written by {@link #persist()} so the graphs survive a restart. */
    private void loadPersisted() {
        java.nio.file.Path file = persistFile();
        try {
            if (!java.nio.file.Files.isRegularFile(file) || java.nio.file.Files.size(file) > 16L * 1024L * 1024L) {
                return;
            }
            String text = java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
            com.google.gson.JsonElement root = com.google.gson.JsonParser.parseString(text);
            if (!root.isJsonArray()) {
                return;
            }
            long oldest = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7);
            List<StatsSample> loaded = new java.util.ArrayList<>();
            for (com.google.gson.JsonElement element : root.getAsJsonArray()) {
                if (!element.isJsonObject()) continue;
                com.google.gson.JsonObject o = element.getAsJsonObject();
                long t = o.has("t") ? o.get("t").getAsLong() : 0L;
                if (t < oldest) continue;
                loaded.add(new StatsSample(t, num(o, "tps"), num(o, "mspt"), (long) num(o, "ram"), (long) num(o, "ramMax"),
                        num(o, "cpuUsage"), (int) num(o, "ow"), (int) num(o, "nether"), (int) num(o, "end"), dashVersion));
            }
            loaded.sort(java.util.Comparator.comparingLong(sample -> sample.timestamp));
            synchronized (history) {
                history.addAll(0, loaded);
            }
        } catch (Exception ex) {
            FabricDash.LOGGER.warn("Graph history could not be restored: " + ex.getMessage());
        }
    }

    private static double num(com.google.gson.JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsDouble() : 0.0d;
    }

    /** Writes a down-sampled copy of the history (temp file, then atomic move). */
    private void persist() {
        try {
            java.nio.file.Path file = persistFile();
            java.nio.file.Files.createDirectories(file.getParent());
            java.nio.file.Path temp = file.resolveSibling("server-graphs.json.tmp");
            java.nio.file.Files.writeString(temp,
                    getHistoryJson(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7), PERSIST_POINTS),
                    java.nio.charset.StandardCharsets.UTF_8);
            try {
                java.nio.file.Files.move(temp, file, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                java.nio.file.Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception ex) {
            FabricDash.LOGGER.warn("Graph history could not be saved: " + ex.getMessage());
        }
    }

    public void stop() {
        if (task != null) {
            task.cancel(false);
        }
        persist();
    }

    private void collectSample() {
        MinecraftServer server = FabricDash.getServer();
        if (server == null) return;

        double tps = 20.0;
        double mspt = 0.0;

        try {
            mspt = server.getAverageTickTimeNanos() / 1_000_000.0;
            tps = Math.min(20.0, 1000.0 / mspt);
        } catch (Throwable ignored) {
        }

        long maxMem = Runtime.getRuntime().maxMemory() / 1024 / 1024;
        long totalMem = Runtime.getRuntime().totalMemory() / 1024 / 1024;
        long freeMem = Runtime.getRuntime().freeMemory() / 1024 / 1024;
        long usedMem = totalMem - freeMem;

        double cpuPercent = 0.0;
        try {
            java.lang.management.OperatingSystemMXBean osBean = java.lang.management.ManagementFactory
                    .getOperatingSystemMXBean();
            if (osBean instanceof com.sun.management.OperatingSystemMXBean sunBean) {
                double load = sunBean.getCpuLoad();
                cpuPercent = (load < 0.0) ? 0.0 : (load * 100.0);
            }
        } catch (Exception e) {
            // Ignore, fallback to 0.0
        }

        int overworldChunks = 0;
        int netherChunks = 0;
        int endChunks = 0;

        try {
            for (ServerLevel world : server.getAllLevels()) {
                int chunks = ((ServerChunkCache) world.getChunkSource()).getLoadedChunksCount();
                if (world.dimension() == Level.OVERWORLD) {
                    overworldChunks += chunks;
                } else if (world.dimension() == Level.NETHER) {
                    netherChunks += chunks;
                } else if (world.dimension() == Level.END) {
                    endChunks += chunks;
                }
            }
        } catch (Throwable ignored) {
        }

        StatsSample sample = new StatsSample(
                System.currentTimeMillis(),
                tps,
                mspt,
                usedMem,
                maxMem,
                cpuPercent,
                overworldChunks,
                netherChunks,
                endChunks,
                dashVersion);

        synchronized (history) {
            history.add(sample);
            while (history.size() > MAX_SAMPLES) {
                history.remove(0);
            }
        }
        if (++samplesSincePersist >= PERSIST_EVERY_SAMPLES) {
            samplesSincePersist = 0;
            persist();
        }
    }

    public List<StatsSample> getHistory() {
        return new LinkedList<>(history);
    }

    public StatsSample getLatest() {
        if (history.isEmpty()) {
            return new StatsSample(System.currentTimeMillis(), 20.0, 0, 0, 0, 0.0, 0, 0, 0, dashVersion);
        }
        return history.get(history.size() - 1);
    }

    public String getHistoryJson() {
        return getHistoryJson(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1), 600);
    }

    public String getHistoryJson(long sinceEpochMillis, int maxPoints) {
        StringBuilder json = new StringBuilder("[");
        List<StatsSample> samples = getHistory();
        samples.removeIf(sample -> sample.timestamp < sinceEpochMillis);
        int limit = Math.max(1, Math.min(maxPoints, 2_000));
        int step = Math.max(1, (int) Math.ceil(samples.size() / (double) limit));
        boolean wrote = false;
        // Each output point stands for `step` samples and keeps the worst values of the group (lowest TPS, highest
        // MSPT/RAM/CPU), so a short lag spike is not thinned away on the longer ranges.
        for (int i = 0; i < samples.size(); i += step) {
            int end = Math.min(samples.size(), i + step);
            StatsSample point = step == 1 ? samples.get(i) : worstOf(samples.subList(i, end));
            if (wrote)
                json.append(",");
            json.append(point.toJson());
            wrote = true;
        }
        json.append("]");
        return json.toString();
    }

    private StatsSample worstOf(List<StatsSample> group) {
        StatsSample last = group.get(group.size() - 1);
        double tps = last.tps;
        double mspt = last.mspt;
        long ram = last.ramUsed;
        double cpu = last.cpuUsage;
        for (StatsSample sample : group) {
            tps = Math.min(tps, sample.tps);
            mspt = Math.max(mspt, sample.mspt);
            ram = Math.max(ram, sample.ramUsed);
            cpu = Math.max(cpu, sample.cpuUsage);
        }
        return new StatsSample(last.timestamp, tps, mspt, ram, last.ramMax, cpu, last.overworldChunks,
                last.netherChunks, last.endChunks, last.dashVersion);
    }

    public static class StatsSample {
        public final long timestamp;
        public final double tps;
        public final double mspt;
        public final long ramUsed;
        public final long ramMax;
        public final double cpuUsage;
        public final int overworldChunks;
        public final int netherChunks;
        public final int endChunks;
        public final String dashVersion;

        public StatsSample(long timestamp, double tps, double mspt, long ramUsed, long ramMax, double cpuUsage,
                int overworldChunks, int netherChunks, int endChunks, String dashVersion) {
            this.timestamp = timestamp;
            this.tps = tps;
            this.mspt = mspt;
            this.ramUsed = ramUsed;
            this.ramMax = ramMax;
            this.cpuUsage = cpuUsage;
            this.overworldChunks = overworldChunks;
            this.netherChunks = netherChunks;
            this.endChunks = endChunks;
            this.dashVersion = dashVersion == null ? "unknown" : dashVersion;
        }

        public String toJson() {
            return String.format(java.util.Locale.ROOT,
                    "{\"t\":%d,\"tps\":%.2f,\"mspt\":%.2f,\"ram\":%d,\"ramMax\":%d,\"cpuUsage\":%.2f,\"ow\":%d,\"nether\":%d,\"end\":%d,\"dashVersion\":\"%s\"}",
                    timestamp, tps, mspt, ramUsed, ramMax, cpuUsage, overworldChunks, netherChunks, endChunks,
                    dashVersion.replace("\\", "\\\\").replace("\"", "\\\""));
        }
    }
}

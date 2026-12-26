package dash;

import dash.graphs.GraphEvents;
import dash.graphs.GraphHistory;
import dash.graphs.GraphPoint;
import dash.graphs.GraphView;
import dash.graphs.JvmProbe;
import dash.graphs.SessionCounter;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.fabricmc.loader.api.FabricLoader;

import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class StatsCollector {

    private static final long SAMPLE_INTERVAL_SECONDS = GraphPoint.RAW_SECONDS;
    private static final int PERSIST_EVERY_SAMPLES = 60; // every 10 minutes at one sample per 10 s
    private static final long EVENT_CACHE_MS = 20_000L;

    private final String dashVersion;
    private final GraphHistory history = new GraphHistory();
    private final GraphEvents events;
    private ScheduledFuture<?> task;
    private int samplesSincePersist = 0;
    private long lastSampleAt = 0;
    private boolean playersFilled = false;
    private List<GraphEvents.Event> cachedEvents = List.of();
    private boolean cachedNames;
    private long cachedEventsAt = 0;

    public StatsCollector() {
        this.dashVersion = FabricLoader.getInstance().getModContainer(FabricDash.MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("unknown");
        this.events = new GraphEvents(FabricDash.getDataDir().resolve("graph-events.json"));
    }

    public void start() {
        loadPersisted();
        events.started(System.currentTimeMillis(), JvmProbe.startedAt());
        ScheduledExecutorService scheduler = FabricDash.getInstance().getScheduler();
        if (scheduler != null) {
            task = scheduler.scheduleAtFixedRate(this::sampleSafely,
                    SAMPLE_INTERVAL_SECONDS, SAMPLE_INTERVAL_SECONDS, TimeUnit.SECONDS);
        }
    }

    public void stop() {
        if (task != null) {
            task.cancel(false);
        }
        persist();
        events.stopped(System.currentTimeMillis(), JvmProbe.startedAt());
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
            history.restore(GraphHistory.fromFile(
                    java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8), System.currentTimeMillis()));
        } catch (Exception ex) {
            FabricDash.LOGGER.warn("Graph history could not be restored: " + ex.getMessage());
        }
    }

    /** Writes a down-sampled copy of the history (temp file, then atomic move). */
    private synchronized void persist() {
        try {
            GraphEvents.writeAtomically(persistFile(), history.toFile(System.currentTimeMillis(), dashVersion));
        } catch (Exception ex) {
            FabricDash.LOGGER.warn("Graph history could not be saved: " + ex.getMessage());
        }
    }

    /** History of an older Dash has no player counts; the recorded sessions know them. Runs once, off the game thread. */
    private void fillPlayersOnce() {
        if (playersFilled) {
            return;
        }
        playersFilled = true;
        try {
            if (FabricDash.getPlayerDataManager() != null) {
                history.fillPlayers(SessionCounter.of(
                        FabricDash.getPlayerDataManager().sessionSpans(System.currentTimeMillis() - GraphHistory.KEEP), System.currentTimeMillis()));
            }
        } catch (RuntimeException ex) {
            FabricDash.LOGGER.debug("Player counts of older graph samples stay unknown: " + ex.getMessage());
        }
    }

    /**
     * Everything that happened in the recorded week, for the time axis. {@code withNames}: the viewer may read the audit log, so
     * the names of changed mods and settings are included.
     */
    public synchronized List<GraphEvents.Event> events(boolean withNames) {
        long now = System.currentTimeMillis();
        if (now - cachedEventsAt < EVENT_CACHE_MS && cachedNames == withNames) {
            return cachedEvents;
        }
        long from = now - GraphHistory.KEEP;
        List<GraphEvents.Event> out = new java.util.ArrayList<>(events.since(from));
        if (FabricDash.getBackupManager() != null) {
            FabricDash.getBackupManager().listBackups().stream().filter(b -> b.timestamp() >= from)
                    .forEach(b -> out.add(new GraphEvents.Event(b.timestamp(), GraphEvents.Kind.BACKUP, "")));
        }
        if (FabricDash.getAuditDataManager() != null) {
            FabricDash.getAuditDataManager().entriesSince(from, GraphEvents.auditActions(), 400).forEach(a -> {
                GraphEvents.Event e = GraphEvents.fromAudit(a.timestamp(), a.action(), a.details(), withNames);
                if (e != null) {
                    out.add(e);
                }
            });
        }
        cachedEvents = GraphEvents.tidy(out);
        cachedNames = withNames;
        cachedEventsAt = now;
        return cachedEvents;
    }

    /** Everything the graphs page draws for one range, see {@link GraphView}. */
    public String viewJson(String range, boolean withNames) {
        return GraphView.build(history.all(), events(withNames), range, System.currentTimeMillis()).toString();
    }

    /** A timer that threw once would never run again. */
    private void sampleSafely() {
        try {
            collectSample();
        } catch (RuntimeException | LinkageError ex) {
            FabricDash.LOGGER.debug("Graph sample skipped: " + ex);
        }
    }

    private void collectSample() {
        MinecraftServer server = FabricDash.getServer();
        if (server == null) return;
        fillPlayersOnce();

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

        int[] chunks = loadedChunks(server);
        long now = System.currentTimeMillis();
        // a busy machine can delay the timer: the sample then covers more than ten seconds
        int seconds = lastSampleAt == 0 ? GraphPoint.RAW_SECONDS
                : (int) Math.max(1, Math.min(GraphHistory.MAX_SAMPLE_SECONDS, Math.round((now - lastSampleAt) / 1000.0)));
        lastSampleAt = now;

        history.add(GraphPoint.sample(now, seconds, tps, mspt, msptP95(server), usedMem, JvmProbe.ramAfterGc(), maxMem,
                JvmProbe.cpu(), JvmProbe.cpuOwn(), server.getPlayerCount(), chunks[0], chunks[1], chunks[2]));
        if (++samplesSincePersist >= PERSIST_EVERY_SAMPLES) {
            samplesSincePersist = 0;
            persist();
        }
    }

    public List<StatsSample> getHistory() {
        List<StatsSample> out = new LinkedList<>();
        for (GraphPoint p : history.all()) {
            out.add(new StatsSample(p, dashVersion));
        }
        return out;
    }

    public StatsSample getLatest() {
        GraphPoint last = history.latest();
        if (last == null) {
            return new StatsSample(System.currentTimeMillis(), 20.0, 0, 0, 0, 0.0, 0, 0, 0, dashVersion);
        }
        return new StatsSample(last, dashVersion);
    }

    /** 95 % of the last 100 ticks were faster than this many milliseconds; -1 when fewer than 20 are known. */
    private static double msptP95(MinecraftServer server) {
        try {
            long[] known = java.util.Arrays.stream(server.getTickTimesNanos()).filter(t -> t > 0).sorted().toArray();
            return known.length < 20 ? -1 : known[(int) Math.min(known.length - 1, Math.floor(known.length * 0.95))] / 1_000_000.0;
        } catch (RuntimeException | LinkageError ex) {
            return -1;
        }
    }

    /** Loaded chunks of overworld, nether and end. */
    private static int[] loadedChunks(MinecraftServer server) {
        int[] out = new int[3];
        try {
            for (ServerLevel world : server.getAllLevels()) {
                int chunks = world.getChunkSource().getLoadedChunksCount();
                if (world.dimension() == Level.OVERWORLD) {
                    out[0] += chunks;
                } else if (world.dimension() == Level.NETHER) {
                    out[1] += chunks;
                } else if (world.dimension() == Level.END) {
                    out[2] += chunks;
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public String getHistoryJson() {
        return getHistoryJson(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1), 600);
    }

    /**
     * Each output point stands for one or more samples and keeps the worst values of the group (lowest TPS, highest MSPT/RAM/CPU), so
     * a short lag spike is not thinned away on the longer ranges.
     */
    public String getHistoryJson(long sinceEpochMillis, int maxPoints) {
        StringBuilder json = new StringBuilder("[");
        for (GraphPoint point : GraphHistory.thin(history.since(sinceEpochMillis), Math.max(1, Math.min(maxPoints, 2_000)))) {
            if (json.length() > 1)
                json.append(",");
            json.append(point.toJson(dashVersion));
        }
        return json.append("]").toString();
    }

    /** One sample as the rest of the panel reads it: a {@link GraphPoint} plus the version of Dash. */
    public static class StatsSample extends GraphPoint {
        public final String dashVersion;

        public StatsSample(long timestamp, double tps, double mspt, long ramUsed, long ramMax, double cpuUsage,
                int overworldChunks, int netherChunks, int endChunks, String dashVersion) {
            this(GraphPoint.sample(timestamp, GraphPoint.RAW_SECONDS, tps, mspt, -1, ramUsed, -1, ramMax, cpuUsage, -1, -1,
                    overworldChunks, netherChunks, endChunks), dashVersion);
        }

        StatsSample(GraphPoint point, String dashVersion) {
            super(point);
            this.dashVersion = dashVersion == null ? "unknown" : dashVersion;
        }

        public String toJson() {
            return toJson(dashVersion);
        }
    }
}

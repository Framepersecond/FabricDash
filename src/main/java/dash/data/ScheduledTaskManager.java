package dash.data;

import dash.FabricDash;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

/**
 * Manages user-defined recurring scheduled tasks stored in SQLite.
 * Each task has: type (broadcast / command), interval (minutes), payload, enabled flag.
 * Commands and broadcasts execute on the server main thread via server.execute().
 */
public class ScheduledTaskManager {

    private static final Logger logger = LoggerFactory.getLogger(ScheduledTaskManager.class);
    private final MinecraftServer server;
    private final Path dataFolder;
    private Connection connection;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "ForgeDash-ScheduledTasks");
        t.setDaemon(true);
        return t;
    });
    private final Map<Integer, ScheduledFuture<?>> runningTasks = new ConcurrentHashMap<>();

    public static final String TYPE_BROADCAST = "broadcast";
    public static final String TYPE_COMMAND = "command";
    public static final int MAX_PAYLOAD_LENGTH = 256;
    public static final int MAX_TASKS = 100;

    public ScheduledTaskManager(MinecraftServer server, Path dataFolder) {
        this.server = server;
        this.dataFolder = dataFolder;
        initDatabase();
        if (connection != null) {
            startAllEnabled();
        }
    }

    private void initDatabase() {
        try {
            connection = SqliteConnections.open(dataFolder, "scheduled_tasks.db");

            try (Statement stmt = connection.createStatement()) {
                stmt.execute("""
                    CREATE TABLE IF NOT EXISTS scheduled_tasks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        task_type TEXT NOT NULL,
                        interval_minutes INTEGER NOT NULL,
                        payload TEXT NOT NULL,
                        enabled INTEGER NOT NULL DEFAULT 1,
                        created_at INTEGER NOT NULL
                    )
                """);
                try {
                    // Remembers the last run, so a restart does not push the next run a whole interval into the future.
                    stmt.execute("ALTER TABLE scheduled_tasks ADD COLUMN last_run INTEGER NOT NULL DEFAULT 0");
                } catch (SQLException alreadyThere) {
                    // Column exists already.
                }
            }
        } catch (SQLException e) {
            logger.error("ScheduledTask DB init failed: {}", e.getMessage());
        }
    }

    /** Start all enabled tasks from the database. */
    public void startAllEnabled() {
        for (ScheduledTask task : getAllTasks()) {
            if (task.enabled()) {
                scheduleTask(task);
            }
        }
    }

    /** Stop all running timers. */
    public void stopAll() {
        for (ScheduledFuture<?> future : runningTasks.values()) {
            future.cancel(false);
        }
        runningTasks.clear();
    }

    /**
     * Add a new scheduled task and start it if enabled.
     */
    public int addTask(String taskType, int intervalMinutes, String payload, boolean enabled) {
        String normalizedType = taskType == null ? "" : taskType.trim().toLowerCase();
        String normalizedPayload = payload == null ? "" : payload.trim();
        if ((!TYPE_BROADCAST.equals(normalizedType) && !TYPE_COMMAND.equals(normalizedType))
                || intervalMinutes < 1 || intervalMinutes > 10080
                || normalizedPayload.isBlank()
                || normalizedPayload.length() > MAX_PAYLOAD_LENGTH
                || dash.security.InputRules.hasControlChars(normalizedPayload)) {
            return -1;
        }

        if (getAllTasks().size() >= MAX_TASKS) {
            return -1;
        }
        int id = -1;
        try (PreparedStatement stmt = connection.prepareStatement(
                "INSERT INTO scheduled_tasks (task_type, interval_minutes, payload, enabled, created_at) VALUES (?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            stmt.setString(1, normalizedType);
            stmt.setInt(2, intervalMinutes);
            stmt.setString(3, normalizedPayload);
            stmt.setInt(4, enabled ? 1 : 0);
            stmt.setLong(5, System.currentTimeMillis());
            stmt.executeUpdate();
            ResultSet rs = stmt.getGeneratedKeys();
            if (rs.next()) {
                id = rs.getInt(1);
            }
        } catch (SQLException e) {
            logger.warn("Failed to add scheduled task: {}", e.getMessage());
            return -1;
        }

        if (id > 0 && enabled) {
            ScheduledTask task = getTask(id);
            if (task != null)
                scheduleTask(task);
        }
        return id;
    }

    /**
     * Toggle enabled/disabled for a task.
     */
    public void setEnabled(int taskId, boolean enabled) {
        try (PreparedStatement stmt = connection.prepareStatement(
                "UPDATE scheduled_tasks SET enabled = ? WHERE id = ?")) {
            stmt.setInt(1, enabled ? 1 : 0);
            stmt.setInt(2, taskId);
            stmt.executeUpdate();
        } catch (SQLException e) {
            logger.warn("Failed to toggle task: {}", e.getMessage());
        }

        if (enabled) {
            ScheduledTask task = getTask(taskId);
            if (task != null) scheduleTask(task);
        } else {
            cancelTask(taskId);
        }
    }

    /**
     * Delete a scheduled task permanently.
     */
    public void deleteTask(int taskId) {
        cancelTask(taskId);
        try (PreparedStatement stmt = connection.prepareStatement(
                "DELETE FROM scheduled_tasks WHERE id = ?")) {
            stmt.setInt(1, taskId);
            stmt.executeUpdate();
        } catch (SQLException e) {
            logger.warn("Failed to delete task: {}", e.getMessage());
        }
    }

    /** Cancel a running timer for a task. */
    private void cancelTask(int taskId) {
        ScheduledFuture<?> future = runningTasks.remove(taskId);
        if (future != null) future.cancel(false);
    }

    /** Schedule a repeating timer. Execution is dispatched to the server main thread. */
    private void scheduleTask(ScheduledTask task) {
        cancelTask(task.id());
        long intervalMillis = task.intervalMinutes() * 60_000L;
        long now = System.currentTimeMillis();
        long lastRun = loadLastRun(task.id());
        long base = lastRun > 0 ? lastRun : task.createdAt();
        long waitMillis = base + intervalMillis - now;
        // Continue the schedule across restarts; a run that came due while the server was off happens one minute
        // after startup instead of a full interval later.
        long initialMillis = waitMillis <= 0 ? 60_000L : Math.min(intervalMillis, Math.max(1_000L, waitMillis));
        ScheduledFuture<?> future = executor.scheduleAtFixedRate(
                () -> server.execute(() -> executeTask(task)),
                initialMillis, intervalMillis, TimeUnit.MILLISECONDS);
        runningTasks.put(task.id(), future);
    }

    private long loadLastRun(int taskId) {
        try (PreparedStatement stmt = connection.prepareStatement("SELECT last_run FROM scheduled_tasks WHERE id = ?")) {
            stmt.setInt(1, taskId);
            ResultSet rs = stmt.executeQuery();
            return rs.next() ? rs.getLong(1) : 0L;
        } catch (SQLException e) {
            return 0L;
        }
    }

    private void storeLastRun(int taskId) {
        try (PreparedStatement stmt = connection.prepareStatement("UPDATE scheduled_tasks SET last_run = ? WHERE id = ?")) {
            stmt.setLong(1, System.currentTimeMillis());
            stmt.setInt(2, taskId);
            stmt.executeUpdate();
        } catch (SQLException ignored) {
            // The schedule still runs; only the restart bookkeeping is lost.
        }
    }

    /** Execute the task action on the server main thread. */
    private void executeTask(ScheduledTask task) {
        storeLastRun(task.id());
        // The task text is operator input: it is logged as data, never read for an actor ("SYSTEM" is explicit).
        switch (task.taskType()) {
            case TYPE_BROADCAST -> {
                server.getPlayerList().broadcastSystemMessage(Component.literal(task.payload()), false);
                dash.WebActionLogger.log("SCHEDULED_BROADCAST", "task=" + task.id() + " text=" + task.payload(), "SYSTEM", "");
            }
            case TYPE_COMMAND -> {
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), task.payload());
                dash.WebActionLogger.log("SCHEDULED_COMMAND", "task=" + task.id() + " command="
                        + dash.security.ConsoleCommandPolicy.maskForLog(task.payload()), "SYSTEM", "");
            }
            default -> logger.warn("Unknown scheduled task type: {}", task.taskType());
        }
    }

    /** Retrieve a single task by id. */
    public ScheduledTask getTask(int id) {
        try (PreparedStatement stmt = connection.prepareStatement(
                "SELECT * FROM scheduled_tasks WHERE id = ?")) {
            stmt.setInt(1, id);
            ResultSet rs = stmt.executeQuery();
            if (rs.next()) {
                return fromRow(rs);
            }
        } catch (SQLException ignored) {}
        return null;
    }

    /** Retrieve all tasks ordered by creation time. */
    public List<ScheduledTask> getAllTasks() {
        List<ScheduledTask> tasks = new ArrayList<>();
        try (Statement stmt = connection.createStatement()) {
            ResultSet rs = stmt.executeQuery("SELECT * FROM scheduled_tasks ORDER BY created_at DESC");
            while (rs.next()) {
                tasks.add(fromRow(rs));
            }
        } catch (SQLException ignored) {}
        return tasks;
    }

    private ScheduledTask fromRow(ResultSet rs) throws SQLException {
        return new ScheduledTask(
                rs.getInt("id"),
                rs.getString("task_type"),
                rs.getInt("interval_minutes"),
                rs.getString("payload"),
                rs.getInt("enabled") == 1,
                rs.getLong("created_at")
        );
    }

    public boolean isRunning(int taskId) {
        return runningTasks.containsKey(taskId);
    }

    public void close() {
        stopAll();
        executor.shutdown();
        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
            }
        } catch (SQLException ignored) {}
    }

    public record ScheduledTask(int id, String taskType, int intervalMinutes, String payload, boolean enabled, long createdAt) {
        public String getFormattedType() {
            return switch (taskType) {
                case TYPE_BROADCAST -> "Broadcast";
                case TYPE_COMMAND -> "Console Command";
                default -> taskType;
            };
        }

        public String getFormattedInterval() {
            if (intervalMinutes < 60) return intervalMinutes + " min";
            int h = intervalMinutes / 60;
            int m = intervalMinutes % 60;
            return m == 0 ? h + "h" : h + "h " + m + "m";
        }
    }
}

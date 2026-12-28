package dash;

import dash.update.JarInspector;
import dash.update.UpdateBackend;
import dash.update.UpdateModels.ConsoleLine;
import dash.update.UpdateModels.ConsoleTail;
import dash.update.UpdateModels.InstalledPlugin;
import dash.update.UpdateModels.LabRun;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Mod adapter of the update manager. The "installed plugins" are the mod jars in the {@code mods} folder (id and version
 * from {@code fabric.mod.json} or {@code neoforge.mods.toml}; jars without such a descriptor, and the nested jars inside a
 * mod, are not listed). Modrinth is asked with the loader of this server ({@code fabric} or {@code neoforge}); the lookup by
 * file hash works exactly as for plugins. The same class runs in ForgeDash and FabricDash.
 *
 * Honest limits of this platform:
 * <ul>
 * <li><b>No trial boot.</b> The Shadow Boot Lab of the Intelligence page starts a copy of the server, but a mod does not log an
 * "enabling" line that could prove that the updated mod loaded, and Dash cannot judge a mod boot like a plugin boot. The trial
 * therefore reports that it is not available instead of a verdict; an update can still be installed with the explicit override
 * (type OVERRIDE), after which the watch and the automatic rollback protect it as usual.</li>
 * <li>A mod jar cannot be unloaded: the swap happens while the server stops. On Linux (and any system that lets a program
 * replace a file another program has open) it happens right at the stop; on Windows the loaded jar is locked, the first attempt
 * fails (a warning in the log) and the update manager's shutdown hook completes the swap once the loader has closed the jar
 * (seen on the NeoForge test server: update and rollback both completed that way).</li>
 * <li>The configuration saved with a rollback point is the folder {@code config/<mod id>} (if there is one); a single
 * {@code <mod id>-common.toml} file is not part of it.</li>
 * <li>Restarting stops the server; it only comes back when its launcher script, service or host starts it again.</li>
 * </ul>
 */
final class ModUpdateBackend implements UpdateBackend {
    private static final String NO_TRIAL = "Trial not available on this platform: Dash cannot test-boot a "
            + "Fabric or NeoForge server with the new mod, so nothing was tested. You can still install the update with the override; "
            + "the watch and the automatic rollback then protect it.";

    private record Descriptor(String id, String version) {
    }

    private record Cached(long size, long modified, Descriptor descriptor) {
    }

    private final MinecraftServer server;
    private final Map<Path, Cached> cache = new ConcurrentHashMap<>();

    ModUpdateBackend(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public List<InstalledPlugin> installed() {
        List<InstalledPlugin> out = new ArrayList<>();
        Path mods = pluginsDir();
        if (!Files.isDirectory(mods)) {
            return out;
        }
        Set<String> seen = new HashSet<>();
        List<Path> jars = new ArrayList<>();
        try (Stream<Path> stream = Files.list(mods)) {
            stream.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar") && !p.getFileName().toString().startsWith("."))
                    .filter(Files::isRegularFile).sorted().forEach(jars::add);
        } catch (IOException ex) {
            return out;
        }
        for (Path jar : jars) {
            Descriptor d = descriptor(jar);
            if (d == null || !seen.add(d.id().toLowerCase(Locale.ROOT))) {
                continue;
            }
            out.add(new InstalledPlugin(d.id(), d.version(), jar, dataFolder(d.id()), loaded(d.id())));
        }
        return out;
    }

    private Descriptor descriptor(Path jar) {
        try {
            long size = Files.size(jar);
            long modified = Files.getLastModifiedTime(jar).toMillis();
            Cached known = cache.get(jar);
            if (known != null && known.size == size && known.modified == modified) {
                return known.descriptor;
            }
            JarInspector.Info info = JarInspector.inspect(jar);
            Descriptor d = info.hasDescriptor() && !info.name().isBlank() ? new Descriptor(info.name(), info.version()) : null;
            cache.put(jar, new Cached(size, modified, d));
            return d;
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    /** Whether the loader has the mod loaded; a mod that is in the folder of a running server is loaded when the loader cannot say. */
    private static boolean loaded(String id) {
        try {
            if (ModOperations.fabric()) {
                Object loader = Class.forName("net.fabricmc.loader.api.FabricLoader").getMethod("getInstance").invoke(null);
                return (Boolean) loader.getClass().getMethod("isModLoaded", String.class).invoke(loader, id);
            }
            Object list = Class.forName("net.neoforged.fml.ModList").getMethod("get").invoke(null);
            return (Boolean) list.getClass().getMethod("isLoaded", String.class).invoke(list, id);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            return true;
        }
    }

    @Override
    public String minecraftVersion() {
        try {
            return server.getServerVersion();
        } catch (RuntimeException | LinkageError ex) {
            return "";
        }
    }

    @Override
    public List<String> loaders() {
        return ModOperations.fabric() ? List.of("fabric") : List.of("neoforge");
    }

    @Override
    public Path pluginsDir() {
        return FabricDash.getServerRootDirectory().toPath().toAbsolutePath().normalize().resolve("mods");
    }

    @Override
    public String ownPluginName() {
        return FabricDash.MOD_ID;
    }

    @Override
    public Path dataFolder(String pluginName) {
        return FabricDash.getServerRootDirectory().toPath().toAbsolutePath().normalize().resolve("config").resolve(pluginName);
    }

    @Override
    public boolean isPluginEnabled(String pluginName) {
        return loaded(pluginName);
    }

    @Override
    public ConsoleTail console(long afterSeq) {
        List<ConsoleLine> lines = new ArrayList<>();
        long last = afterSeq;
        for (ConsoleLogAppender.Entry e : ConsoleLogAppender.getEntries(afterSeq)) {
            if ("CMD".equals(e.level())) {
                continue;
            }
            lines.add(new ConsoleLine(e.seq(), e.level(), e.display()));
            last = Math.max(last, e.seq());
        }
        return new ConsoleTail(lines, last);
    }

    @Override
    public double tps() {
        try {
            double mspt = server.getAverageTickTimeNanos() / 1_000_000.0;
            return mspt <= 0 ? 20.0 : Math.min(20.0, 1000.0 / mspt);
        } catch (RuntimeException | LinkageError ex) {
            return -1;
        }
    }

    @Override
    public int onlinePlayers() {
        return ModOperations.onServer(server, () -> server.getPlayerList().getPlayers().size(), 0);
    }

    @Override
    public LabRun runLab(LabRequest request) {
        return new LabRun(false, false, false, 0L, List.of(NO_TRIAL), NO_TRIAL);
    }

    /** A mod server cannot be test-booted with a verdict (see the class comment). */
    @Override
    public boolean trialAvailable() {
        return false;
    }

    @Override
    public boolean disablePlugin(String pluginName) {
        return false;
    }

    @Override
    public void requestRestart(String reason, String actor) {
        FabricDash mod = FabricDash.getInstance();
        ScheduledExecutorService scheduler = mod == null ? null : mod.getScheduler();
        if (scheduler == null || scheduler.isShutdown() || !server.isRunning()) {
            return;
        }
        server.execute(() -> server.getPlayerList().broadcastSystemMessage(
                Component.literal("[Dash] The server restarts in 10 seconds: " + ModOperations.clean(reason, 200)).withStyle(ChatFormatting.YELLOW), false));
        scheduler.schedule(() -> {
            WebActionLogger.log("RESTART", "Server restart initiated by the update manager (" + actor + ")",
                    actor == null || actor.isBlank() ? null : actor, null);
            dash.restart.NeoDashRestart.request();
            server.halt(false);
        }, 10L, TimeUnit.SECONDS);
    }
}

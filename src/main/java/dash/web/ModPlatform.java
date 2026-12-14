package dash.web;

import dash.FabricDash;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.Person;
import net.minecraft.server.MinecraftServer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Loader facts used by the shared M3 pages. This is the Fabric flavour; ForgeDash ships a NeoForge flavour
 * with the same API so every page file stays identical between the two mods.
 */
public final class ModPlatform {

    private ModPlatform() {
    }

    /** One installed mod as the pages show it. {@code jar} may be empty for built-in mods. */
    public record ModEntry(String id, String name, String version, String authors, String description, String jar) {
    }

    public static String loaderName() {
        return "Fabric";
    }

    /** Loader key used by the Modrinth update scan. */
    public static String loaderKey() {
        return "fabric";
    }

    /** Console suggestion that reports server tick health on this loader. */
    public static String tpsCommand() {
        return "tick query";
    }

    public static String productName() {
        return "FabricDash";
    }

    /** Mod browser copy and Modrinth filters for this loader. */
    public static String browserLoaderLabel() {
        return "Fabric";
    }

    public static String browserPlatforms() {
        return "Fabric";
    }

    public static String browserPlaceholder() {
        return "Lithium, Simple Voice Chat, BlueMap…";
    }

    public static String browserFacets() {
        return "[[\"project_type:mod\"],[\"categories:fabric\"]]";
    }

    public static String browserLoaders() {
        return "[\"fabric\"]";
    }

    public static String minecraftVersion() {
        try {
            MinecraftServer server = FabricDash.getServer();
            return server == null ? "" : server.getServerVersion();
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static List<ModEntry> mods() {
        List<ModEntry> out = new ArrayList<>();
        try {
            for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
                String authors = "";
                try {
                    authors = mod.getMetadata().getAuthors().stream().map(Person::getName).collect(Collectors.joining(", "));
                } catch (Throwable ignored) {
                }
                String jar = "";
                try {
                    List<Path> paths = mod.getOrigin().getPaths();
                    if (!paths.isEmpty() && paths.get(0).getFileName() != null) {
                        jar = installedJar(paths.get(0).getFileName().toString());
                    }
                } catch (Throwable ignored) {
                }
                String description = mod.getMetadata().getDescription();
                out.add(new ModEntry(mod.getMetadata().getId(), firstNonBlank(mod.getMetadata().getName(), mod.getMetadata().getId()),
                        mod.getMetadata().getVersion().getFriendlyString(), authors, description == null ? "" : description.trim(), jar));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** Remote IP of a connected player ("Unknown" when the connection does not expose one). */
    public static String playerIp(net.minecraft.server.level.ServerPlayer player) {
        try {
            String ip = player.getIpAddress();
            return ip == null || ip.isBlank() ? "Unknown" : ip;
        } catch (Throwable ignored) {
            return "Unknown";
        }
    }

    /** File name when it is a jar inside the server's mods folder (the only files the panel may delete), else "". */
    private static String installedJar(String fileName) {
        if (fileName == null || !fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".jar")) {
            return "";
        }
        try {
            java.io.File root = FabricDash.getServerRootDirectory();
            return root != null && new java.io.File(new java.io.File(root, "mods"), fileName).isFile() ? fileName : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String firstNonBlank(String a, String b) {
        return a != null && !a.isBlank() ? a : b == null ? "" : b;
    }
}

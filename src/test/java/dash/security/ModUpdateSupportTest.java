package dash.security;

import dash.update.JarInspector;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Wave 3 / B on a mod server (ForgeDash and FabricDash only): the update manager reads mod descriptors
 * ({@code fabric.mod.json}, {@code neoforge.mods.toml}, {@code mods.toml}) like plugin descriptors, so a downloaded mod jar
 * passes the "is this the mod that is installed" check, and a plugin jar still reads as before.
 */
final class ModUpdateSupportTest {
    private ModUpdateSupportTest() {
    }

    static void run() throws Exception {
        Path dir = Files.createTempDirectory("mod-update-support");
        try {
            fabric(dir);
            neoforge(dir);
            legacyForge(dir);
            plugin(dir);
            noDescriptor(dir);
            configLineBreaks(dir);
        } finally {
            try (var walk = Files.walk(dir)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
        System.out.println("ModUpdateSupportTest: all checks passed");
    }

    private static void fabric(Path dir) throws Exception {
        Path jar = jar(dir, "fabric.jar", Map.of("fabric.mod.json",
                "{\"schemaVersion\":1,\"id\":\"sodium\",\"version\":\"0.6.13+mc1.21.8\",\"name\":\"Sodium\","
                        + "\"depends\":{\"id\":\"nested-id-must-not-win\"},\"custom\":{\"id\":\"other\"}}"));
        JarInspector.Info info = JarInspector.inspect(jar);
        check(info.hasDescriptor(), "fabric descriptor found");
        check("sodium".equals(info.name()), "fabric id is the name: " + info.name());
        check("0.6.13+mc1.21.8".equals(info.version()), "fabric version: " + info.version());
        check(info.commands().isEmpty() && info.permissions().isEmpty() && info.configKeys().isEmpty(), "a mod declares no commands or permissions");
        Path bad = jar(dir, "fabric-bad.jar", Map.of("fabric.mod.json", "{not json"));
        check(!JarInspector.inspect(bad).hasDescriptor(), "invalid fabric.mod.json is no descriptor");
        Path noId = jar(dir, "fabric-noid.jar", Map.of("fabric.mod.json", "{\"version\":\"1\"}"));
        check(!JarInspector.inspect(noId).hasDescriptor(), "fabric.mod.json without id is no descriptor");
    }

    private static void neoforge(Path dir) throws Exception {
        String toml = "modLoader=\"javafml\"\nloaderVersion=\"[1,)\"\nlicense=\"MIT\"\n\n[[mods]]\nmodId=\"lithium\"\nversion=\"0.18.0\"\n"
                + "displayName=\"Lithium\"\n\n[[dependencies.lithium]]\nmodId=\"neoforge\"\ntype=\"required\"\nversionRange=\"[21,)\"\n";
        Path jar = jar(dir, "neo.jar", Map.of("META-INF/neoforge.mods.toml", toml));
        JarInspector.Info info = JarInspector.inspect(jar);
        check(info.hasDescriptor(), "neoforge descriptor found");
        check("lithium".equals(info.name()), "neoforge modId is the name, not the dependency: " + info.name());
        check("0.18.0".equals(info.version()), "neoforge version: " + info.version());
        Path none = jar(dir, "neo-none.jar", Map.of("META-INF/neoforge.mods.toml", "modLoader=\"javafml\"\n"));
        check(!JarInspector.inspect(none).hasDescriptor(), "toml without a [[mods]] table is no descriptor");
    }

    private static void legacyForge(Path dir) throws Exception {
        Path jar = jar(dir, "forge.jar", Map.of("META-INF/mods.toml", "[[mods]]\nmodId = 'oldmod'\nversion = '1.2.3'\n"));
        JarInspector.Info info = JarInspector.inspect(jar);
        check(info.hasDescriptor() && "oldmod".equals(info.name()) && "1.2.3".equals(info.version()), "mods.toml read");
    }

    private static void plugin(Path dir) throws Exception {
        Path jar = jar(dir, "plugin.jar", Map.of("plugin.yml", "name: Example\nversion: 2.0\nmain: com.example.Main\ncommands:\n  ex:\n    description: x\n"));
        JarInspector.Info info = JarInspector.inspect(jar);
        check(info.hasDescriptor() && "Example".equals(info.name()) && "2.0".equals(info.version()), "plugin.yml still read first");
        check(info.commands().contains("ex"), "plugin commands still read");
    }

    private static void noDescriptor(Path dir) throws Exception {
        Path jar = jar(dir, "library.jar", Map.of("readme.txt", "just a library"));
        check(!JarInspector.inspect(jar).hasDescriptor(), "a library jar has no descriptor");
    }

    /** A setting with a line break (the maintenance text) must survive a save and a reload of the mod's config file. */
    private static void configLineBreaks(Path dir) throws Exception {
        Path file = dir.resolve("config.yml");
        String mixed = "line one\nwith \"quotes\", a back\\slash and a literal \\n";
        dash.FabricConfig config = new dash.FabricConfig(file);
        config.set("features.maintenance-mode.motd", "&cMaintenance\n&7Back soon");
        config.set("features.offsite.folder", "D:\\new\\nas");
        config.set("features.offsite.note", "plain: with colon");
        config.set("features.maintenance-mode.mixed", mixed);
        config.save();
        String text = Files.readString(file, StandardCharsets.UTF_8);
        for (String line : text.split("\n")) {
            check(line.isBlank() || line.contains(":") || line.trim().startsWith("-"), "every line of the saved file is a key line: " + line);
        }
        dash.FabricConfig again = new dash.FabricConfig(file);
        again.reload();
        check("&cMaintenance\n&7Back soon".equals(again.getString("features.maintenance-mode.motd")), "two-line text survives: " + again.getString("features.maintenance-mode.motd"));
        check("D:\\new\\nas".equals(again.getString("features.offsite.folder")), "a Windows path with \\n in it is not damaged: " + again.getString("features.offsite.folder"));
        check("plain: with colon".equals(again.getString("features.offsite.note")), "colon value unchanged");
        check(mixed.equals(again.getString("features.maintenance-mode.mixed")), "mixed escapes: " + again.getString("features.maintenance-mode.mixed"));
        again.save();
        dash.FabricConfig third = new dash.FabricConfig(file);
        third.reload();
        check("&cMaintenance\n&7Back soon".equals(third.getString("features.maintenance-mode.motd")), "stable over a second round trip");
        check(mixed.equals(third.getString("features.maintenance-mode.mixed")), "mixed escapes stable over a second round trip");
    }

    private static Path jar(Path dir, String name, Map<String, String> entries) throws Exception {
        Path path = dir.resolve(name);
        try (OutputStream out = Files.newOutputStream(path); ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String, String> e : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return path;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("ModUpdateSupportTest: " + message);
        }
    }
}

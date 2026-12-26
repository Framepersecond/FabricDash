package dash.ui;

import dash.FabricDash;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Mods: the "textures" property of an online player's game profile (what the server shows, including skins applied
 * by skin mods). The authlib types changed between Minecraft versions (getters vs. records), so the profile is read
 * reflectively; the Minecraft classes are called directly (remapped by the loader toolchain). Found by
 * {@link SkinModule} through its class name.
 */
public final class ModSkinSource implements SkinModule.TextureSource {
    @Override
    public String textures(UUID uuid, String name) throws Exception {
        MinecraftServer server = FabricDash.getServer();
        if (server == null) {
            return null;
        }
        List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
        ServerPlayer match = null;
        for (ServerPlayer p : players) {
            if (uuid != null ? uuid.equals(p.getUUID()) : name != null && name.equalsIgnoreCase(p.getName().getString())) {
                match = p;
                break;
            }
        }
        if (match == null) {
            return null;
        }
        Object profile = match.getGameProfile();
        Object properties = call(profile, "properties", "getProperties");
        if (properties == null) {
            return null;
        }
        Object values;
        try {
            values = properties.getClass().getMethod("get", Object.class).invoke(properties, "textures");
        } catch (NoSuchMethodException ex) {
            Object multimap = call(properties, "properties", "asMap");
            values = multimap == null ? null : multimap.getClass().getMethod("get", Object.class).invoke(multimap, "textures");
        }
        if (!(values instanceof Collection<?> list) || list.isEmpty()) {
            return null;
        }
        Object property = list.iterator().next();
        Object value = call(property, "value", "getValue");
        return value == null ? null : value.toString();
    }

    private static Object call(Object target, String... names) throws Exception {
        for (String n : names) {
            try {
                Method m = target.getClass().getMethod(n);
                return m.invoke(target);
            } catch (NoSuchMethodException ignored) {
                // other authlib version
            }
        }
        return null;
    }
}

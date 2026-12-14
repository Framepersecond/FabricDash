package dash;

import dash.chatmod.ChatEngine;
import dash.chatmod.ChatPlatform;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanListEntry;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Mod side of chat moderation. The chat and command events are loader specific and sit in the two main classes
 * (NeoForge {@code ServerChatEvent} / {@code CommandEvent}, Fabric {@code ServerMessageEvents.ALLOW_CHAT_MESSAGE} /
 * {@code ALLOW_COMMAND_MESSAGE}); they call {@link #check} here, on the server thread, and act on the verdict. The rest is the
 * vanilla server: tell, kick and ban through the player list. Identical in ForgeDash and FabricDash.
 *
 * <p>Limits: there is no permission node, so the exemption is operator status (setting {@code ops-bypass}); a loader that
 * cannot rewrite a chat message (Fabric) blocks a message that would only be censored and sends the censored text itself
 * as a server line (unsigned).
 */
final class ModChatModeration implements ChatPlatform {
    private final MinecraftServer server;

    ModChatModeration(MinecraftServer server) {
        this.server = server;
    }

    // ------------------------------------------------------------------ entry points for the loader events

    /** Judges a chat message or command text; null when chat moderation is off (the event stays untouched). */
    ChatEngine.Verdict check(ServerPlayer player, String text, boolean command) {
        if (!Hooks.active() || player == null) {
            return null;
        }
        try {
            boolean exempt = Hooks.opsBypass() && server.getPlayerList().isOp(player.nameAndId());
            return Hooks.check(new ChatEngine.Msg(player.getUUID(), player.getName().getString(), text, address(player), exempt, command));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** The text of a command line ("/msg Steve hi" gives "hi") when the command filter is on and the command carries chat. */
    String commandText(String commandLine) {
        return Hooks.filterCommands() ? Hooks.commandText(commandLine) : null;
    }

    /** A chat component for text (the main class must not touch Minecraft types directly: its tests load it without the game). */
    static Component literal(String text) {
        return Component.literal(text);
    }

    boolean filterCommands() {
        return Hooks.filterCommands();
    }

    void joined(ServerPlayer player) {
        if (Hooks.active()) {
            Hooks.joined(player.getUUID(), player.getName().getString(), address(player));
        }
    }

    /** Sends a censored message in place of the blocked original (for loaders that cannot rewrite the chat message). */
    void rebroadcast(ServerPlayer player, String text) {
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("<" + player.getName().getString() + "> " + ModOperations.clean(text, 256)), false);
    }

    private static String address(ServerPlayer player) {
        try {
            String raw = player.getIpAddress();
            if (raw == null) {
                return "";
            }
            String ip = raw.startsWith("/") ? raw.substring(1) : raw;
            int colon = ip.lastIndexOf(':');
            if (colon > 0 && ip.indexOf(':') == colon) {
                ip = ip.substring(0, colon);
            } else if (ip.startsWith("[") && ip.contains("]")) {
                ip = ip.substring(1, ip.indexOf(']'));
            }
            return ip;
        } catch (RuntimeException ex) {
            return "";
        }
    }

    // ------------------------------------------------------------------ platform

    @Override
    public void tell(String playerName, String line) {
        try {
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayerByName(playerName);
                if (player != null) {
                    player.sendSystemMessage(Component.literal(ModOperations.clean(line, 300)).withStyle(ChatFormatting.YELLOW));
                }
            });
        } catch (RuntimeException ex) {
            // shutting down
        }
    }

    @Override
    public boolean kick(String playerName, String message) {
        return ModOperations.onServer(server, () -> {
            ServerPlayer player = server.getPlayerList().getPlayerByName(playerName);
            if (player == null) {
                return false;
            }
            player.connection.disconnect(ModOperations.text(message, 200));
            return true;
        }, Boolean.FALSE);
    }

    @Override
    public boolean ban(String playerName, String reason, String by) {
        return ModOperations.onServer(server, () -> {
            ServerPlayer online = server.getPlayerList().getPlayerByName(playerName);
            UUID known = online == null ? knownUuid(playerName) : null;
            NameAndId banProfile = online != null ? online.nameAndId()
                    : known != null ? new NameAndId(known, playerName) : NameAndId.createOffline(playerName);
            server.getPlayerList().getBans().add(new UserBanListEntry(banProfile, null, "Dash chat moderation (" + by + ")", null, reason));
            if (online != null) {
                online.connection.disconnect(ModOperations.text("Banned: " + reason, 200));
            }
            return true;
        }, Boolean.FALSE);
    }

    @Override
    public List<String> onlineNames() {
        return ModOperations.onServer(server, () -> {
            List<String> names = new ArrayList<>();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                names.add(player.getName().getString());
            }
            return names;
        }, List.<String>of());
    }

    @Override
    public UUID uuidOf(String playerName) {
        return ModOperations.onServer(server, () -> {
            ServerPlayer online = server.getPlayerList().getPlayerByName(playerName);
            return online != null ? online.getUUID() : knownUuid(playerName);
        }, null);
    }

    /** The uuid the panel's player store saw for a name (null when unknown). */
    private static UUID knownUuid(String playerName) {
        try {
            dash.data.PlayerDataManager players = FabricDash.getPlayerDataManager();
            dash.data.PlayerDataManager.PlayerInfo info = players == null ? null : players.getPlayerInfo(playerName);
            return info == null || info.uuid() == null ? null : UUID.fromString(info.uuid());
        } catch (RuntimeException ex) {
            return null;
        }
    }
}

package dash;

import dash.qol.QolPlatform;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserWhiteListEntry;

/**
 * Mod adapter of the quality-of-life modules (bulk player actions, scheduled announcements). The permissions are the
 * ones the mod panel's single actions need ({@code AdminWebServer.corePermissionForAction}: kick = players.moderate,
 * whitelist = settings.write, chat = console.command); the operations use the same vanilla calls as those actions and run
 * on the server thread (bounded wait). Identical in ForgeDash and FabricDash.
 */
final class ModQolPlatform implements QolPlatform {
    private final MinecraftServer server;

    ModQolPlatform(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public String permissionFor(String action) {
        if (action == null) {
            return null;
        }
        return switch (action) {
            case KICK -> "dash.web.players.moderate";
            case WHITELIST_ADD, WHITELIST_REMOVE -> "dash.web.settings.write";
            case MESSAGE -> "dash.web.console.command";
            default -> null;
        };
    }

    @Override
    public Result kick(String scope, String player, String reason) {
        return ModOperations.onServer(server, () -> {
            ServerPlayer target = server.getPlayerList().getPlayerByName(player);
            if (target == null) {
                return Result.fail("Player is not online.");
            }
            target.connection.disconnect(Component.literal(reason == null || reason.isBlank() ? "Kicked by an admin" : reason));
            return Result.ok("Kicked");
        }, Result.fail("The server did not answer."));
    }

    @Override
    public Result whitelist(String scope, String player, boolean add) {
        return ModOperations.onServer(server, () -> {
            ServerPlayer online = server.getPlayerList().getPlayerByName(player);
            String playerName = player;
            NameAndId profile = online != null ? online.nameAndId() : NameAndId.createOffline(playerName);
            if (add) {
                server.getPlayerList().getWhiteList().add(new UserWhiteListEntry(profile));
            } else {
                server.getPlayerList().getWhiteList().remove(profile);
            }
            return Result.ok(add ? "Added to the whitelist" : "Removed from the whitelist");
        }, Result.fail("The server did not answer."));
    }

    @Override
    public Result message(String scope, String player, String text) {
        return ModOperations.onServer(server, () -> {
            ServerPlayer target = server.getPlayerList().getPlayerByName(player);
            if (target == null) {
                return Result.fail("Player is not online.");
            }
            target.sendSystemMessage(Component.literal("[Staff] " + text));
            return Result.ok("Message sent");
        }, Result.fail("The server did not answer."));
    }

    @Override
    public Result broadcast(String scope, String text) {
        return ModOperations.onServer(server, () -> {
            server.getPlayerList().broadcastSystemMessage(Component.literal(text), false);
            return Result.ok("Sent");
        }, Result.fail("The server did not answer."));
    }
}

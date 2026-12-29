package dash.mixin;

import dash.ModModulePlatform;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.ListPlayersCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;
import java.util.function.Function;

/** Invisible players are missing in /list. */
@Mixin(ListPlayersCommand.class)
public abstract class ModuleListMixin {
    @Redirect(method = "format", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;getPlayers()Ljava/util/List;"))
    private static List<ServerPlayer> dash$list(PlayerList list, CommandSourceStack source, Function<ServerPlayer, Component> name) {
        return ModModulePlatform.seen(list.getPlayers(), source.getEntity());
    }
}

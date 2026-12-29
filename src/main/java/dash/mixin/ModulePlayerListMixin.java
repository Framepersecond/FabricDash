package dash.mixin;

import dash.ModModulePlatform;
import dash.ModuleHook;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Joining, leaving, coming back after a death, and the messages about it. */
@Mixin(PlayerList.class)
public abstract class ModulePlayerListMixin implements ModuleHook {
    @Inject(method = "placeNewPlayer", at = @At("TAIL"))
    private void dash$joined(Connection connection, ServerPlayer player, CommonListenerCookie cookie, CallbackInfo ci) {
        ModModulePlatform.joined(player);
    }

    @Inject(method = "remove", at = @At("HEAD"))
    private void dash$left(ServerPlayer player, CallbackInfo ci) {
        ModModulePlatform.left(player);
    }

    @Inject(method = "respawn", at = @At("RETURN"))
    private void dash$respawned(ServerPlayer player, boolean keep, Entity.RemovalReason reason, CallbackInfoReturnable<ServerPlayer> cir) {
        ModModulePlatform.respawned(cir.getReturnValue());
    }

    @Inject(method = "broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V", at = @At("HEAD"), cancellable = true)
    private void dash$message(Component message, boolean overlay, CallbackInfo ci) {
        if (ModModulePlatform.message(message)) {
            ci.cancel();
        }
    }
}

package dash.mixin;

import dash.ModModulePlatform;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Commands players type. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ModuleTypedMixin {
    @Shadow
    public ServerPlayer player;

    @Inject(method = "performUnsignedChatCommand", at = @At("HEAD"), cancellable = true)
    private void dash$typed(String command, CallbackInfo ci) {
        if (ModModulePlatform.types(player, command)) {
            ci.cancel();
        }
    }

    @Inject(method = "performSignedChatCommand", at = @At("HEAD"), cancellable = true)
    private void dash$typedSigned(CallbackInfo ci, @Local(argsOnly = true) ServerboundChatCommandSignedPacket packet) {
        if (ModModulePlatform.types(player, packet.command())) {
            ci.cancel();
        }
    }
}

package dash.mixin;

import dash.ModModulePlatform;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Invisible players are not counted in the server list. */
@Mixin(MinecraftServer.class)
public abstract class ModuleServerMixin {
    @Inject(method = "buildPlayerStatus", at = @At("RETURN"), cancellable = true)
    private void dash$count(CallbackInfoReturnable<ServerStatus.Players> cir) {
        cir.setReturnValue(ModModulePlatform.count(cir.getReturnValue()));
    }
}

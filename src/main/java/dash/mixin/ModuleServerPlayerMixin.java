package dash.mixin;

import dash.ModModulePlatform;
import dash.ModuleHook;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Invisible players, names in the tab list and deaths. */
@Mixin(ServerPlayer.class)
public abstract class ModuleServerPlayerMixin implements ModuleHook {
    @Inject(method = "broadcastToPlayer", at = @At("HEAD"), cancellable = true)
    private void dash$visible(ServerPlayer viewer, CallbackInfoReturnable<Boolean> cir) {
        if (ModModulePlatform.hidden(((ServerPlayer) (Object) this).getUUID(), viewer.getUUID())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "getTabListDisplayName", at = @At("HEAD"), cancellable = true)
    private void dash$tabName(CallbackInfoReturnable<Component> cir) {
        Component name = ModModulePlatform.tabName(((ServerPlayer) (Object) this).getUUID());
        if (name != null) {
            cir.setReturnValue(name);
        }
    }

    @Inject(method = "die", at = @At("HEAD"))
    private void dash$died(DamageSource source, CallbackInfo ci) {
        ModModulePlatform.died((ServerPlayer) (Object) this);
    }
}

package dash.mixin;

import dash.ModModulePlatform;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Damage to players. */
@Mixin(ServerPlayer.class)
public abstract class ModuleHurtMixin {
    @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void dash$hurt(CallbackInfoReturnable<Boolean> cir, @Local(argsOnly = true) DamageSource source, @Local(argsOnly = true) float amount) {
        if (ModModulePlatform.hurts((ServerPlayer) (Object) this, source, amount)) {
            cir.setReturnValue(false);
        }
    }
}

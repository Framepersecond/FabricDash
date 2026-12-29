package dash.mixin;

import dash.ModModulePlatform;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Monsters do not attack invisible players. */
@Mixin(LivingEntity.class)
public abstract class ModuleLivingMixin {
    @Inject(method = "canBeSeenAsEnemy", at = @At("HEAD"), cancellable = true)
    private void dash$enemy(CallbackInfoReturnable<Boolean> cir) {
        if (ModModulePlatform.vanished(((LivingEntity) (Object) this).getUUID())) {
            cir.setReturnValue(false);
        }
    }
}

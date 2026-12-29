package dash.mixin;

import dash.ModModulePlatform;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hitting, clicking and killing creatures. */
@Mixin(Player.class)
public abstract class ModulePlayerMixin {
    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void dash$attack(Entity entity, CallbackInfo ci) {
        if (ModModulePlatform.attacks((Player) (Object) this, entity)) {
            ci.cancel();
        }
    }

    @Inject(method = "interactOn", at = @At("HEAD"), cancellable = true)
    private void dash$talk(CallbackInfoReturnable<InteractionResult> cir, @Local(argsOnly = true) Entity entity, @Local(argsOnly = true) InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && ModModulePlatform.talks((Player) (Object) this, entity)) {
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }

    @Inject(method = "killedEntity", at = @At("HEAD"))
    private void dash$kill(CallbackInfoReturnable<Boolean> cir, @Local(argsOnly = true) LivingEntity victim) {
        ModModulePlatform.killed((Player) (Object) this, victim);
    }
}

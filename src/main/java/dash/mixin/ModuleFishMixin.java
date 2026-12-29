package dash.mixin;

import dash.ModModulePlatform;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Catching fish. */
@Mixin(FishingHook.class)
public abstract class ModuleFishMixin {
    @Inject(method = "retrieve", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z", ordinal = 0))
    private void dash$fish(ItemStack rod, CallbackInfoReturnable<Integer> cir, @Local ItemEntity caught) {
        ModModulePlatform.item("fish", ((FishingHook) (Object) this).getPlayerOwner(), caught.getItem(), caught.getItem().getCount());
    }
}

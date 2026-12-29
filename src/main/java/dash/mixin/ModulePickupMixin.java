package dash.mixin;

import dash.ModModulePlatform;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Picking up items. */
@Mixin(LivingEntity.class)
public abstract class ModulePickupMixin {
    @Inject(method = "onItemPickup", at = @At("HEAD"))
    private void dash$pickup(ItemEntity item, CallbackInfo ci) {
        ModModulePlatform.item("pickup", (LivingEntity) (Object) this, item.getItem(), item.getItem().getCount());
    }
}

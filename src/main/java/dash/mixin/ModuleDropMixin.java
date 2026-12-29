package dash.mixin;

import dash.ModModulePlatform;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Throwing items away. */
@Mixin(ItemEntity.class)
public abstract class ModuleDropMixin {
    @Inject(method = "setThrower", at = @At("HEAD"))
    private void dash$drop(Entity thrower, CallbackInfo ci) {
        ItemEntity item = (ItemEntity) (Object) this;
        ModModulePlatform.item("drop", thrower, item.getItem(), item.getItem().getCount());
    }
}

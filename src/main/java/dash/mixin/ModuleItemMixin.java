package dash.mixin;

import dash.ModModulePlatform;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Invisible players do not pick up items. */
@Mixin(ItemEntity.class)
public abstract class ModuleItemMixin {
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void dash$pickup(Player player, CallbackInfo ci) {
        if (ModModulePlatform.vanished(player.getUUID())) {
            ci.cancel();
        }
    }
}

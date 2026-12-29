package dash.mixin;

import dash.ModModulePlatform;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Crafting. */
@Mixin(ItemStack.class)
public abstract class ModuleCraftMixin {
    @Inject(method = "onCraftedBy", at = @At("HEAD"))
    private void dash$craft(CallbackInfo ci, @Local(argsOnly = true) Player player, @Local(argsOnly = true) int amount) {
        ModModulePlatform.item("craft", player, (ItemStack) (Object) this, amount);
    }
}

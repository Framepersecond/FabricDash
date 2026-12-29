package dash.mixin;

import dash.ModModulePlatform;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Placing blocks. */
@Mixin(BlockItem.class)
public abstract class ModulePlaceMixin {
    @Inject(method = "placeBlock", at = @At("HEAD"), cancellable = true)
    private void dash$place(BlockPlaceContext context, BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (ModModulePlatform.places(context.getPlayer(), context.getClickedPos(), state)) {
            cir.setReturnValue(false);
        }
    }
}

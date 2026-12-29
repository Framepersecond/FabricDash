package dash.mixin;

import dash.ModModulePlatform;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Eating and drinking. */
@Mixin(ServerPlayer.class)
public abstract class ModuleEatMixin {
    @Inject(method = "completeUsingItem", at = @At("HEAD"))
    private void dash$eat(CallbackInfo ci) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        ModModulePlatform.item("eat", player, player.getUseItem(), 1);
    }
}

package dash.mixin;

import dash.ModModulePlatform;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Finished advancements. */
@Mixin(PlayerAdvancements.class)
public abstract class ModuleAdvancementMixin {
    @Shadow
    private ServerPlayer player;

    @Inject(method = "award", at = @At("RETURN"))
    private void dash$award(AdvancementHolder holder, String criterion, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue() && holder.value().display().isPresent() && ((PlayerAdvancements) (Object) this).getOrStartProgress(holder).isDone()) {
            ModModulePlatform.advanced(player, holder.id().toString(), Advancement.name(holder).getString());
        }
    }
}

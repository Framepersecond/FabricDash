package dash.mixin;

import dash.ModModulePlatform;
import net.minecraft.commands.ServerPlayerSuggestionContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

/** Invisible players are not suggested while typing a command. */
@Mixin(ServerPlayerSuggestionContext.class)
public abstract class ModuleNamesMixin {
    @Inject(method = "onlinePlayerNames", at = @At("RETURN"), cancellable = true)
    private void dash$names(CallbackInfoReturnable<Collection<String>> cir) {
        cir.setReturnValue(ModModulePlatform.seenNames(cir.getReturnValue(), ((ServerPlayerSuggestionContext) (Object) this).entity()));
    }
}

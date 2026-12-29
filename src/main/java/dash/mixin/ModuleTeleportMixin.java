package dash.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dash.ModModulePlatform;
import net.minecraft.server.commands.TeleportCommand;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells modules about /tp, so /back works after it. */
@Mixin(TeleportCommand.class)
public abstract class ModuleTeleportMixin {
    @Inject(method = "performTeleport", at = @At("HEAD"))
    private static void dash$before(CallbackInfo ci, @Local(argsOnly = true) Entity target) {
        ModModulePlatform.teleporting(target);
    }

    @Inject(method = "performTeleport", at = @At("TAIL"))
    private static void dash$after(CallbackInfo ci, @Local(argsOnly = true) Entity target) {
        ModModulePlatform.teleported(target);
    }
}

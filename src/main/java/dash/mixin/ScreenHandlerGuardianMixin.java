package dash.mixin;

import dash.GuardianInventoryTracker;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerMenu.class)
public abstract class ScreenHandlerGuardianMixin {
    @Unique
    private GuardianInventoryTracker.Snapshot dash$guardianBefore;

    @Inject(method = "clicked", at = @At("HEAD"))
    private void dash$guardianBeforeClick(int slotIndex, int button, ContainerInput actionType, Player player,
            CallbackInfo ci) {
        dash$guardianBefore = GuardianInventoryTracker.snapshot((AbstractContainerMenu) (Object) this, player);
    }

    @Inject(method = "clicked", at = @At("TAIL"))
    private void dash$guardianAfterClick(int slotIndex, int button, ContainerInput actionType, Player player,
            CallbackInfo ci) {
        GuardianInventoryTracker.diffAndLog(dash$guardianBefore, (AbstractContainerMenu) (Object) this, player);
        dash$guardianBefore = null;
    }
}

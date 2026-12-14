package dash;

import dash.data.GuardianDataManager;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

public final class GuardianFabricEvents {
    private static boolean registered;

    private GuardianFabricEvents() {
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (!FeatureFlags.enabled("guardian")) return;
            if (!(world instanceof ServerLevel serverWorld) || !(player instanceof ServerPlayer serverPlayer)) {
                return;
            }
            GuardianDataManager manager = FabricDash.getGuardianDataManager();
            if (manager == null) {
                return;
            }
            manager.logBlockActionAsync(
                    serverPlayer.getStringUUID(),
                    serverPlayer.getName().getString(),
                    GuardianDataManager.ACTION_BREAK,
                    worldName(serverWorld),
                    pos.getX(),
                    pos.getY(),
                    pos.getZ(),
                    blockName(state),
                    blockName(state),
                    "dash");
        });

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (!FeatureFlags.enabled("guardian")) return InteractionResult.PASS;
            if (hand != InteractionHand.MAIN_HAND || world.isClientSide() || !(world instanceof ServerLevel serverWorld)
                    || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }
            GuardianDataManager manager = FabricDash.getGuardianDataManager();
            if (manager == null) {
                return InteractionResult.PASS;
            }
            BlockPos clicked = hitResult.getBlockPos();
            BlockPos adjacent = clicked.relative(hitResult.getDirection());
            BlockState beforeClicked = world.getBlockState(clicked);
            BlockState beforeAdjacent = world.getBlockState(adjacent);
            serverWorld.getServer().execute(() -> {
                logPlacementIfChanged(manager, serverPlayer, serverWorld, clicked, beforeClicked);
                logPlacementIfChanged(manager, serverPlayer, serverWorld, adjacent, beforeAdjacent);
            });
            return InteractionResult.PASS;
        });
    }

    private static void logPlacementIfChanged(GuardianDataManager manager, ServerPlayer player, ServerLevel world,
            BlockPos pos, BlockState before) {
        BlockState after = world.getBlockState(pos);
        if (after == null || after.isAir() || after.equals(before)) {
            return;
        }
        manager.logBlockActionAsync(
                player.getStringUUID(),
                player.getName().getString(),
                GuardianDataManager.ACTION_PLACE,
                worldName(world),
                pos.getX(),
                pos.getY(),
                pos.getZ(),
                blockName(after),
                before == null || before.isAir() ? null : blockName(before),
                "dash");
    }

    static String worldName(Level world) {
        return world.dimension().identifier().toString();
    }

    static String blockName(BlockState state) {
        return state == null ? "" : BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }
}

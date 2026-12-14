package dash;

import dash.data.GuardianDataManager;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Inventory;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

public final class GuardianInventoryTracker {
    private GuardianInventoryTracker() {
    }

    public static Snapshot snapshot(AbstractContainerMenu handler, Player player) {
        if (!(player instanceof ServerPlayer)) {
            return Snapshot.empty();
        }
        Target target = null;
        Map<String, Integer> counts = new HashMap<>();
        Map<Container, Boolean> seenInventories = new IdentityHashMap<>();
        for (Slot slot : handler.slots) {
            Container inventory = slot.container;
            if (inventory == null || inventory instanceof Inventory) {
                continue;
            }
            Target resolved = resolveTarget(inventory);
            if (resolved == null) {
                continue;
            }
            if (target == null) {
                target = resolved;
            }
            if (seenInventories.put(inventory, Boolean.TRUE) != null) {
                continue;
            }
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                add(counts, inventory.getItem(i));
            }
        }
        return target == null ? Snapshot.empty() : new Snapshot(target, counts);
    }

    public static void diffAndLog(Snapshot before, AbstractContainerMenu handler, Player player) {
        if (!FeatureFlags.enabled("guardian")) return;
        if (before == null || before.target == null || !(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        GuardianDataManager manager = FabricDash.getGuardianDataManager();
        if (manager == null) {
            return;
        }
        Snapshot after = snapshot(handler, player);
        if (after.target == null) {
            return;
        }
        Map<String, Integer> merged = new HashMap<>(before.counts);
        after.counts.forEach((key, value) -> merged.putIfAbsent(key, 0));
        for (String material : merged.keySet()) {
            int beforeCount = before.counts.getOrDefault(material, 0);
            int afterCount = after.counts.getOrDefault(material, 0);
            int delta = afterCount - beforeCount;
            if (delta > 0) {
                log(manager, serverPlayer, before.target, GuardianDataManager.CONTAINER_ACTION_ADD, material, delta);
            } else if (delta < 0) {
                log(manager, serverPlayer, before.target, GuardianDataManager.CONTAINER_ACTION_REMOVE, material, -delta);
            }
        }
    }

    private static void log(GuardianDataManager manager, ServerPlayer player, Target target, int action,
            String material, int amount) {
        manager.logContainerActionAsync(
                player.getStringUUID(),
                player.getName().getString(),
                action,
                target.world,
                target.x,
                target.y,
                target.z,
                material,
                amount,
                "dash");
    }

    private static void add(Map<String, Integer> counts, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        String key = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        counts.merge(key, stack.getCount(), Integer::sum);
    }

    private static Target resolveTarget(Container inventory) {
        if (inventory instanceof BlockEntity blockEntity) {
            return targetFromBlockEntity(blockEntity);
        }
        if (inventory instanceof CompoundContainer) {
            Target best = null;
            for (Field field : inventory.getClass().getDeclaredFields()) {
                if (!Container.class.isAssignableFrom(field.getType())) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    Object value = field.get(inventory);
                    if (value instanceof Container nested) {
                        Target nestedTarget = resolveTarget(nested);
                        best = chooseFirst(best, nestedTarget);
                    }
                } catch (Exception ignored) {
                }
            }
            return best;
        }
        return null;
    }

    private static Target targetFromBlockEntity(BlockEntity blockEntity) {
        Level world = blockEntity.getLevel();
        if (world == null) {
            return null;
        }
        var pos = blockEntity.getBlockPos();
        return new Target(GuardianFabricEvents.worldName(world), pos.getX(), pos.getY(), pos.getZ());
    }

    private static Target chooseFirst(Target current, Target candidate) {
        if (candidate == null) return current;
        if (current == null) return candidate;
        if (candidate.x < current.x || (candidate.x == current.x && candidate.z < current.z)) {
            return candidate;
        }
        return current;
    }

    public record Snapshot(Target target, Map<String, Integer> counts) {
        static Snapshot empty() {
            return new Snapshot(null, Map.of());
        }
    }

    public record Target(String world, int x, int y, int z) {
    }
}

package dash;

import dash.playeredit.EntityTraits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Shearable;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerDataHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Reads the {@link EntityTraits} of one entity with the game's own classes; the same file serves NeoForge and Fabric. Runs on
 * the server thread for every entity of a scan, so it only looks at fields and never saves an entity to data.
 */
final class ModEntityTraits {
    /** Width of a slime of size 1. */
    private static final double SLIME_WIDTH = .52;
    /** Age an item entity has that never despawns. */
    private static final int ENDLESS = -32768;

    private ModEntityTraits() {
    }

    static EntityTraits of(Entity e, String type) {
        try {
            return read(e, type);
        } catch (RuntimeException | LinkageError ex) {
            return EntityTraits.NONE;
        }
    }

    private static EntityTraits read(Entity e, String type) {
        int f = 0;
        String variant = "";
        String item = "";
        int amount = 0;
        int size = 0;
        if (e.hasCustomName()) {
            f |= EntityTraits.NAMED;
        }
        if (e.isPassenger()) {
            f |= EntityTraits.RIDDEN;
        }
        for (Entity p : e.getPassengers()) {
            f |= EntityTraits.RIDDEN;
            if (p instanceof Player) {
                f |= EntityTraits.PLAYER_ABOARD;
            }
        }
        if (e instanceof Leashable l && l.isLeashed()) {
            f |= EntityTraits.LEASHED;
        }
        if (e instanceof LivingEntity le) {
            f |= living(le, type);
            variant = variant(e, type);
            if (type.equals("minecraft:slime") || type.equals("minecraft:magma_cube")) {
                size = Math.max(1, (int) Math.round(e.getBbWidth() / SLIME_WIDTH));
            } else if (e instanceof Phantom p) {
                size = p.getPhantomSize();
            }
        } else if (e instanceof ItemEntity i) {
            ItemStack stack = i.getItem();
            item = id(stack);
            amount = stack.getCount();
            if (!stack.getComponentsPatch().isEmpty() || stack.isDamageableItem() || i.getAge() == ENDLESS) {
                f |= EntityTraits.SPECIAL_ITEM;
            }
        } else if (e instanceof ExperienceOrb orb) {
            amount = orb.getValue();
        } else if (type.equals("minecraft:arrow") || type.equals("minecraft:spectral_arrow") || type.equals("minecraft:trident")) {
            // whether it is in the ground is not public; an arrow that did not move during a whole tick is
            f |= e.tickCount > 5 && e.getX() == e.xo && e.getY() == e.yo && e.getZ() == e.zo ? EntityTraits.STUCK : 0;
        } else if (e instanceof ItemFrame frame) {
            item = frame.getItem().isEmpty() ? "" : id(frame.getItem());
        } else if (type.endsWith("minecart")) {
            BlockPos at = e.blockPosition();
            f |= rail(e, at) || rail(e, at.below()) ? EntityTraits.ON_RAIL : 0;
        } else if (e instanceof FallingBlockEntity b) {
            item = String.valueOf(BuiltInRegistries.BLOCK.getKey(b.getBlockState().getBlock()));
        } else if (e instanceof ItemSupplier t) {
            item = id(t.getItem());
        }
        return new EntityTraits(f, variant, item, amount, size);
    }

    private static int living(LivingEntity e, String type) {
        int f = 0;
        if (e.isBaby()) {
            f |= EntityTraits.BABY;
        }
        if ((e instanceof TamableAnimal t && t.isTame()) || (e instanceof AbstractHorse h && h.isTamed())) {
            f |= EntityTraits.TAMED;
        }
        if (e instanceof Mob m) {
            if (m.isPersistenceRequired()) {
                f |= EntityTraits.PERSISTENT;
            }
            if (m.isNoAi()) {
                f |= EntityTraits.PLACED;
            }
        }
        if (e.isInvulnerable() || (e instanceof IronGolem g && g.isPlayerCreated())) {
            f |= EntityTraits.PLACED;
        }
        if (type.equals("minecraft:wandering_trader") || (e instanceof Villager v && trades(v))) {
            f |= EntityTraits.TRADES;
        }
        if (type.equals("minecraft:sheep") && e instanceof Shearable s && !e.isBaby() && e.isAlive() && !s.readyForShearing()) {
            f |= EntityTraits.SHEARED;
        }
        return f;
    }

    /** A job or experience is enough; asking for the offers would create them. */
    private static boolean trades(Villager v) {
        if (v.getVillagerXp() > 0) {
            return true;
        }
        String p = profession(v);
        return !p.isEmpty() && !p.equals("none") && !p.equals("nitwit");
    }

    private static String profession(VillagerDataHolder v) {
        String id = String.valueOf(BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()));
        return id.substring(id.indexOf(':') + 1);
    }

    /** The names the page knows its models by; the game calls a few parrots and rabbits differently. */
    private static String variant(Entity e, String type) {
        if (e instanceof VillagerDataHolder v) {
            return profession(v);
        }
        String s = ModEntityVariants.of(e, type);
        return switch (s) {
            case "red_blue" -> "red";
            case "yellow_blue" -> "cyan";
            case "white_splotched" -> "black_and_white";
            case "salt" -> "salt_and_pepper";
            case "evil" -> "the_killer_bunny";
            default -> s;
        };
    }

    private static boolean rail(Entity e, BlockPos at) {
        BlockState s = e.level().getBlockState(at);
        return s.is(BlockTags.RAILS);
    }

    private static String id(ItemStack stack) {
        return String.valueOf(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }
}

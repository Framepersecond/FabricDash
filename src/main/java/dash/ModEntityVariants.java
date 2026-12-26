package dash;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The variant of an entity (wool colour, coat, breed) as a short id, read from the entity's data components. Targets before
 * 1.21.5 have no components on entities: the build takes this class from {@code src/legacy1214} for them.
 */
final class ModEntityVariants {
    private static final List<DataComponentType<?>> VARIANTS = List.of(DataComponents.SHEEP_COLOR, DataComponents.CAT_VARIANT, DataComponents.WOLF_VARIANT, DataComponents.COW_VARIANT,
            DataComponents.PIG_VARIANT, DataComponents.CHICKEN_VARIANT, DataComponents.FROG_VARIANT, DataComponents.AXOLOTL_VARIANT, DataComponents.FOX_VARIANT, DataComponents.HORSE_VARIANT,
            DataComponents.LLAMA_VARIANT, DataComponents.PARROT_VARIANT, DataComponents.RABBIT_VARIANT, DataComponents.MOOSHROOM_VARIANT, DataComponents.SALMON_SIZE,
            DataComponents.SHULKER_COLOR, DataComponents.TROPICAL_FISH_BASE_COLOR);
    private static final Pattern KEY = Pattern.compile("/ [a-z0-9_.-]+:([a-z0-9_./-]+)]");

    /** Which component a type has; found out once per type. */
    private static final Map<String, Optional<DataComponentType<?>>> BY_TYPE = new ConcurrentHashMap<>();

    private ModEntityVariants() {
    }

    static String of(Entity e, String type) {
        DataComponentType<?> c = BY_TYPE.computeIfAbsent(type, k -> {
            for (DataComponentType<?> v : VARIANTS) {
                if (e.get(v) != null) {
                    return Optional.of(v);
                }
            }
            return Optional.empty();
        }).orElse(null);
        return c == null ? "" : name(e.get(c));
    }

    private static String name(Object value) {
        if (value instanceof StringRepresentable s) {
            return s.getSerializedName();
        }
        if (value instanceof Holder<?> h) {
            String id = h.getRegisteredName();
            return id.substring(id.indexOf(':') + 1);
        }
        // a reference that is not resolved yet only shows its key in the text form
        Matcher m = KEY.matcher(String.valueOf(value));
        return m.find() ? m.group(1) : "";
    }
}

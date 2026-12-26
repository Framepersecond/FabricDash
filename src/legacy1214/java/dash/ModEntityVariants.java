package dash;

import net.minecraft.core.Holder;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.VariantHolder;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.TropicalFish;

import java.util.Optional;

/** The variant of an entity as a short id, for the targets before 1.21.5 (see the class of the same name in {@code src/main}). */
final class ModEntityVariants {
    private ModEntityVariants() {
    }

    static String of(Entity e, String type) {
        if (e instanceof Sheep s) {
            return s.getColor().getSerializedName();
        }
        if (e instanceof TropicalFish f) {
            return f.getBaseColor().getSerializedName();
        }
        return e instanceof VariantHolder<?> v ? name(v.getVariant()) : "";
    }

    private static String name(Object value) {
        if (value instanceof Optional<?> o) {
            return o.isEmpty() ? "" : name(o.get());
        }
        if (value instanceof StringRepresentable s) {
            return s.getSerializedName();
        }
        if (value instanceof Holder<?> h) {
            String id = h.getRegisteredName();
            return id.substring(id.indexOf(':') + 1);
        }
        return "";
    }
}

package dash;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dash.playeredit.EntityRules;
import dash.playeredit.AttributeCatalog;
import dash.playeredit.ItemCatalog;
import dash.playeredit.ItemDraft;
import dash.playeredit.PlayerEditPlatform;
import dash.playeredit.PlayerEditRules;
import dash.playeredit.RichText;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mod adapter of the player editing and entity modules. Items are parsed with the game's own item argument parser (the
 * /give syntax, registry access of the running server); slots, stats and attributes are changed through the vanilla API,
 * never through commands; attribute limits come from the game's RangedAttribute. Everything runs on the server thread
 * (bounded wait). Identical in ForgeDash and FabricDash.
 *
 * <p>Honest limit: teleporting a player to an entity works inside the player's current dimension only (the cross-dimension
 * teleport signature differs between the supported game versions).
 */
final class ModPlayerEditPlatform implements PlayerEditPlatform {
    private final MinecraftServer server;

    ModPlayerEditPlatform(MinecraftServer server) {
        this.server = server;
    }

    private ServerPlayer player(String name) {
        return server.getPlayerList().getPlayerByName(name);
    }

    // ------------------------------------------------------------------ items

    @Override
    public ItemView item(String player, String slot) {
        PlayerEditRules.Slot s = PlayerEditRules.parseSlot(slot);
        if (s == null) {
            return null;
        }
        return ModOperations.onServer(server, () -> {
            ServerPlayer p = player(player);
            return p == null ? null : view(s.id(), get(p, s));
        }, null);
    }

    @Override
    public Change setSlot(String player, String slot, String spec, int amount) {
        PlayerEditRules.Slot s = PlayerEditRules.parseSlot(slot);
        if (s == null) {
            return Change.fail("Unknown slot.");
        }
        return ModOperations.onServer(server, () -> {
            ServerPlayer p = player(player);
            if (p == null) {
                return Change.fail("Player is not online.");
            }
            ItemStack old = get(p, s);
            String before = summary(old);
            if (spec == null) {
                put(p, s, ItemStack.EMPTY);
                return Change.ok("Slot cleared.", before, "empty");
            }
            if (spec.isEmpty()) {
                if (old == null || old.isEmpty()) {
                    return Change.fail("The slot is empty.");
                }
                String problem = PlayerEditRules.slotAmountProblem(amount, old.getMaxStackSize());
                if (problem != null) {
                    return Change.fail(problem);
                }
                ItemStack changed = old.copy();
                changed.setCount(amount);
                put(p, s, changed);
                return Change.ok("Amount changed.", before, summary(changed));
            }
            ItemStack created;
            try {
                created = parse(spec);
            } catch (IllegalArgumentException ex) {
                return Change.fail(ex.getMessage());
            }
            String problem = PlayerEditRules.slotAmountProblem(amount, created.getMaxStackSize());
            if (problem != null) {
                return Change.fail(problem);
            }
            created.setCount(amount);
            put(p, s, created);
            return Change.ok("Item set.", before, summary(created));
        }, Change.fail("The server did not answer."));
    }

    @Override
    public GiveResult give(String player, boolean enderChest, String spec, int amount, boolean dropRest) {
        String amountProblem = PlayerEditRules.giveAmountProblem(amount);
        if (amountProblem != null) {
            return GiveResult.fail(amountProblem);
        }
        return ModOperations.onServer(server, () -> {
            ServerPlayer p = player(player);
            if (p == null) {
                return GiveResult.fail("Player is not online.");
            }
            ItemStack template;
            try {
                template = parse(spec);
            } catch (IllegalArgumentException ex) {
                return GiveResult.fail(ex.getMessage());
            }
            int left = 0;
            int dropped = 0;
            for (int size : PlayerEditRules.splitStacks(amount, template.getMaxStackSize())) {
                ItemStack stack = template.copy();
                stack.setCount(size);
                ItemStack rest;
                if (enderChest) {
                    rest = p.getEnderChestInventory().addItem(stack);
                } else {
                    p.getInventory().add(stack);
                    rest = stack;
                }
                if (rest == null || rest.isEmpty()) {
                    continue;
                }
                int n = rest.getCount();
                left += n;
                if (dropRest && !enderChest) {
                    net.minecraft.world.entity.item.ItemEntity drop = new net.minecraft.world.entity.item.ItemEntity(p.level(), p.getX(), p.getY(), p.getZ(), rest.copy());
                    drop.setPickUpDelay(40);
                    p.level().addFreshEntity(drop);
                    dropped += n;
                }
            }
            int notGiven = left - dropped;
            int given = amount - left;
            return new GiveResult(given > 0 || dropped > 0, PlayerEditRules.giveMessage(given, dropped, notGiven, enderChest), itemId(template), given, dropped, notGiven);
        }, GiveResult.fail("The server did not answer."));
    }

    /** The game's own /give parser with the registries of the running server; amount 1, air refused. */
    private ItemStack parse(String spec) {
        try {
            CommandBuildContext context = CommandBuildContext.simple(server.registryAccess(), server.getWorldData().enabledFeatures());
            StringReader reader = new StringReader(spec);
            ItemInput input = ItemArgument.item(context).parse(reader);
            if (reader.canRead()) {
                throw new IllegalArgumentException("The game refused the item: unexpected text after the item.");
            }
            ItemStack stack = create(input);
            if (stack.isEmpty()) {
                throw new IllegalArgumentException("Unknown item.");
            }
            return stack;
        } catch (CommandSyntaxException ex) {
            String m = PlayerEditRules.plain(ex.getMessage(), 300);
            throw new IllegalArgumentException(m.isEmpty() ? "Unknown item." : "The game refused the item: " + m);
        } catch (RuntimeException ex) {
            if (ex instanceof IllegalArgumentException) {
                throw ex;
            }
            throw new IllegalArgumentException("Unknown item.");
        }
    }

    /** {@code createItemStack(1)} (26.x) or {@code createItemStack(1, false)} (1.21.x): the signature differs between versions. */
    private static ItemStack create(ItemInput input) throws CommandSyntaxException {
        for (java.lang.reflect.Method m : input.getClass().getMethods()) {
            if (!m.getName().equals("createItemStack")) {
                continue;
            }
            try {
                Object made = m.getParameterCount() == 1 ? m.invoke(input, 1) : m.getParameterCount() == 2 ? m.invoke(input, 1, false) : null;
                if (made instanceof ItemStack stack) {
                    return stack;
                }
            } catch (java.lang.reflect.InvocationTargetException ex) {
                if (ex.getCause() instanceof CommandSyntaxException cse) {
                    throw cse;
                }
                throw new IllegalArgumentException("Unknown item.");
            } catch (ReflectiveOperationException ex) {
                throw new IllegalArgumentException("Unknown item.");
            }
        }
        throw new IllegalArgumentException("Unknown item.");
    }

    private static ItemStack get(ServerPlayer p, PlayerEditRules.Slot s) {
        return switch (s.area()) {
            case INVENTORY -> p.getInventory().getItem(s.index());
            case ENDER -> p.getEnderChestInventory().getItem(s.index());
            case OFFHAND -> p.getItemBySlot(EquipmentSlot.OFFHAND);
            case ARMOR -> p.getItemBySlot(armor(s.armorPart()));
        };
    }

    private static void put(ServerPlayer p, PlayerEditRules.Slot s, ItemStack item) {
        switch (s.area()) {
            case INVENTORY -> p.getInventory().setItem(s.index(), item);
            case ENDER -> p.getEnderChestInventory().setItem(s.index(), item);
            case OFFHAND -> p.setItemSlot(EquipmentSlot.OFFHAND, item);
            case ARMOR -> p.setItemSlot(armor(s.armorPart()), item);
        }
    }

    private static EquipmentSlot armor(String part) {
        return switch (part) {
            case "head" -> EquipmentSlot.HEAD;
            case "chest" -> EquipmentSlot.CHEST;
            case "legs" -> EquipmentSlot.LEGS;
            default -> EquipmentSlot.FEET;
        };
    }

    private static String itemId(ItemStack stack) {
        return String.valueOf(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    private static String summary(ItemStack stack) {
        return stack == null || stack.isEmpty() ? "empty" : itemId(stack) + " x" + stack.getCount();
    }

    private static String text(Component c, int max) {
        return c == null ? "" : PlayerEditRules.plain(c.getString(), max);
    }

    private static ItemView view(String slot, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return ItemView.empty(slot);
        }
        String id = itemId(stack);
        String customName = "";
        List<String> lore = new ArrayList<>();
        List<String> enchantments = new ArrayList<>();
        List<String> components = new ArrayList<>();
        List<RichText.Run> nameRuns = new ArrayList<>();
        List<List<RichText.Run>> loreRuns = new ArrayList<>();
        List<EnchantView> enchants = new ArrayList<>();
        boolean unbreakable = false;
        try {
            customName = text(stack.get(DataComponents.CUSTOM_NAME), 200);
            nameRuns = runsOf(stack.get(DataComponents.CUSTOM_NAME));
            ItemLore itemLore = stack.get(DataComponents.LORE);
            if (itemLore != null) {
                for (Component line : itemLore.lines()) {
                    if (lore.size() >= 64) {
                        break;
                    }
                    lore.add(text(line, 300));
                    loreRuns.add(runsOf(line));
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            // name and lore are optional
        }
        try {
            var ench = stack.get(DataComponents.ENCHANTMENTS);
            if (ench != null) {
                for (var e : ench.entrySet()) {
                    enchantments.add(e.getKey().getRegisteredName() + " " + e.getIntValue());
                    enchants.add(new EnchantView(e.getKey().getRegisteredName(), enchantLabel(e.getKey().value().description(), e.getKey().getRegisteredName()), e.getIntValue()));
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            // enchantments are optional
        }
        try {
            unbreakable = stack.has(DataComponents.UNBREAKABLE);
        } catch (RuntimeException | LinkageError ignored) {
            // optional
        }
        try {
            String patch = String.valueOf(stack.getComponentsPatch()).trim();
            if (patch.startsWith("{") && patch.endsWith("}")) {
                patch = patch.substring(1, patch.length() - 1);
            }
            components.addAll(PlayerEditRules.splitComponents(patch));
        } catch (RuntimeException | LinkageError ignored) {
            // components are optional
        }
        return new ItemView(slot, false, id, translate(stack.getItem().getDescriptionId(), id), customName, lore, stack.getCount(), stack.getMaxStackSize(),
                enchantments, stack.getDamageValue(), stack.getMaxDamage(), components, nameRuns, loreRuns, enchants, unbreakable);
    }

    // ------------------------------------------------------------------ inventory page: snapshot, registry, item builder

    @Override
    public Snapshot snapshot(String player, boolean enderChest) {
        return ModOperations.onServer(server, () -> {
            ServerPlayer p = player(player);
            if (p == null) {
                return null;
            }
            List<ItemView> slots = new ArrayList<>();
            if (enderChest) {
                for (int i = 0; i < PlayerEditRules.ENDER_SLOTS; i++) {
                    slots.add(view("ender." + i, p.getEnderChestInventory().getItem(i)));
                }
            } else {
                for (int i = 0; i < PlayerEditRules.INVENTORY_SLOTS; i++) {
                    slots.add(view("inv." + i, p.getInventory().getItem(i)));
                }
                for (String part : new String[] {"head", "chest", "legs", "feet"}) {
                    slots.add(view("armor." + part, p.getItemBySlot(armor(part))));
                }
                slots.add(view("offhand", p.getItemBySlot(EquipmentSlot.OFFHAND)));
            }
            String world = p.level() instanceof ServerLevel level ? levelName(level) : "world";
            return new Snapshot(p.getName().getString(), p.getUUID().toString(), world, slots);
        }, null);
    }

    @Override
    public String gameVersion() {
        try {
            String v = server.getServerVersion();
            return v == null ? "" : v;
        } catch (RuntimeException | LinkageError ex) {
            return "";
        }
    }

    /** The game's English text for a translation key, else the readable id. */
    private static String translate(String key, String id) {
        try {
            String text = Component.translatable(key).getString().trim();
            if (!text.isEmpty() && !text.equals(key)) {
                return PlayerEditRules.plain(text, 80);
            }
        } catch (RuntimeException | LinkageError ignored) {
            // fall through to the id
        }
        return PlayerEditRules.prettyName(id);
    }

    @Override
    public List<ItemCatalog.ItemInfo> itemCatalog() {
        return ModOperations.onServer(server, () -> {
            List<ItemCatalog.ItemInfo> out = new ArrayList<>();
            for (Item item : BuiltInRegistries.ITEM) {
                try {
                    String id = String.valueOf(BuiltInRegistries.ITEM.getKey(item));
                    if (item == Items.AIR || id.equals("minecraft:air")) {
                        continue;
                    }
                    ItemStack sample = new ItemStack(item);
                    out.add(new ItemCatalog.ItemInfo(id, translate(item.getDescriptionId(), id), Math.max(1, sample.getMaxStackSize()),
                            item instanceof net.minecraft.world.item.BlockItem, sample.has(DataComponents.FOOD), Math.max(0, sample.getMaxDamage())));
                } catch (RuntimeException | LinkageError ignored) {
                    // an entry the game cannot describe is left out
                }
            }
            return out;
        }, List.of());
    }

    @Override
    public List<ItemCatalog.EnchantInfo> enchantmentCatalog() {
        return ModOperations.onServer(server, () -> {
            List<ItemCatalog.EnchantInfo> out = new ArrayList<>();
            try {
                server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements().forEach(holder -> {
                    try {
                        String id = holder.getRegisteredName();
                        out.add(new ItemCatalog.EnchantInfo(id, enchantLabel(holder.value().description(), id), holder.value().getMaxLevel()));
                    } catch (RuntimeException | LinkageError ignored) {
                        // an entry the game cannot describe is left out
                    }
                });
            } catch (RuntimeException | LinkageError ignored) {
                // no enchantment registry: the picker offers none
            }
            return out;
        }, List.of());
    }

    private static String enchantLabel(Component description, String id) {
        String text = description == null ? "" : description.getString().trim();
        return text.isEmpty() ? PlayerEditRules.prettyName(id) : PlayerEditRules.plain(text, 80);
    }

    // ---- SNBT of the structured fields; the game's own item parser then builds and checks the stack

    private static String snbtText(String text) {
        StringBuilder b = new StringBuilder(text.length() + 2).append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"' || c == '\\') {
                b.append('\\');
            }
            b.append(c);
        }
        return b.append('"').toString();
    }

    private static String snbtRuns(List<RichText.Run> runs) {
        StringBuilder b = new StringBuilder("{text:\"\"");
        if (!runs.isEmpty()) {
            b.append(",extra:[");
            boolean first = true;
            for (RichText.Run r : runs) {
                if (!first) {
                    b.append(',');
                }
                first = false;
                b.append("{text:").append(snbtText(r.text()));
                if (!r.color().isEmpty()) {
                    b.append(",color:").append(snbtText(r.color()));
                }
                if (r.bold()) {
                    b.append(",bold:1b");
                }
                if (r.italic() != null) {
                    b.append(",italic:").append(r.italic() ? "1b" : "0b");
                }
                if (r.underlined()) {
                    b.append(",underlined:1b");
                }
                if (r.strikethrough()) {
                    b.append(",strikethrough:1b");
                }
                if (r.obfuscated()) {
                    b.append(",obfuscated:1b");
                }
                b.append('}');
            }
            b.append(']');
        }
        return b.append('}').toString();
    }

    /** The /give text of a draft: its item text with name, lore, enchantments, unbreakable and stack size added as components. */
    static String compose(ItemDraft d) {
        List<String> parts = new ArrayList<>();
        if (!d.name().isEmpty()) {
            parts.add("custom_name=" + snbtRuns(d.nameRuns()));
        }
        if (!d.lore().isEmpty()) {
            StringBuilder lines = new StringBuilder("lore=[");
            boolean first = true;
            for (List<RichText.Run> line : d.loreRuns()) {
                if (!first) {
                    lines.append(',');
                }
                first = false;
                lines.append(snbtRuns(line));
            }
            parts.add(lines.append(']').toString());
        }
        if (!d.enchants().isEmpty()) {
            StringBuilder e = new StringBuilder("enchantments={");
            boolean first = true;
            for (java.util.Map.Entry<String, Integer> en : d.enchants().entrySet()) {
                if (!first) {
                    e.append(',');
                }
                first = false;
                e.append(snbtText(en.getKey())).append(':').append(en.getValue());
            }
            parts.add(e.append('}').toString());
        }
        if (d.unbreakable()) {
            parts.add("unbreakable={}");
        }
        if (d.stackSize() != null) {
            parts.add("max_stack_size=" + d.stackSize());
        }
        String spec = d.spec();
        if (parts.isEmpty()) {
            return spec;
        }
        String extra = String.join(",", parts);
        int open = spec.indexOf('[');
        if (open < 0) {
            return spec + "[" + extra + "]";
        }
        int close = spec.lastIndexOf(']');
        if (close < open) {
            throw new IllegalArgumentException("The game refused the item: the item text has an opening [ but no closing ].");
        }
        String head = spec.substring(0, close).stripTrailing();
        return head + (head.endsWith("[") ? "" : ",") + extra + spec.substring(close);
    }

    private ItemStack build(ItemDraft draft) {
        ItemStack stack = parse(draft.isPlain() ? draft.spec() : compose(draft));
        if (draft.stackSize() != null && stack.getMaxStackSize() != draft.stackSize()) {
            throw new IllegalArgumentException("The game refused the item: this item cannot have a different stack size.");
        }
        return stack;
    }

    @Override
    public Preview preview(String player, boolean enderChest, ItemDraft draft) {
        return ModOperations.onServer(server, () -> {
            ItemStack stack;
            try {
                stack = build(draft);
            } catch (IllegalArgumentException ex) {
                return Preview.fail(ex.getMessage());
            }
            ItemView view = view("preview", stack);
            int capacity = -1;
            if (!player.isEmpty()) {
                ServerPlayer p = player(player);
                if (p != null) {
                    capacity = enderChest ? capacity(p.getEnderChestInventory(), PlayerEditRules.ENDER_SLOTS, stack)
                            : capacity(p.getInventory(), PlayerEditRules.INVENTORY_SLOTS, stack);
                }
            }
            return new Preview(true, "", view.id(), view.name(), stack.getMaxStackSize(), stack.getMaxDamage() > 0, view.nameRuns(),
                    view.loreRuns(), view.enchants(), view.components(), capacity);
        }, Preview.fail("The server did not answer."));
    }

    /** How many of {@code template} fit: empty slots hold a full stack, matching partial stacks hold what is left. */
    private static int capacity(net.minecraft.world.Container inventory, int slots, ItemStack template) {
        int max = Math.max(1, template.getMaxStackSize());
        long total = 0;
        for (int i = 0; i < slots; i++) {
            ItemStack s = inventory.getItem(i);
            if (s == null || s.isEmpty()) {
                total += max;
            } else if (ItemStack.isSameItemSameComponents(s, template) && s.getCount() < max) {
                total += max - s.getCount();
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    @Override
    public GiveResult give(String player, boolean enderChest, ItemDraft draft, int amount, boolean dropRest) {
        String amountProblem = PlayerEditRules.giveAmountProblem(amount);
        if (amountProblem != null) {
            return GiveResult.fail(amountProblem);
        }
        return ModOperations.onServer(server, () -> {
            ServerPlayer p = player(player);
            if (p == null) {
                return GiveResult.fail("Player is not online.");
            }
            ItemStack template;
            try {
                template = build(draft);
            } catch (IllegalArgumentException ex) {
                return GiveResult.fail(ex.getMessage());
            }
            return giveStacks(p, enderChest, template, amount, dropRest);
        }, GiveResult.fail("The server did not answer."));
    }

    /** Hands out {@code amount} of {@code template} in stacks of its own maximum; the rest is dropped or reported. */
    private static GiveResult giveStacks(ServerPlayer p, boolean enderChest, ItemStack template, int amount, boolean dropRest) {
        int left = 0;
        int dropped = 0;
        for (int size : PlayerEditRules.splitStacks(amount, template.getMaxStackSize())) {
            ItemStack stack = template.copy();
            stack.setCount(size);
            ItemStack rest;
            if (enderChest) {
                rest = p.getEnderChestInventory().addItem(stack);
            } else {
                p.getInventory().add(stack);
                rest = stack;
            }
            if (rest == null || rest.isEmpty()) {
                continue;
            }
            int n = rest.getCount();
            left += n;
            if (dropRest && !enderChest) {
                net.minecraft.world.entity.item.ItemEntity drop = new net.minecraft.world.entity.item.ItemEntity(p.level(), p.getX(), p.getY(), p.getZ(), rest.copy());
                drop.setPickUpDelay(40);
                p.level().addFreshEntity(drop);
                dropped += n;
            }
        }
        int notGiven = left - dropped;
        int given = amount - left;
        return new GiveResult(given > 0 || dropped > 0, PlayerEditRules.giveMessage(given, dropped, notGiven, enderChest), itemId(template), given, dropped, notGiven);
    }

    @Override
    public Change setSlot(String player, String slot, ItemDraft draft, int amount) {
        PlayerEditRules.Slot s = PlayerEditRules.parseSlot(slot);
        if (s == null) {
            return Change.fail("Unknown slot.");
        }
        return ModOperations.onServer(server, () -> {
            ServerPlayer p = player(player);
            if (p == null) {
                return Change.fail("Player is not online.");
            }
            ItemStack created;
            try {
                created = build(draft);
            } catch (IllegalArgumentException ex) {
                return Change.fail(ex.getMessage());
            }
            String problem = PlayerEditRules.slotAmountProblem(amount, created.getMaxStackSize());
            if (problem != null) {
                return Change.fail(problem);
            }
            String before = summary(get(p, s));
            created.setCount(amount);
            put(p, s, created);
            return Change.ok("Item set.", before, summary(created));
        }, Change.fail("The server did not answer."));
    }

    @Override
    public Change swapSlots(String player, String slotA, String slotB) {
        PlayerEditRules.Slot a = PlayerEditRules.parseSlot(slotA);
        PlayerEditRules.Slot b = PlayerEditRules.parseSlot(slotB);
        if (a == null || b == null) {
            return Change.fail("Unknown slot.");
        }
        return ModOperations.onServer(server, () -> {
            ServerPlayer p = player(player);
            if (p == null) {
                return Change.fail("Player is not online.");
            }
            ItemStack first = get(p, a).copy();
            ItemStack second = get(p, b).copy();
            String before = a.id() + "=" + summary(first) + "," + b.id() + "=" + summary(second);
            put(p, a, second);
            put(p, b, first);
            return Change.ok("Slots swapped.", before, a.id() + "=" + summary(get(p, a)) + "," + b.id() + "=" + summary(get(p, b)));
        }, Change.fail("The server did not answer."));
    }

    @Override
    public Change setAttributes(String player, java.util.Map<String, Double> values) {
        return ModOperations.onServer(server, () -> {
            ServerPlayer p = player(player);
            if (p == null) {
                return Change.fail("Player is not online.");
            }
            List<Object[]> plan = new ArrayList<>();
            for (java.util.Map.Entry<String, Double> e : values.entrySet()) {
                Attribute found = null;
                String key = "";
                for (Attribute a : BuiltInRegistries.ATTRIBUTE) {
                    String k = String.valueOf(BuiltInRegistries.ATTRIBUTE.getKey(a));
                    if (PlayerEditRules.sameAttribute(k, e.getKey())) {
                        found = a;
                        key = k;
                        break;
                    }
                }
                String label = AttributeCatalog.meta(e.getKey()).name();
                AttributeInstance instance = found == null ? null : instance(p, found);
                if (instance == null) {
                    return Change.fail(label + ": The player does not have this attribute.");
                }
                double[] bounds = bounds(found, key);
                if (bounds == null) {
                    return Change.fail(label + ": The limits of this attribute are unknown, so it cannot be changed here.");
                }
                String problem = PlayerEditRules.attributeProblem(e.getValue(), bounds[0], bounds[1]);
                if (problem != null) {
                    return Change.fail(label + ": " + problem);
                }
                plan.add(new Object[] {key, instance, e.getValue()});
            }
            StringBuilder before = new StringBuilder();
            StringBuilder after = new StringBuilder();
            for (Object[] step : plan) {
                AttributeInstance instance = (AttributeInstance) step[1];
                if (before.length() > 0) {
                    before.append(',');
                    after.append(',');
                }
                before.append(step[0]).append('=').append(instance.getBaseValue());
                instance.setBaseValue((Double) step[2]);
                after.append(step[0]).append('=').append(instance.getBaseValue());
            }
            for (Object[] step : plan) {
                if (PlayerEditRules.sameAttribute((String) step[0], "max_health") && p.getHealth() > p.getMaxHealth()) {
                    p.setHealth(Math.max(0.5f, p.getMaxHealth()));
                }
            }
            return Change.ok("Attributes changed.", before.toString(), after.toString());
        }, Change.fail("The server did not answer."));
    }

    /** The colors of a game text as runs; each piece carries the style it inherits from its parents. */
    private static List<RichText.Run> runsOf(Component c) {
        List<RichText.Run> out = new ArrayList<>();
        if (c == null) {
            return out;
        }
        c.<Boolean>visit((style, text) -> {
            String t = safe(text);
            if (!t.isEmpty() && out.size() < 200) {
                TextColor color = style.getColor();
                Boolean italic = style.isItalic() ? Boolean.TRUE : style.equals(style.withItalic((Boolean) null)) ? null : Boolean.FALSE;
                out.add(new RichText.Run(t, color == null ? "" : String.format("#%06x", color.getValue() & 0xFFFFFF), style.isBold(), italic,
                        style.isUnderlined(), style.isStrikethrough(), style.isObfuscated()));
            }
            return java.util.Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    /** Text for the panel: control characters become spaces, at most 400 characters. */
    private static String safe(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder b = new StringBuilder(Math.min(text.length(), 400));
        for (int i = 0; i < text.length() && b.length() < 400; i++) {
            char ch = text.charAt(i);
            b.append(Character.isISOControl(ch) ? ' ' : ch);
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ stats

    @Override
    public Stats stats(String player) {
        return ModOperations.onServer(server, () -> {
            ServerPlayer p = player(player);
            if (p == null) {
                return null;
            }
            List<AttributeView> out = new ArrayList<>();
            for (Attribute attribute : BuiltInRegistries.ATTRIBUTE) {
                AttributeInstance instance = instance(p, attribute);
                if (instance == null) {
                    continue;
                }
                String key = String.valueOf(BuiltInRegistries.ATTRIBUTE.getKey(attribute));
                double[] bounds = bounds(attribute, key);
                List<String> modifiers = new ArrayList<>();
                for (AttributeModifier m : instance.getModifiers()) {
                    if (modifiers.size() >= 32) {
                        break;
                    }
                    modifiers.add(PlayerEditRules.plain(m.id() + " " + String.valueOf(m.operation()).toLowerCase(Locale.ROOT) + " " + m.amount(), 200));
                }
                out.add(new AttributeView(key, instance.getBaseValue(), instance.getValue(),
                        bounds == null ? Double.NaN : bounds[0], bounds == null ? Double.NaN : bounds[1], modifiers, playerDefault(p, attribute, key)));
            }
            out.sort((a, b) -> a.key().compareTo(b.key()));
            return new Stats(p.getHealth(), p.getMaxHealth(), p.getFoodData().getFoodLevel(), p.getFoodData().getSaturationLevel(), out);
        }, null);
    }

    @Override
    public Change setStats(String player, Double health, Integer food, Double saturation) {
        return ModOperations.onServer(server, () -> {
            ServerPlayer p = player(player);
            if (p == null) {
                return Change.fail("Player is not online.");
            }
            String before = statsText(p);
            if (health != null) {
                String problem = PlayerEditRules.healthProblem(health, p.getMaxHealth());
                if (problem != null) {
                    return Change.fail(problem);
                }
            }
            int newFood = food != null ? food : p.getFoodData().getFoodLevel();
            if (food != null) {
                String problem = PlayerEditRules.foodProblem(food);
                if (problem != null) {
                    return Change.fail(problem);
                }
            }
            double newSaturation = saturation != null ? saturation : Math.min(p.getFoodData().getSaturationLevel(), newFood);
            String problem = PlayerEditRules.saturationProblem(newSaturation, newFood);
            if (problem != null) {
                return Change.fail(problem);
            }
            if (health != null) {
                p.setHealth(health.floatValue());
            }
            p.getFoodData().setFoodLevel(newFood);
            p.getFoodData().setSaturation((float) newSaturation);
            return Change.ok("Stats changed.", before, statsText(p));
        }, Change.fail("The server did not answer."));
    }

    @Override
    public Change setAttribute(String player, String attribute, double base) {
        return ModOperations.onServer(server, () -> {
            ServerPlayer p = player(player);
            if (p == null) {
                return Change.fail("Player is not online.");
            }
            for (Attribute a : BuiltInRegistries.ATTRIBUTE) {
                String key = String.valueOf(BuiltInRegistries.ATTRIBUTE.getKey(a));
                if (!PlayerEditRules.sameAttribute(key, attribute)) {
                    continue;
                }
                AttributeInstance instance = instance(p, a);
                if (instance == null) {
                    return Change.fail("The player does not have this attribute.");
                }
                double[] bounds = bounds(a, key);
                if (bounds == null) {
                    return Change.fail("The limits of this attribute are unknown, so it cannot be changed here.");
                }
                String problem = PlayerEditRules.attributeProblem(base, bounds[0], bounds[1]);
                if (problem != null) {
                    return Change.fail(problem);
                }
                double old = instance.getBaseValue();
                instance.setBaseValue(base);
                if (p.getHealth() > p.getMaxHealth()) {
                    p.setHealth(p.getMaxHealth());
                }
                return Change.ok("Attribute changed.", key + "=" + old, key + "=" + instance.getBaseValue());
            }
            return Change.fail("Unknown attribute.");
        }, Change.fail("The server did not answer."));
    }

    /** What a fresh player starts with (the game's own attribute table of the player entity); NaN when unknown. */
    private static double playerDefault(ServerPlayer player, Attribute attribute, String key) {
        try {
            var holder = BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attribute);
            @SuppressWarnings("unchecked")
            var type = (EntityType<? extends LivingEntity>) player.getType();
            var supplier = net.minecraft.world.entity.ai.attributes.DefaultAttributes.getSupplier(type);
            if (supplier.hasAttribute(holder)) {
                return supplier.getBaseValue(holder);
            }
            if (!AttributeCatalog.meta(key).known()) {
                return attribute.getDefaultValue();
            }
        } catch (RuntimeException | LinkageError ignored) {
            // the built-in table answers instead
        }
        return Double.NaN;
    }

    private static AttributeInstance instance(ServerPlayer p, Attribute attribute) {
        try {
            var holder = BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attribute);
            return p.getAttribute(holder);
        } catch (RuntimeException | LinkageError ex) {
            return null;
        }
    }

    private static double[] bounds(Attribute attribute, String key) {
        if (attribute instanceof RangedAttribute ranged) {
            return new double[] {ranged.getMinValue(), ranged.getMaxValue()};
        }
        return PlayerEditRules.vanillaBounds(key);
    }

    private static String statsText(ServerPlayer p) {
        return "health=" + Math.round(p.getHealth() * 100) / 100.0 + ",food=" + p.getFoodData().getFoodLevel()
                + ",saturation=" + Math.round(p.getFoodData().getSaturationLevel() * 100) / 100.0;
    }

    // ------------------------------------------------------------------ entities

    private static String levelName(ServerLevel level) {
        try {
            return level.dimension().identifier().toString();
        } catch (Throwable ex) {
            return "world";
        }
    }

    private static String typeId(Entity e) {
        return String.valueOf(EntityType.getKey(e.getType()));
    }

    /** Display names of the entity types and item stacks in the game's own language, kept per type. */
    private final Map<String, String> labels = new ConcurrentHashMap<>();
    private volatile Set<String> itemIds;

    private String label(Entity e, String type) {
        return labels.computeIfAbsent(type, k -> {
            try {
                String text = PlayerEditRules.plain(e.getType().getDescription().getString(), 80);
                if (!text.isBlank() && !text.startsWith("entity.")) {
                    return text;
                }
            } catch (Throwable ignored) {
                // fall back to the id below
            }
            return PlayerEditRules.prettyName(k);
        });
    }

    /** True when the game has a spawn egg item for the type (looked up by name in the item registry). */
    private boolean egg(String type) {
        Set<String> ids = itemIds;
        if (ids == null) {
            ids = new LinkedHashSet<>();
            try {
                for (var key : BuiltInRegistries.ITEM.keySet()) {
                    ids.add(String.valueOf(key));
                }
            } catch (Throwable ignored) {
                // no icons then
            }
            itemIds = ids;
        }
        return ids.contains(type + "_spawn_egg");
    }

    /** The game's classification: players, item stacks, projectiles, mobs (hostile by their spawn category), vehicles, the rest. */
    private static String category(Entity e) {
        boolean mob = e instanceof Mob;
        boolean hostile = false;
        try {
            hostile = mob && e.getType().getCategory() == MobCategory.MONSTER;
        } catch (Throwable ignored) {
            // passive then
        }
        return EntityRules.classify(e instanceof ServerPlayer, e instanceof ItemEntity, e instanceof Projectile, mob, hostile, e instanceof VehicleEntity);
    }

    private String detail(Entity e) {
        try {
            if (e instanceof ItemEntity item) {
                ItemStack stack = item.getItem();
                return PlayerEditRules.plain(stack.getHoverName().getString(), 80) + " \u00d7 " + stack.getCount();
            }
            if (e instanceof ExperienceOrb orb) {
                return orb.getValue() + " XP";
            }
        } catch (Throwable ignored) {
            // no detail
        }
        return "";
    }

    private final Map<String, Boolean> eggs = new ConcurrentHashMap<>();
    private volatile ModEntityWorld entityWorld;

    private ModEntityWorld entityWorld() {
        ModEntityWorld w = entityWorld;
        if (w == null) {
            w = new ModEntityWorld(server, ModPlayerEditPlatform::levelName);
            entityWorld = w;
        }
        return w;
    }

    /** Ticks since the entity was loaded; items remember their real age across a restart. */
    private static int age(Entity e) {
        return e instanceof ItemEntity item ? Math.max(e.tickCount, item.getAge()) : e.tickCount;
    }

    /** Runs on the server thread. */
    private EntityView view(Entity e, String t, String world) {
        String custom = e instanceof ServerPlayer sp ? text(sp.getName(), 100) : text(e.getCustomName(), 100);
        double health = Double.NaN;
        double max = Double.NaN;
        if (e instanceof LivingEntity le) {
            health = le.getHealth();
            max = le.getMaxHealth();
        }
        return new EntityView(e.getUUID().toString(), t, custom, world, e.getX(), e.getY(), e.getZ(), age(e), health, e instanceof ServerPlayer,
                label(e, t), category(e), max, detail(e), eggs.computeIfAbsent(t, this::egg), ModEntityTraits.of(e, t));
    }

    @Override
    public EntityScan entities(String world, String type, int cap) {
        int limit = Math.max(1, Math.min(PlayerEditRules.ENTITY_SCAN_CAP, cap));
        List<EntityView> out = new ArrayList<>();
        Set<String> worlds = new LinkedHashSet<>();
        int[] seen = {0};
        boolean[] truncated = {false};
        boolean ok = entityWorld().walk(world, worlds, (e, name) -> {
            seen[0]++;
            if (truncated[0]) {
                return true; // past the cap only the count matters
            }
            String t = typeId(e);
            if (PlayerEditRules.typeMatches(t, type)) {
                if (out.size() >= limit) {
                    truncated[0] = true;
                } else {
                    out.add(view(e, t, name));
                }
            }
            return true;
        });
        return ok ? new EntityScan(out, seen[0], truncated[0], new ArrayList<>(worlds)) : new EntityScan(List.of(), 0, false, List.of());
    }

    @Override
    public EntityView entity(String entityId) {
        return ModOperations.onServer(server, () -> {
            Entity e = entityWorld().find(entityId);
            return e == null || !e.isAlive() ? null : view(e, typeId(e), levelName((ServerLevel) e.level()));
        }, null);
    }

    @Override
    public boolean visitEntities(String world, java.util.function.Consumer<EntityView> visitor) {
        return entityWorld().walk(world, new ArrayList<>(), (e, name) -> {
            visitor.accept(view(e, typeId(e), name));
            return true;
        });
    }

    @Override
    public Batch removeBatch(List<String> ids, java.util.function.Predicate<EntityView> allowed, long budgetNanos) {
        return entityWorld().removeBatch(ids, allowed, budgetNanos, e -> view(e, typeId(e), levelName((ServerLevel) e.level())));
    }

    @Override
    public List<DeathSpot> deathSpots() {
        return entityWorld().deathSpots();
    }

    @Override
    public long[] loadedChunks(String world) {
        return entityWorld().loaded(world);
    }

    @Override
    public List<dash.playeredit.EntityMapTiles.Ground> ground(String world, int chunkX, int chunkZ, int size) {
        return entityWorld().read(world, chunkX, chunkZ, size);
    }

    @Override
    public Integer standing(String world, int x, int z) {
        return entityWorld().standing(world, x, z);
    }

    @Override
    public BulkRemove removeEntities(List<String> ids) {
        return ModOperations.onServer(server, () -> {
            int removed = 0;
            int missing = 0;
            int players = 0;
            Map<String, Integer> tally = new LinkedHashMap<>();
            for (String id : ids) {
                Entity e = find(UUID.fromString(id));
                if (e == null) {
                    missing++;
                } else if (e instanceof ServerPlayer) {
                    players++;
                } else {
                    tally.merge(typeId(e), 1, Integer::sum);
                    e.discard();
                    removed++;
                }
            }
            StringBuilder text = new StringBuilder();
            for (Map.Entry<String, Integer> t : tally.entrySet()) {
                if (text.length() > 0) {
                    text.append(", ");
                }
                text.append(t.getKey()).append(" x").append(t.getValue());
            }
            return new BulkRemove(true, "", removed, missing, players, text.toString());
        }, BulkRemove.fail("The server did not answer."));
    }

    /** Runs on the server thread. */
    private Entity find(UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity e = level.getEntity(id);
            if (e != null) {
                return e;
            }
        }
        return null;
    }

    private static String where(Entity e) {
        return levelName((ServerLevel) e.level()) + "," + Math.round(e.getX()) + "," + Math.round(e.getY()) + "," + Math.round(e.getZ());
    }

    @Override
    public Change teleportToEntity(String player, String entityId) {
        return ModOperations.onServer(server, () -> {
            ServerPlayer p = player(player);
            if (p == null) {
                return Change.fail("Player is not online.");
            }
            Entity e = find(UUID.fromString(entityId));
            if (e == null) {
                return Change.fail("Entity not found.");
            }
            if (e.level() != p.level()) {
                return Change.fail("The entity is in another world than the player.");
            }
            String before = where(p);
            p.teleportTo(e.getX(), e.getY(), e.getZ());
            return Change.ok("Teleported.", before, where(e));
        }, Change.fail("The server did not answer."));
    }

    @Override
    public Change removeEntity(String entityId) {
        return ModOperations.onServer(server, () -> {
            Entity e = find(UUID.fromString(entityId));
            if (e == null) {
                return Change.fail("Entity not found.");
            }
            if (e instanceof ServerPlayer) {
                return Change.fail("Players cannot be removed.");
            }
            String before = typeId(e) + "@" + where(e);
            e.discard();
            return Change.ok("Entity removed.", before, "removed");
        }, Change.fail("The server did not answer."));
    }
}

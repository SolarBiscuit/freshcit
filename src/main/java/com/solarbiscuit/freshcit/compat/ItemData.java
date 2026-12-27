package com.solarbiscuit.freshcit.compat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
//? if >=1.21 {
/*import com.mojang.serialization.DynamicOps;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
*///?} else {
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.EnchantedBookItem;
//?}

/**
 * What CIT rules read from a stack. 1.20.1 keeps it all in one NBT tag. 1.21 has typed components instead; there,
 * {@code nbt.} rules see the old tag rebuilt from them (LegacyNbt) and {@code components.} rules see each component as NBT.
 * One instance serves one stack at a time and remembers what it converted, because many rules ask for the same parts.
 */
public final class ItemData {
    /** Whether {@code components.} rules work in this Minecraft version. */
    public static final boolean COMPONENTS = /*? if >=1.21 {*//*true*//*?} else {*/false/*?}*/;

    /** Receives a stack's enchantments, or an enchanted book's stored ones. */
    public interface EnchantmentSink {
        void add(String id, int level);
    }

    private ItemStack stack;

    public void begin(ItemStack stack) {
        this.stack = stack;
    }

    public void end() {
        stack = null;
        //? if >=1.21 {
        /*if (!nbtKeys.isEmpty()) {
            nbtKeys.clear();
            nbt = new CompoundTag();
        }
        if (!components.isEmpty()) components.clear();
        *///?}
    }

    // Two reads of an unchanged stack give the same key object and version; any change to its data changes one of them.

    public static Object key(ItemStack stack) {
        //? if >=1.21 {
        /*return stack.getComponents();
        *///?} else {
        return stack.getTag();
        //?}
    }

    public static int version(Object key) {
        //? if >=1.21 {
        /*return key instanceof Versioned v ? v.freshcit$version() : 0;
        *///?} else {
        return 0;
        //?}
    }

    /** 1.21 changes a stack's components in place; its component map counts the changes. */
    public interface Versioned {
        int freshcit$version();
    }

    /** The stack's NBT; only the part under {@code key} ("*" for all) has to be there. Null when it has none. */
    public CompoundTag nbt(String key) {
        //? if >=1.21 {
        /*if (nbtKeys.add(key)) {
            if (key.equals("*")) {
                for (String k : LegacyNbt.KEYS) nbt(k);
                CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
                if (custom != null) for (String k : custom.getUnsafe().getAllKeys()) nbt(k);
            } else {
                Tag t = LegacyNbt.get(stack, key);
                if (t != null) nbt.put(key, t);
            }
        }
        return nbt;
        *///?} else {
        return stack.getTag();
        //?}
    }

    public static boolean knownComponent(ResourceLocation id) {
        //? if >=1.21 {
        /*return BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(id);
        *///?} else {
        return false;
        //?}
    }

    /** A component as NBT, written as in a data pack; null when the stack does not have it. */
    public Tag component(ResourceLocation id) {
        //? if >=1.21 {
        /*if (components.containsKey(id)) return components.get(id);
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(id);
        TypedDataComponent<?> value = type == null ? null : stack.getComponents().getTyped(type);
        DynamicOps<Tag> ops = Mc.registries().createSerializationContext(NbtOps.INSTANCE);
        Tag t = value == null ? null : value.encodeValue(ops).result().orElse(null);
        components.put(id, t);
        return t;
        *///?} else {
        return null;
        //?}
    }

    //? if >=1.21 {
    /*private CompoundTag nbt = new CompoundTag();
    private final Set<String> nbtKeys = new HashSet<>();
    private final Map<ResourceLocation, Tag> components = new HashMap<>();
    *///?}

    public static void enchantments(ItemStack stack, EnchantmentSink out) {
        //? if >=1.21 {
        /*ItemEnchantments all = stack.getOrDefault(stack.is(Items.ENCHANTED_BOOK) ? DataComponents.STORED_ENCHANTMENTS : DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (Object2IntMap.Entry<Holder<Enchantment>> e : all.entrySet())
            e.getKey().unwrapKey().ifPresent(k -> out.add(k.location().toString(), e.getIntValue()));
        *///?} else {
        ListTag list = stack.is(Items.ENCHANTED_BOOK) ? EnchantedBookItem.getEnchantments(stack) : stack.getEnchantmentTags();
        for (int i = 0, n = list.size(); i < n; i++) {
            CompoundTag tag = list.getCompound(i);
            String id = tag.getString("id");
            if (!id.isEmpty()) out.add(id.indexOf(':') < 0 ? "minecraft:" + id : id, Math.max(0, Math.min(255, tag.getInt("lvl"))));
        }
        //?}
    }
}

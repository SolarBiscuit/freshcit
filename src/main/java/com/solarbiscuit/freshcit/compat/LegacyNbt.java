//? if >=1.21 {
/*package com.solarbiscuit.freshcit.compat;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.MapItemColor;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.saveddata.maps.MapId;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

// The item NBT of 1.20, rebuilt part by part from 1.21 components, so packs written with nbt. rules keep working.
// Parts are named and shaped as 1.20 saved them. Everything a mod or data pack stored itself is in custom_data.
final class LegacyNbt {
    private LegacyNbt() {}

    private static final Map<String, Function<ItemStack, Tag>> PARTS = new HashMap<>();
    static final Set<String> KEYS = PARTS.keySet();

    static {
        PARTS.put("display", LegacyNbt::display);
        PARTS.put("CustomModelData", of(DataComponents.CUSTOM_MODEL_DATA, (CustomModelData d) -> IntTag.valueOf(d.value())));
        PARTS.put("Damage", of(DataComponents.DAMAGE, (Integer d) -> IntTag.valueOf(d)));
        PARTS.put("Unbreakable", of(DataComponents.UNBREAKABLE, d -> ByteTag.ONE));
        PARTS.put("RepairCost", of(DataComponents.REPAIR_COST, (Integer c) -> c == 0 ? null : IntTag.valueOf(c)));
        PARTS.put("Enchantments", of(DataComponents.ENCHANTMENTS, LegacyNbt::enchantments));
        PARTS.put("StoredEnchantments", of(DataComponents.STORED_ENCHANTMENTS, LegacyNbt::enchantments));
        PARTS.put("Potion", of(DataComponents.POTION_CONTENTS, (PotionContents p) -> p.potion().map(LegacyNbt::name).orElse(null)));
        PARTS.put("CustomPotionColor", of(DataComponents.POTION_CONTENTS, (PotionContents p) -> p.customColor().map(IntTag::valueOf).orElse(null)));
        PARTS.put("ChargedProjectiles", of(DataComponents.CHARGED_PROJECTILES, LegacyNbt::projectiles));
        PARTS.put("Charged", of(DataComponents.CHARGED_PROJECTILES, (ChargedProjectiles c) -> ByteTag.valueOf(!c.isEmpty())));
        PARTS.put("Trim", of(DataComponents.TRIM, (ArmorTrim t) -> compound("material", name(t.material()), "pattern", name(t.pattern()))));
        PARTS.put("SkullOwner", of(DataComponents.PROFILE, LegacyNbt::skullOwner));
        PARTS.put("Fireworks", of(DataComponents.FIREWORKS, (Fireworks f) -> compound("Flight", ByteTag.valueOf((byte) f.flightDuration()))));
        PARTS.put("map", of(DataComponents.MAP_ID, (MapId m) -> IntTag.valueOf(m.id())));
        PARTS.put("instrument", of(DataComponents.INSTRUMENT, LegacyNbt::name));
        PARTS.put("title", of(DataComponents.WRITTEN_BOOK_CONTENT, (WrittenBookContent b) -> StringTag.valueOf(b.title().raw())));
        PARTS.put("author", of(DataComponents.WRITTEN_BOOK_CONTENT, (WrittenBookContent b) -> StringTag.valueOf(b.author())));
        PARTS.put("generation", of(DataComponents.WRITTEN_BOOK_CONTENT, (WrittenBookContent b) -> IntTag.valueOf(b.generation())));
        PARTS.put("BlockEntityTag", of(DataComponents.BLOCK_ENTITY_DATA, (CustomData d) -> d.getUnsafe()));
        PARTS.put("EntityTag", of(DataComponents.ENTITY_DATA, (CustomData d) -> d.getUnsafe()));
    }

    static Tag get(ItemStack stack, String key) {
        Function<ItemStack, Tag> part = PARTS.get(key);
        Tag t = part == null ? null : part.apply(stack);
        if (t != null) return t;
        CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        if (custom != null && (t = custom.getUnsafe().get(key)) != null) return t;
        CustomData bucket = stack.get(DataComponents.BUCKET_ENTITY_DATA); // fish and axolotl variants
        return bucket == null ? null : bucket.getUnsafe().get(key);
    }

    private static <T> Function<ItemStack, Tag> of(DataComponentType<T> type, Function<T, Tag> convert) {
        return stack -> {
            T value = stack.get(type);
            return value == null ? null : convert.apply(value);
        };
    }

    private static Tag name(Holder<?> holder) {
        return holder.unwrapKey().map(k -> StringTag.valueOf(k.location().toString())).orElse(null);
    }

    private static Tag json(Component text) {
        return StringTag.valueOf(Component.Serializer.toJson(text, Mc.registries()));
    }

    // Key, value, key, value ...; null when every value is.
    private static CompoundTag compound(Object... entries) {
        CompoundTag out = new CompoundTag();
        for (int i = 0; i < entries.length; i += 2)
            if (entries[i + 1] != null) out.put((String) entries[i], (Tag) entries[i + 1]);
        return out.isEmpty() ? null : out;
    }

    private static Tag display(ItemStack stack) {
        Component name = stack.get(DataComponents.CUSTOM_NAME);
        ItemLore lore = stack.get(DataComponents.LORE);
        DyedItemColor color = stack.get(DataComponents.DYED_COLOR);
        MapItemColor map = stack.get(DataComponents.MAP_COLOR);
        ListTag lines = null;
        if (lore != null && !lore.lines().isEmpty()) {
            lines = new ListTag();
            for (Component line : lore.lines()) lines.add(json(line));
        }
        return compound("Name", name == null ? null : json(name), "Lore", lines,
                "color", color == null ? null : IntTag.valueOf(color.rgb()), "MapColor", map == null ? null : IntTag.valueOf(map.rgb()));
    }

    private static Tag enchantments(ItemEnchantments all) {
        if (all.isEmpty()) return null;
        ListTag list = new ListTag();
        all.entrySet().forEach(e -> {
            Tag id = name(e.getKey());
            if (id == null) return;
            if (id.getAsString().equals("minecraft:sweeping_edge")) id = StringTag.valueOf("minecraft:sweeping"); // its 1.20.1 name
            CompoundTag c = compound("id", id);
            c.putShort("lvl", (short) e.getIntValue());
            list.add(c);
        });
        return list;
    }

    private static Tag projectiles(ChargedProjectiles charged) {
        if (charged.isEmpty()) return null;
        ListTag list = new ListTag();
        for (ItemStack s : charged.getItems())
            list.add(compound("id", StringTag.valueOf(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()), "Count", ByteTag.valueOf((byte) s.getCount())));
        return list;
    }

    private static Tag skullOwner(ResolvableProfile profile) {
        ListTag textures = new ListTag();
        profile.properties().get("textures").forEach(p -> textures.add(compound("Value", StringTag.valueOf(p.value()))));
        return compound("Name", profile.name().map(StringTag::valueOf).orElse(null), "Id", profile.id().map(NbtUtils::createUUID).orElse(null),
                "Properties", textures.isEmpty() ? null : compound("textures", textures));
    }
}
*///?}

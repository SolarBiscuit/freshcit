package com.solarbiscuit.freshcit.dev;

import com.google.gson.JsonPrimitive;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
//? if >=1.21 {
/*import com.mojang.serialization.Dynamic;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
*///?} else {
import com.solarbiscuit.freshcit.compat.Mc;
//?}

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.util.List;

/**
 * What the dev tools need from each Minecraft version. Test stacks are written as 1.20.1 NBT; 1.21 upgrades them with the
 * game's own data fixer, so the same tests also check FreshCIT's nbt. mapping against what the game does with old items.
 */
final class Dev {
    private Dev() {}

    private static HolderLookup.Provider titleScreenRegistries;

    static HolderLookup.Provider registries() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) return mc.level.registryAccess();
        if (titleScreenRegistries == null) titleScreenRegistries = VanillaRegistries.createLookup();
        return titleScreenRegistries;
    }

    static ItemStack stack(String id) {
        return stack(registries(), id, 1, "{}");
    }

    static ItemStack stack(String id, String nbt) {
        return stack(registries(), id, 1, nbt);
    }

    static ItemStack stack(HolderLookup.Provider registries, String id, int count, String nbt) {
        CompoundTag tag;
        try {
            tag = TagParser.parseTag(nbt);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalArgumentException(nbt, e);
        }
        //? if >=1.21 {
        /*CompoundTag old = new CompoundTag();
        old.putString("id", "minecraft:" + id);
        old.putByte("Count", (byte) count);
        if (!tag.isEmpty()) old.put("tag", tag);
        Dynamic<Tag> now = DataFixers.getDataFixer().update(References.ITEM_STACK, new Dynamic<>(NbtOps.INSTANCE, old), 3465,
                SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        return ItemStack.parse(registries, now.getValue()).orElseThrow();
        *///?} else {
        ItemStack s = new ItemStack(BuiltInRegistries.ITEM.get(Mc.id(id)), count);
        if (!tag.isEmpty()) s.setTag(tag);
        return s;
        //?}
    }

    static String nameTag(String name) {
        return "{display:{Name:" + StringTag.quoteAndEscape("{\"text\":" + new JsonPrimitive(name) + "}") + "}}";
    }

    /** Gives the stack another name the way the game does: a new tag on 1.20.1, a component changed in place on 1.21. */
    static void rename(ItemStack s, String name) {
        //? if >=1.21 {
        /*s.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        *///?} else {
        CompoundTag tag = s.getTag().copy();
        tag.getCompound("display").putString("Name", Component.Serializer.toJson(Component.literal(name)));
        s.setTag(tag);
        //?}
    }

    static List<String> enchantmentIds() {
        return registries().lookupOrThrow(Registries.ENCHANTMENT).listElementIds().map(k -> k.location().toString()).sorted().toList();
    }

    /** Opens the flat test world, creating it the first time. */
    static void openWorld(Minecraft mc, String name) {
        if (mc.getLevelSource().levelExists(name)) {
            //? if >=1.21 {
            /*mc.createWorldOpenFlows().openWorld(name, () -> {});
            *///?} else {
            mc.createWorldOpenFlows().loadLevel(mc.screen, name);
            //?}
            return;
        }
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions()
                /*? if >=1.21 {*//*, mc.screen*//*?}*/);
    }

    /**
     * Native bytes held by a vertex buffer: the size of BufferBuilder's ByteBuffer on 1.20.1, ByteBufferBuilder's first int
     * (capacity) on 1.21. By type, because real installs have other field names.
     */
    static long capacity(Object builder) {
        try {
            for (Field f : builder.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                //? if >=1.21 {
                /*if (f.getType() != int.class) continue;
                f.setAccessible(true);
                return f.getInt(builder);
                *///?} else {
                if (f.getType() != ByteBuffer.class) continue;
                f.setAccessible(true);
                return ((ByteBuffer) f.get(builder)).capacity();
                //?}
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        throw new IllegalStateException("no buffer in " + builder.getClass().getName());
    }
}

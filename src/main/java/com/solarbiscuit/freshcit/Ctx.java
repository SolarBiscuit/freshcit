package com.solarbiscuit.freshcit;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.Arrays;

/**
 * What a CIT is tested against. One instance is reused on the render thread; {@link #clear()} drops every reference
 * afterwards so nothing (stacks, entities, levels) outlives the lookup.
 */
public final class Ctx {
    public ItemStack stack;
    public Level level;
    public LivingEntity entity;

    private boolean enchLoaded;
    private int enchCount;
    private String[] enchIds = new String[8];
    private int[] enchLevels = new int[8];

    Ctx set(ItemStack stack, Level level, LivingEntity entity) {
        this.stack = stack;
        this.level = level;
        this.entity = entity;
        enchLoaded = false;
        return this;
    }

    void clear() {
        stack = null;
        level = null;
        entity = null;
        if (enchCount > 0) Arrays.fill(enchIds, 0, enchCount, null);
        enchCount = 0;
        enchLoaded = false;
    }

    private void loadEnchantments() {
        enchLoaded = true;
        enchCount = 0;
        ListTag list = stack.is(Items.ENCHANTED_BOOK) ? EnchantedBookItem.getEnchantments(stack) : stack.getEnchantmentTags();
        int n = list.size();
        if (n == 0) return;
        if (n > enchIds.length) {
            enchIds = new String[n];
            enchLevels = new int[n];
        }
        for (int i = 0; i < n; i++) {
            CompoundTag tag = list.getCompound(i);
            String id = tag.getString("id");
            if (id.isEmpty()) continue;
            enchIds[enchCount] = id.indexOf(':') < 0 ? "minecraft:" + id : id;
            enchLevels[enchCount++] = Math.max(0, Math.min(255, tag.getInt("lvl")));
        }
    }

    public int enchCount() {
        if (!enchLoaded) loadEnchantments();
        return enchCount;
    }

    public String enchId(int i) {
        return enchIds[i];
    }

    public int enchLevel(int i) {
        return enchLevels[i];
    }

    /** Level of the enchantment, or -1 when the stack does not have it. */
    public int levelOf(String id) {
        for (int i = 0, n = enchCount(); i < n; i++)
            if (enchIds[i].equals(id)) return enchLevels[i];
        return -1;
    }
}

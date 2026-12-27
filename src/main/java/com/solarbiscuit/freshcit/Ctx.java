package com.solarbiscuit.freshcit;

import com.solarbiscuit.freshcit.compat.ItemData;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.Arrays;

/**
 * What a CIT is tested against. One instance is reused on the render thread; {@link #clear()} drops every reference
 * afterwards so nothing (stacks, entities, levels) outlives the lookup.
 */
public final class Ctx implements ItemData.EnchantmentSink {
    public ItemStack stack;
    public Level level;
    public LivingEntity entity;
    public final ItemData data = new ItemData();

    private boolean enchLoaded;
    private int enchCount;
    private String[] enchIds = new String[8];
    private int[] enchLevels = new int[8];

    Ctx set(ItemStack stack, Level level, LivingEntity entity) {
        this.stack = stack;
        this.level = level;
        this.entity = entity;
        data.begin(stack);
        enchLoaded = false;
        return this;
    }

    void clear() {
        stack = null;
        level = null;
        entity = null;
        data.end();
        if (enchCount > 0) Arrays.fill(enchIds, 0, enchCount, null);
        enchCount = 0;
        enchLoaded = false;
    }

    @Override
    public void add(String id, int level) {
        if (enchCount == enchIds.length) {
            enchIds = Arrays.copyOf(enchIds, enchCount * 2);
            enchLevels = Arrays.copyOf(enchLevels, enchCount * 2);
        }
        enchIds[enchCount] = id;
        enchLevels[enchCount++] = level;
    }

    public int enchCount() {
        if (!enchLoaded) {
            enchLoaded = true;
            enchCount = 0;
            ItemData.enchantments(stack, this);
        }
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

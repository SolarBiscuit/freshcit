package com.solarbiscuit.freshcit;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.Map;

/** One parsed CIT properties file. Type-specific fields are only set for their type. */
public final class Cit {
    public static final int ITEM = 0, ARMOR = 1, ELYTRA = 2, ENCHANTMENT = 3;

    final int type;
    final ResourceLocation id;
    final String pack;
    final int weight;
    final Item[] items; // null: any item
    final Cond[] conds;
    int index; // position in its type's priority-sorted array
    ResourceLocation fallback; // cit_fallback: another CIT of the same pack this one replaces
    boolean needsEnchant; // has an enchantment condition, so stacks without enchantments can skip it
    boolean contextual; // has a hand condition: the result depends on who holds the stack, so it is never cached

    // type=item
    ResourceLocation modelId;
    BakedModel model;
    // type=armor (texture name -> texture; null key = plain "texture=") and type=elytra (null key only)
    Map<String, ResourceLocation> textures;
    // type=enchantment
    Glint.Style glint;

    Cit(int type, ResourceLocation id, String pack, int weight, Item[] items, Cond[] conds) {
        this.type = type;
        this.id = id;
        this.pack = pack;
        this.weight = weight;
        this.items = items;
        this.conds = conds;
    }

    /** The same CIT for a part of its items. */
    Cit withItems(Item[] items) {
        Cit c = new Cit(type, id, pack, weight, items, conds);
        c.fallback = fallback;
        c.needsEnchant = needsEnchant;
        c.contextual = contextual;
        return c;
    }

    boolean test(Ctx c) {
        if (items != null) {
            Item item = c.stack.getItem();
            boolean found = false;
            for (Item i : items)
                if (i == item) {
                    found = true;
                    break;
                }
            if (!found) return false;
        }
        try {
            for (Cond cond : conds)
                if (!cond.test(c)) return false;
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    BakedModel resolveModel(ItemStack stack, Level level, LivingEntity entity, int seed) {
        BakedModel m = model;
        BakedModel r = m.getOverrides().resolve(m, stack, level instanceof ClientLevel cl ? cl : null, entity, seed);
        return r != null ? r : m;
    }

    @Override
    public String toString() {
        return id + " from " + pack;
    }
}

package com.solarbiscuit.freshcit.mixin;

import com.solarbiscuit.freshcit.Cit;
import com.solarbiscuit.freshcit.Ext;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Item.class)
public abstract class ItemMixin implements Ext.ItemCits {
    @Unique
    private Cit[] freshcit$items, freshcit$armor;
    @Unique
    private boolean freshcit$contextual;

    @Override
    public Cit[] freshcit$items() {
        return freshcit$items;
    }

    @Override
    public Cit[] freshcit$armor() {
        return freshcit$armor;
    }

    @Override
    public boolean freshcit$contextual() {
        return freshcit$contextual;
    }

    @Override
    public void freshcit$set(Cit[] items, Cit[] armor, boolean contextual) {
        freshcit$items = items;
        freshcit$armor = armor;
        freshcit$contextual = contextual;
    }
}

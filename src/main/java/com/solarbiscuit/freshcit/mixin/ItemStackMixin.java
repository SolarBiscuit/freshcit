package com.solarbiscuit.freshcit.mixin;

import com.solarbiscuit.freshcit.CitManager;
import com.solarbiscuit.freshcit.Ext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Only adds the lazily created lookup cache field; no hooks, so creating or copying stacks costs nothing extra. */
@Mixin(ItemStack.class)
public abstract class ItemStackMixin implements Ext.Stack {
    @Unique
    private CitManager.StackCache freshcit$cache;

    @Override
    public CitManager.StackCache freshcit$cache() {
        return freshcit$cache;
    }

    @Override
    public void freshcit$cache(CitManager.StackCache cache) {
        freshcit$cache = cache;
    }
}

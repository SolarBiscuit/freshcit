package com.solarbiscuit.freshcit;

import net.minecraft.client.renderer.texture.atlas.SpriteSource;

import java.util.List;

/** Duck interfaces the mixins add to vanilla classes. */
public final class Ext {
    private Ext() {}

    /** ItemStack: one lazily created {@link CitManager.StackCache}, null until the stack is first rendered with CITs. */
    public interface Stack {
        CitManager.StackCache freshcit$cache();

        void freshcit$cache(CitManager.StackCache cache);
    }

    /** Item: the item and armor CITs that can match this item, sorted by priority; null when none. */
    public interface ItemCits {
        Cit[] freshcit$items();

        Cit[] freshcit$armor();

        /** Some of them depend on who holds the stack (hand=), so their results must not be cached on the stack. */
        boolean freshcit$contextual();

        void freshcit$set(Cit[] items, Cit[] armor, boolean contextual);
    }

    public interface Sources {
        List<SpriteSource> freshcit$sources();
    }
}

package com.solarbiscuit.freshcit.mixin;

import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BlockModel.class)
public interface BlockModelAccessor {
    @Accessor("parentLocation")
    void freshcit$setParent(ResourceLocation parent);
}

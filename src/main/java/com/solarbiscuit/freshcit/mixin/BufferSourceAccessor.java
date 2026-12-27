package com.solarbiscuit.freshcit.mixin;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
//? if >=1.21 {
/*import com.mojang.blaze3d.vertex.ByteBufferBuilder;

import java.util.SequencedMap;
*///?} else {
import com.mojang.blaze3d.vertex.BufferBuilder;

import java.util.Map;
//?}

@Mixin(MultiBufferSource.BufferSource.class)
public interface BufferSourceAccessor {
    //? if >=1.21 {
    /*@Accessor("fixedBuffers")
    SequencedMap<RenderType, ByteBufferBuilder> freshcit$fixedBuffers();
    *///?} else {
    @Accessor("fixedBuffers")
    Map<RenderType, BufferBuilder> freshcit$fixedBuffers();
    //?}
}

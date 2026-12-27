package com.solarbiscuit.freshcit.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.solarbiscuit.freshcit.mixin.BufferSourceAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
//? if >=1.21 {
/*import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.core.RegistryAccess;
*///?} else {
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
//?}

/** Names, text and drawing calls that differ between Minecraft 1.20.1 and 1.21.1. Item data is in {@link ItemData}. */
public final class Mc {
    private Mc() {}

    public static ResourceLocation id(String namespace, String path) {
        //? if >=1.21 {
        /*return ResourceLocation.fromNamespaceAndPath(namespace, path);
        *///?} else {
        return new ResourceLocation(namespace, path);
        //?}
    }

    /** {@code namespace:path}, or a path in the minecraft namespace. */
    public static ResourceLocation id(String id) {
        //? if >=1.21 {
        /*return ResourceLocation.parse(id);
        *///?} else {
        return new ResourceLocation(id);
        //?}
    }

    /** An item or enchantment id from a pack, or null for a bad one. 1.21 also accepts the names it changed since 1.20.1. */
    public static ResourceLocation packId(String s) {
        ResourceLocation id = ResourceLocation.tryParse(s);
        //? if >=1.21 {
        /*if (id != null && id.getNamespace().equals("minecraft")) return switch (id.getPath()) {
            case "sweeping" -> id("sweeping_edge");
            case "scute" -> id("turtle_scute");
            case "grass" -> id("short_grass");
            default -> id;
        };
        *///?}
        return id;
    }

    /** False when the game has no such enchantment. 1.21 only knows them once a world is open, so there it is never false. */
    public static boolean knownEnchantment(String id) {
        //? if >=1.21 {
        /*return true;
        *///?} else {
        return BuiltInRegistries.ENCHANTMENT.containsKey(id(id));
        //?}
    }

    //? if >=1.21 {
    /*/^* The open world's registries; none on the title screen and in unit tests. ^/
    static RegistryAccess registries() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.level != null ? mc.level.registryAccess() : RegistryAccess.EMPTY;
    }
    *///?}

    /** A JSON text component, or null. Throws a RuntimeException for text that is not one. */
    public static Component text(String json) {
        //? if >=1.21 {
        /*return Component.Serializer.fromJson(json, registries());
        *///?} else {
        return Component.Serializer.fromJson(json);
        //?}
    }

    /** Gives a render type its own buffer, so it can be filled while other types are too. */
    public static void addFixedBuffer(MultiBufferSource.BufferSource src, RenderType type) {
        //? if >=1.21 {
        /*((BufferSourceAccessor) src).freshcit$fixedBuffers().put(type, new ByteBufferBuilder(type.bufferSize()));
        *///?} else {
        ((BufferSourceAccessor) src).freshcit$fixedBuffers().put(type, new BufferBuilder(type.bufferSize()));
        //?}
    }

    /** The glint of compasses and clocks: its texture stays in place while the needle moves. */
    public static VertexConsumer decal(VertexConsumer vc, PoseStack.Pose pose) {
        //? if >=1.21 {
        /*return new SheetedDecalTextureGenerator(vc, pose, 0.0078125F);
        *///?} else {
        return new SheetedDecalTextureGenerator(vc, pose.pose(), pose.normal(), 0.0078125F);
        //?}
    }

    public static void draw(Model model, PoseStack pose, VertexConsumer vc, int light) {
        //? if >=1.21 {
        /*model.renderToBuffer(pose, vc, light, OverlayTexture.NO_OVERLAY);
        *///?} else {
        model.renderToBuffer(pose, vc, light, OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);
        //?}
    }
}

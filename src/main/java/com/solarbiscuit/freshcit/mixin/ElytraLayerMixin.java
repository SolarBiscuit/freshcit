package com.solarbiscuit.freshcit.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.solarbiscuit.freshcit.CitManager;
import com.solarbiscuit.freshcit.Glint;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ElytraLayer.class)
public abstract class ElytraLayerMixin<T extends LivingEntity, M extends EntityModel<T>> {
    @Unique
    private static final String RENDER = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V";

    @Unique
    private ResourceLocation freshcit$texture;

    @Shadow(remap = false)
    public abstract boolean shouldRender(ItemStack stack, T entity);

    @Inject(method = RENDER, at = @At("HEAD"))
    private void freshcit$start(PoseStack pose, MultiBufferSource src, int light, T entity, float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
        ItemStack chest = entity.getItemBySlot(EquipmentSlot.CHEST);
        freshcit$texture = shouldRender(chest, entity) ? CitManager.elytraTexture(chest, entity) : null;
        Glint.renderStart(chest, entity.level(), entity);
    }

    @Inject(method = RENDER, at = @At("RETURN"))
    private void freshcit$end(PoseStack pose, MultiBufferSource src, int light, T entity, float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
        freshcit$texture = null;
        Glint.renderEnd();
    }

    /** Applies to every branch (elytra skin, cape, default texture), so a CIT elytra also wins over capes, as in CIT Resewn. */
    @ModifyVariable(method = RENDER, at = @At("STORE"))
    private ResourceLocation freshcit$wings(ResourceLocation texture) {
        return freshcit$texture != null ? freshcit$texture : texture;
    }
}

package com.solarbiscuit.freshcit.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.solarbiscuit.freshcit.CitManager;
import com.solarbiscuit.freshcit.Glint;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Priority: applied after other mods' mixins, so the end hook also covers returns they add and every start gets its end. */
@Mixin(value = ElytraLayer.class, priority = 1500)
public abstract class ElytraLayerMixin {
    @Unique
    private static final String RENDER = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V";

    @Inject(method = RENDER, at = @At("HEAD"))
    private void freshcit$start(PoseStack pose, MultiBufferSource src, int light, LivingEntity entity, float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
        Glint.renderStart(entity.getItemBySlot(EquipmentSlot.CHEST), entity.level(), entity);
    }

    @Inject(method = RENDER, at = @At("RETURN"))
    private void freshcit$end(PoseStack pose, MultiBufferSource src, int light, LivingEntity entity, float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
        Glint.renderEnd();
    }

    /** Applies to every branch (elytra skin, cape, default texture), so a CIT elytra also wins over capes, as in CIT Resewn. */
    @ModifyVariable(method = RENDER, at = @At("STORE"))
    private ResourceLocation freshcit$wings(ResourceLocation texture, PoseStack pose, MultiBufferSource src, int light, LivingEntity entity) {
        ResourceLocation cit = CitManager.elytraTexture(entity.getItemBySlot(EquipmentSlot.CHEST), entity);
        return cit != null ? cit : texture;
    }
}

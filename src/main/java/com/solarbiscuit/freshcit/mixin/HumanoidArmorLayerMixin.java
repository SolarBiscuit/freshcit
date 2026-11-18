package com.solarbiscuit.freshcit.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.solarbiscuit.freshcit.CitManager;
import com.solarbiscuit.freshcit.Glint;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HumanoidArmorLayer.class)
public abstract class HumanoidArmorLayerMixin<T extends LivingEntity, M extends HumanoidModel<T>, A extends HumanoidModel<T>> {
    @Inject(method = "renderArmorPiece", at = @At("HEAD"))
    private void freshcit$pieceStart(PoseStack pose, MultiBufferSource src, T entity, EquipmentSlot slot, int light, A model, CallbackInfo ci) {
        Glint.renderStart(entity.getItemBySlot(slot), entity.level(), entity);
    }

    @Inject(method = "renderArmorPiece", at = @At("RETURN"))
    private void freshcit$pieceEnd(PoseStack pose, MultiBufferSource src, T entity, EquipmentSlot slot, int light, A model, CallbackInfo ci) {
        Glint.renderEnd();
    }

    /** Forge's texture hook: the stack passed here is the one actually drawn (cosmetic armor mods swap it in). */
    @Inject(method = "getArmorResource", at = @At("RETURN"), cancellable = true, remap = false)
    private void freshcit$texture(Entity entity, ItemStack stack, EquipmentSlot slot, String type, CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation texture = CitManager.armorTexture(stack, entity, cir.getReturnValue());
        if (texture != null) cir.setReturnValue(texture);
    }

    @Inject(method = "renderGlint(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/model/HumanoidModel;)V",
            at = @At("HEAD"), cancellable = true)
    private void freshcit$glint(PoseStack pose, MultiBufferSource src, int light, A model, CallbackInfo ci) {
        if (Glint.armorGlint(pose, src, light, model)) ci.cancel();
    }
}

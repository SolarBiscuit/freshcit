package com.solarbiscuit.freshcit.mixin.neoforge;

import com.mojang.blaze3d.vertex.PoseStack;
import com.solarbiscuit.freshcit.Glint;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * NeoForge keeps vanilla's renderArmorPiece and renderGlint, but the game calls the longer overloads it added.
 * Priority: applied after other mods' mixins, so the end hook also covers returns they add and every start gets its end.
 */
@Mixin(value = HumanoidArmorLayer.class, priority = 1500)
public abstract class HumanoidArmorLayerMixin {
    @Unique
    private static final String PIECE = "renderArmorPiece(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
            + "Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;ILnet/minecraft/client/model/HumanoidModel;FFFFFF)V";

    @Inject(method = PIECE, at = @At("HEAD"))
    private void freshcit$pieceStart(PoseStack pose, MultiBufferSource src, LivingEntity entity, EquipmentSlot slot, int light, HumanoidModel<?> model,
                                     float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
        Glint.renderStart(entity.getItemBySlot(slot), entity.level(), entity);
    }

    @Inject(method = PIECE, at = @At("RETURN"))
    private void freshcit$pieceEnd(CallbackInfo ci) {
        Glint.renderEnd();
    }

    @Inject(method = "renderGlint(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/model/Model;)V",
            at = @At("HEAD"), cancellable = true)
    private void freshcit$glint(PoseStack pose, MultiBufferSource src, int light, Model model, CallbackInfo ci) {
        if (Glint.armorGlint(pose, src, light, model)) ci.cancel();
    }
}

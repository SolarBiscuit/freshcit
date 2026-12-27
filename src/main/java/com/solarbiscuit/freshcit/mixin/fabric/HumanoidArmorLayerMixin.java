package com.solarbiscuit.freshcit.mixin.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.solarbiscuit.freshcit.CitManager;
import com.solarbiscuit.freshcit.Glint;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if >=1.21 {
/*import org.spongepowered.asm.mixin.injection.ModifyVariable;
*///?} else {
import net.minecraft.world.item.ArmorItem;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//?}

/**
 * Vanilla's armor texture methods do not get the stack, so it is noted when the piece starts.
 * Priority: applied after other mods' mixins, so the end hook also covers returns they add and every start gets its end.
 */
@Mixin(value = HumanoidArmorLayer.class, priority = 1500)
public abstract class HumanoidArmorLayerMixin {
    @Unique
    private ItemStack freshcit$stack = ItemStack.EMPTY;
    @Unique
    private LivingEntity freshcit$entity;

    @Inject(method = "renderArmorPiece", at = @At("HEAD"))
    private void freshcit$pieceStart(PoseStack pose, MultiBufferSource src, LivingEntity entity, EquipmentSlot slot, int light, HumanoidModel<?> model, CallbackInfo ci) {
        freshcit$stack = entity.getItemBySlot(slot);
        freshcit$entity = entity;
        Glint.renderStart(freshcit$stack, entity.level(), entity);
    }

    @Inject(method = "renderArmorPiece", at = @At("RETURN"))
    private void freshcit$pieceEnd(CallbackInfo ci) {
        freshcit$stack = ItemStack.EMPTY;
        freshcit$entity = null;
        Glint.renderEnd();
    }

    //? if >=1.21 {
    /*@ModifyVariable(method = "renderModel", at = @At("HEAD"), argsOnly = true)
    private ResourceLocation freshcit$texture(ResourceLocation vanilla) {
        ResourceLocation texture = CitManager.armorTexture(freshcit$stack, freshcit$entity, vanilla);
        return texture != null ? texture : vanilla;
    }
    *///?} else {
    @Inject(method = "getArmorLocation", at = @At("RETURN"), cancellable = true)
    private void freshcit$texture(ArmorItem item, boolean inner, String overlay, CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation texture = CitManager.armorTexture(freshcit$stack, freshcit$entity, cir.getReturnValue());
        if (texture != null) cir.setReturnValue(texture);
    }
    //?}

    @Inject(method = "renderGlint", at = @At("HEAD"), cancellable = true)
    private void freshcit$glint(PoseStack pose, MultiBufferSource src, int light, HumanoidModel<?> model, CallbackInfo ci) {
        if (Glint.armorGlint(pose, src, light, model)) ci.cancel();
    }
}

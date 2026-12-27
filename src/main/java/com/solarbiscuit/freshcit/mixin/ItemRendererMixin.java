package com.solarbiscuit.freshcit.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.solarbiscuit.freshcit.CitManager;
import com.solarbiscuit.freshcit.Glint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Priority: applied after other mods' mixins, so the end hook also covers returns they add and every start gets its end. */
@Mixin(value = ItemRenderer.class, priority = 1500)
public abstract class ItemRendererMixin {
    @Unique
    private ItemStack freshcit$stack;

    /**
     * Replaces the resolved model (the second BakedModel local) after vanilla's lookup, so mods that supply their own
     * model at HEAD keep working. A @ModifyVariable allocates nothing per call, unlike a cancellable @Inject.
     */
    @ModifyVariable(method = "getModel", at = @At("STORE"), ordinal = 1)
    private BakedModel freshcit$model(BakedModel resolved, ItemStack stack, Level level, LivingEntity entity, int seed) {
        Glint.noteHolder(stack, level, entity);
        BakedModel model = CitManager.itemModel(stack, level, entity, seed);
        return model != null ? model : resolved;
    }

    /**
     * Kept tiny on purpose: these run for every item drawn, and benchmarks showed that pulling the full glint bookkeeping
     * into render() made vanilla's own item rendering ~15% slower. Only stacks that can get a custom glint pay for it.
     */
    @Inject(method = "render", at = @At("HEAD"))
    private void freshcit$renderStart(ItemStack stack, ItemDisplayContext display, boolean leftHand, PoseStack pose, MultiBufferSource src,
                                      int light, int overlay, BakedModel model, CallbackInfo ci) {
        freshcit$stack = stack;
        Glint.renderStart(stack);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void freshcit$renderEnd(ItemStack stack, ItemDisplayContext display, boolean leftHand, PoseStack pose, MultiBufferSource src,
                                    int light, int overlay, BakedModel model, CallbackInfo ci) {
        freshcit$stack = null;
        Glint.renderEnd();
    }

    /** Tridents and spyglasses swap to their inventory model in GUI, on the ground and in item frames; use the CIT model there too. */
    @ModifyVariable(method = "render", argsOnly = true, at = @At(value = "INVOKE_ASSIGN",
            target = "Lnet/minecraft/client/resources/model/ModelManager;getModel(Lnet/minecraft/client/resources/model/ModelResourceLocation;)Lnet/minecraft/client/resources/model/BakedModel;"))
    private BakedModel freshcit$flatModel(BakedModel model) {
        ItemStack stack = freshcit$stack;
        if (stack == null || !stack.is(Items.TRIDENT) && !stack.is(Items.SPYGLASS)) return model;
        BakedModel cit = CitManager.itemModel(stack, null, null, 0);
        return cit != null ? cit : model;
    }

    //? if >=1.21 {
    /*@Inject(method = "getArmorFoilBuffer", at = @At("RETURN"), cancellable = true)
    private static void freshcit$armorFoil(MultiBufferSource src, RenderType type, boolean glint, CallbackInfoReturnable<VertexConsumer> cir) {
        VertexConsumer vc = Glint.foilBuffer(src, type, Glint.ARMOR_ENTITY, cir.getReturnValue(), null);
        if (vc != null) cir.setReturnValue(vc);
    }
    *///?} else {
    @Inject(method = "getArmorFoilBuffer", at = @At("RETURN"), cancellable = true)
    private static void freshcit$armorFoil(MultiBufferSource src, RenderType type, boolean solid, boolean glint, CallbackInfoReturnable<VertexConsumer> cir) {
        VertexConsumer vc = Glint.foilBuffer(src, type, solid ? Glint.ARMOR : Glint.ARMOR_ENTITY, cir.getReturnValue(), null);
        if (vc != null) cir.setReturnValue(vc);
    }

    @Inject(method = "getCompassFoilBufferDirect", at = @At("RETURN"), cancellable = true)
    private static void freshcit$compassFoilDirect(MultiBufferSource src, RenderType type, PoseStack.Pose pose, CallbackInfoReturnable<VertexConsumer> cir) {
        VertexConsumer vc = Glint.foilBuffer(src, type, Glint.ITEM_DIRECT, cir.getReturnValue(), pose);
        if (vc != null) cir.setReturnValue(vc);
    }
    //?}

    @Inject(method = "getCompassFoilBuffer", at = @At("RETURN"), cancellable = true)
    private static void freshcit$compassFoil(MultiBufferSource src, RenderType type, PoseStack.Pose pose, CallbackInfoReturnable<VertexConsumer> cir) {
        VertexConsumer vc = Glint.foilBuffer(src, type, Glint.ITEM, cir.getReturnValue(), pose);
        if (vc != null) cir.setReturnValue(vc);
    }

    @Inject(method = "getFoilBuffer", at = @At("RETURN"), cancellable = true)
    private static void freshcit$foil(MultiBufferSource src, RenderType type, boolean solid, boolean glint, CallbackInfoReturnable<VertexConsumer> cir) {
        int kind = Minecraft.useShaderTransparency() && type == Sheets.translucentItemSheet() ? Glint.TRANSLUCENT : solid ? Glint.ITEM : Glint.ENTITY;
        VertexConsumer vc = Glint.foilBuffer(src, type, kind, cir.getReturnValue(), null);
        if (vc != null) cir.setReturnValue(vc);
    }

    @Inject(method = "getFoilBufferDirect", at = @At("RETURN"), cancellable = true)
    private static void freshcit$foilDirect(MultiBufferSource src, RenderType type, boolean solid, boolean glint, CallbackInfoReturnable<VertexConsumer> cir) {
        VertexConsumer vc = Glint.foilBuffer(src, type, solid ? /*? if >=1.21 {*//*Glint.ITEM*//*?} else {*/Glint.ITEM_DIRECT/*?}*/ : Glint.ENTITY_DIRECT, cir.getReturnValue(), null);
        if (vc != null) cir.setReturnValue(vc);
    }
}

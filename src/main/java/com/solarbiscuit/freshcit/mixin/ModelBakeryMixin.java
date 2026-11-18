package com.solarbiscuit.freshcit.mixin;

import com.solarbiscuit.freshcit.CitManager;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ModelBakery.class)
public abstract class ModelBakeryMixin {
    /** CIT models live outside models/ and are prepared by the loader; they are requested by their freshcit: marker id. */
    @Inject(method = "loadBlockModel", at = @At("HEAD"), cancellable = true)
    private void freshcit$citModel(ResourceLocation id, CallbackInfoReturnable<BlockModel> cir) {
        BlockModel model = CitManager.unbaked(id);
        if (model != null) cir.setReturnValue(model);
    }
}

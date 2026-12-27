package com.solarbiscuit.freshcit.mixin.fabric;

import com.solarbiscuit.freshcit.CitManager;
import net.fabricmc.fabric.api.client.model.loading.v1.FabricBakedModelManager;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelManager.class)
public abstract class ModelManagerMixin {
    @Shadow
    public abstract BakedModel getMissingModel();

    /** The reload's models are in place; fetch the CIT ones registered through Fabric API. */
    @Inject(method = "apply", at = @At("RETURN"))
    private void freshcit$baked(CallbackInfo ci) {
        FabricBakedModelManager models = (FabricBakedModelManager) this;
        CitManager.baked(id -> {
            BakedModel m = models.getModel(id);
            return m == getMissingModel() ? null : m;
        });
        CitManager.activate();
    }
}

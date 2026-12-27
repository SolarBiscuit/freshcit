//? if >=1.21 {
/*package com.solarbiscuit.freshcit.mixin;

import com.solarbiscuit.freshcit.compat.ItemData;
import net.minecraft.core.component.PatchedDataComponentMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Counts changes to a stack's components, so cached CIT results are dropped at once. Every method that changes the map
// calls ensureMapOwnership first.
@Mixin(PatchedDataComponentMap.class)
public abstract class PatchedDataComponentMapMixin implements ItemData.Versioned {
    @Unique
    private int freshcit$version;

    @Override
    public int freshcit$version() {
        return freshcit$version;
    }

    @Inject(method = "ensureMapOwnership", at = @At("HEAD"))
    private void freshcit$changed(CallbackInfo ci) {
        freshcit$version++;
    }
}
*///?}

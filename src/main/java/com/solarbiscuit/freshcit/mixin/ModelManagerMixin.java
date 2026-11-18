package com.solarbiscuit.freshcit.mixin;

import com.solarbiscuit.freshcit.CitManager;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Mixin(ModelManager.class)
public abstract class ModelManagerMixin {
    /** Starts reading CITs alongside vanilla's own model and atlas loading for this reload. */
    @Inject(method = "reload", at = @At("HEAD"))
    private void freshcit$reload(PreparableReloadListener.PreparationBarrier barrier, ResourceManager rm, ProfilerFiller prepProfiler,
                                 ProfilerFiller applyProfiler, Executor background, Executor game, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        CitManager.beginReload(rm, background);
    }
}

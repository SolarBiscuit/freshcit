package com.solarbiscuit.freshcit.mixin.forge;

import com.solarbiscuit.freshcit.CitManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Elytra Slot draws elytras worn in its Curios slot with its own layer; its result record hands out the texture. Skipped when the mod is absent. */
@Pseudo
@Mixin(targets = "com.illusivesoulworks.elytraslot.client.ElytraRenderResult", remap = false)
public abstract class ElytraSlotCompatMixin {
    @Shadow
    public abstract ItemStack stack();

    @Inject(method = "texture", at = @At("RETURN"), cancellable = true, require = 0)
    private void freshcit$texture(CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation texture = CitManager.elytraTexture(stack(), null);
        if (texture != null) cir.setReturnValue(texture);
    }
}

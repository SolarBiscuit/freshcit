package com.solarbiscuit.freshcit.mixin.neoforge;

import com.solarbiscuit.freshcit.CitManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.ClientHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientHooks.class)
public abstract class ClientHooksMixin {
    /** NeoForge's texture hook: the stack passed here is the one actually drawn (cosmetic armor mods swap it in). */
    @Inject(method = "getArmorTexture", at = @At("RETURN"), cancellable = true)
    private static void freshcit$texture(Entity entity, ItemStack stack, ArmorMaterial.Layer layer, boolean inner, EquipmentSlot slot, CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation texture = CitManager.armorTexture(stack, entity, cir.getReturnValue());
        if (texture != null) cir.setReturnValue(texture);
    }
}

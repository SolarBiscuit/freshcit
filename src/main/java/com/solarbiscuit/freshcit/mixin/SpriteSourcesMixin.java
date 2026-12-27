package com.solarbiscuit.freshcit.mixin;

import com.solarbiscuit.freshcit.CitSprites;
import com.solarbiscuit.freshcit.Ext;
import com.solarbiscuit.freshcit.FreshCIT;
//? if >=1.21 {
/*import net.minecraft.client.renderer.texture.atlas.SpriteSourceList;
*///?} else {
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
//?}
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** The class that lists an atlas's texture sources; 1.21 renamed it. */
//? if >=1.21 {
/*@Mixin(SpriteSourceList.class)
*///?} else {
@Mixin(SpriteResourceLoader.class)
//?}
public abstract class SpriteSourcesMixin implements Ext.Sources {
    @Shadow
    @Final
    private List<SpriteSource> sources;

    @Override
    public List<SpriteSource> freshcit$sources() {
        return sources;
    }

    /** Adds the CIT texture source to the block atlas, the atlas item models draw from. */
    @Inject(method = "load", at = @At("RETURN"))
    private static void freshcit$addCitSource(ResourceManager rm, ResourceLocation atlas,
            CallbackInfoReturnable</*? if >=1.21 {*//*SpriteSourceList*//*?} else {*/SpriteResourceLoader/*?}*/> cir) {
        if (!"blocks".equals(atlas.getPath()) || !"minecraft".equals(atlas.getNamespace())) return;
        try {
            ((Ext.Sources) cir.getReturnValue()).freshcit$sources().add(new CitSprites());
        } catch (UnsupportedOperationException e) {
            FreshCIT.LOG.error("Block atlas sources were made immutable by another mod; CIT item textures will be missing");
        }
    }
}

package com.solarbiscuit.freshcit;

import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * Block atlas source for the textures item CITs use. Only referenced textures are stitched, so armor, elytra and glint
 * textures that live in the same cit folders never take atlas space. The loader already found each file, so nothing
 * is looked up again here.
 */
public final class CitSprites implements SpriteSource {
    @Override
    public void run(ResourceManager rm, Output out) {
        CitLoader.Result r = CitManager.result(rm);
        if (r != null) r.sprites.forEach(out::add);
    }

    @Override
    public SpriteSourceType type() {
        // Never serialized: this source is added in code, not read from an atlas json.
        return null;
    }
}

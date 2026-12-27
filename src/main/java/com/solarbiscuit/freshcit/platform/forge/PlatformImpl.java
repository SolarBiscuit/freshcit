package com.solarbiscuit.freshcit.platform.forge;

import com.solarbiscuit.freshcit.platform.Platform;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.file.Path;

public final class PlatformImpl implements Platform {
    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }
}

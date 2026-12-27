package com.solarbiscuit.freshcit.platform.neoforge;

import com.solarbiscuit.freshcit.platform.Platform;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;

public final class PlatformImpl implements Platform {
    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }
}

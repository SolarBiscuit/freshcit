package com.solarbiscuit.freshcit.platform.fabric;

import com.solarbiscuit.freshcit.platform.Platform;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;

public final class PlatformImpl implements Platform {
    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }
}

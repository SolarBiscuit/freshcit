package com.solarbiscuit.freshcit.platform;

import java.nio.file.Path;
import java.util.ServiceLoader;

/**
 * What shared code asks of the mod loader. Each loader has a PlatformImpl in its own package, named in the jar's
 * META-INF/services. Only code in {@code platform.<loader>} and {@code mixin.<loader>} may use a loader's classes; the
 * checkLoaderImports build task enforces it.
 */
public interface Platform {
    Platform INSTANCE = ServiceLoader.load(Platform.class, Platform.class.getClassLoader()).findFirst()
            .orElseThrow(() -> new IllegalStateException("FreshCIT jar has no platform service"));

    Path configDir();
}

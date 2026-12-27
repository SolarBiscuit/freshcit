package com.solarbiscuit.freshcit;

import com.solarbiscuit.freshcit.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared entry point. The loaders' own ones are in {@code platform.<loader>}. */
public final class FreshCIT {
    private FreshCIT() {}

    public static final String MOD_ID = "freshcit";
    public static final Logger LOG = LoggerFactory.getLogger("FreshCIT");

    /** Runs every client tick; set by the dev tools only. */
    public static Runnable devTick;
    private static volatile boolean warnings = true; // logWarnings as of the current reload

    /** Called by the loader's entry point, on clients only. */
    public static void init() {
        String dev = Boolean.getBoolean("freshcit.packcheck") ? "PackCheck" : Boolean.getBoolean("freshcit.selftest") ? "SelfTest"
                : System.getProperty("freshcit.bench") != null ? "Bench" : null;
        if (dev == null) return;
        try {
            Class.forName("com.solarbiscuit.freshcit.dev." + dev).getMethod("init").invoke(null);
        } catch (ReflectiveOperationException e) {
            LOG.error("Dev tool unavailable (release jar)", e);
        }
    }

    public static void clientTick() {
        CitManager.clientTick();
        if (devTick != null) devTick.run();
    }

    /** The config switches, read once per reload. */
    static boolean[] switches() {
        boolean[] on = Config.read(Platform.INSTANCE.configDir().resolve(MOD_ID + "-client.toml"));
        warnings = on[Config.WARNINGS];
        return on;
    }

    static void warn(String msg, Object... args) {
        if (warnings) LOG.warn(msg, args);
    }
}

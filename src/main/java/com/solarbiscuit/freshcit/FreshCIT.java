package com.solarbiscuit.freshcit;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;

@Mod(FreshCIT.MOD_ID)
public final class FreshCIT {
    public static final String MOD_ID = "freshcit";
    public static final Logger LOG = LoggerFactory.getLogger("FreshCIT");

    public static final ForgeConfigSpec.BooleanValue ENABLED, ITEMS, ARMOR, ELYTRA, ENCHANTMENTS, WARNINGS;
    static final ForgeConfigSpec SPEC;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Changes apply on the next resource reload (F3+T).");
        ENABLED = b.comment("Master switch for all CIT features.").define("enabled", true);
        ITEMS = b.comment("type=item: replacement item models and textures.").define("items", true);
        ARMOR = b.comment("type=armor: replacement worn armor textures.").define("armor", true);
        ELYTRA = b.comment("type=elytra: replacement worn elytra textures.").define("elytra", true);
        ENCHANTMENTS = b.comment("type=enchantment: custom enchantment glints.").define("enchantments", true);
        WARNINGS = b.comment("Log a line for every CIT a resource pack gets wrong.").define("logWarnings", true);
        SPEC = b.build();
    }

    public FreshCIT() {
        // Nothing runs on a dedicated server: the mixins are client-only and no listeners are added.
        if (FMLEnvironment.dist != Dist.CLIENT) return;
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, SPEC);
        CitManager.init(FMLJavaModLoadingContext.get().getModEventBus());
        String dev = Boolean.getBoolean("freshcit.selftest") ? "SelfTest" : System.getProperty("freshcit.bench") != null ? "Bench" : null;
        if (dev != null) {
            try {
                Class.forName("com.solarbiscuit.freshcit.dev." + dev).getMethod("init").invoke(null);
            } catch (ReflectiveOperationException e) {
                LOG.error("Dev tool unavailable (release jar)", e);
            }
        }
    }

    /** {enabled, items, armor, elytra, enchantments}, read once per reload. */
    static boolean[] switches() {
        ForgeConfigSpec.BooleanValue[] values = {ENABLED, ITEMS, ARMOR, ELYTRA, ENCHANTMENTS};
        boolean[] out = new boolean[values.length];
        try {
            for (int i = 0; i < values.length; i++) out[i] = values[i].get();
        } catch (IllegalStateException notLoadedYet) {
            // Modpacks often start the first resource reload before Forge loads client configs: read the file itself.
            Path file = FMLPaths.CONFIGDIR.get().resolve(MOD_ID + "-client.toml");
            try (CommentedFileConfig c = CommentedFileConfig.of(file)) {
                if (Files.exists(file)) c.load();
                for (int i = 0; i < values.length; i++)
                    out[i] = !(c.get(values[i].getPath()) instanceof Boolean b) || b;
            } catch (RuntimeException e) {
                java.util.Arrays.fill(out, true);
            }
        }
        return out;
    }

    static void warn(String msg, Object... args) {
        boolean log;
        try {
            log = WARNINGS.get();
        } catch (IllegalStateException notLoadedYet) {
            log = true;
        }
        if (log) LOG.warn(msg, args);
    }
}

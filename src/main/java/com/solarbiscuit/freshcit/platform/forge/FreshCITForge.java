package com.solarbiscuit.freshcit.platform.forge;

import com.google.gson.JsonObject;
import com.solarbiscuit.freshcit.CitManager;
import com.solarbiscuit.freshcit.FreshCIT;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.InterModComms;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

import java.util.Map;
import java.util.function.Function;

@Mod(FreshCIT.MOD_ID)
public final class FreshCITForge {
    public FreshCITForge() {
        // Nothing runs on a dedicated server: the mixins are client-only and no listeners are added.
        if (FMLEnvironment.dist == Dist.CLIENT) Client.init(FMLJavaModLoadingContext.get().getModEventBus());
    }

    private static final class Client {
        static void init(IEventBus bus) {
            bus.addListener((ModelEvent.RegisterAdditional e) -> CitManager.rootModels().forEach(e::register));
            // With ModernFix dynamic resources this map bakes on demand; otherwise the models were baked with the other top-level ones.
            bus.addListener((ModelEvent.ModifyBakingResult e) -> CitManager.baked(e.getModels()::get));
            bus.addListener((ModelEvent.BakingCompleted e) -> CitManager.activate());
            // For RatTest Driver, if installed: op freshcit:state. Without that mod nobody reads the message.
            bus.addListener((InterModEnqueueEvent e) -> InterModComms.sendTo("rattest", "register_op", () -> Map.of(
                    "name", "state", "help", "the CITs in use and what the last reload could not load",
                    "handler", (Function<JsonObject, JsonObject>) args -> CitManager.report())));
            FreshCIT.init();
        }
    }
}

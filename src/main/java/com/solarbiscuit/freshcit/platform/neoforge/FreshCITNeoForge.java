package com.solarbiscuit.freshcit.platform.neoforge;

import com.solarbiscuit.freshcit.CitManager;
import com.solarbiscuit.freshcit.FreshCIT;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ModelEvent;

/** Not even constructed on a dedicated server. */
@Mod(value = FreshCIT.MOD_ID, dist = Dist.CLIENT)
public final class FreshCITNeoForge {
    public FreshCITNeoForge(IEventBus bus) {
        bus.addListener((ModelEvent.RegisterAdditional e) -> CitManager.rootModels().forEach(id -> e.register(ModelResourceLocation.standalone(id))));
        bus.addListener((ModelEvent.ModifyBakingResult e) -> CitManager.baked(id -> e.getModels().get(ModelResourceLocation.standalone(id))));
        bus.addListener((ModelEvent.BakingCompleted e) -> CitManager.activate());
        FreshCIT.init();
    }
}

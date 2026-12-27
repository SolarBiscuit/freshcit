package com.solarbiscuit.freshcit.platform.fabric;

import com.solarbiscuit.freshcit.CitManager;
import com.solarbiscuit.freshcit.FreshCIT;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.model.loading.v1.PreparableModelLoadingPlugin;

/** The baked models are picked up by the Fabric ModelManagerMixin: Fabric API has no event after a reload's bake. */
public final class FreshCITFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        PreparableModelLoadingPlugin.register(CitManager::beginReload, (cits, context) -> context.addModels(CitManager.rootModels()));
        FreshCIT.init();
    }
}

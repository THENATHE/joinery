package com.thenathe.joinery.client;

import net.minecraft.client.resources.model.ClientItemInfoLoader;

public final class GeneratedItems {
    private GeneratedItems() {}

    /** Adds item definitions for the generated shapes to the ones read from resource packs. */
    public static ClientItemInfoLoader.LoadedClientInfos addTo(ClientItemInfoLoader.LoadedClientInfos loaded) {
        return new ClientItemInfoLoader.LoadedClientInfos(ShapeItemModel.withGeneratedItems(loaded.contents()));
    }
}

package com.thenathe.joinery.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thenathe.joinery.client.GeneratedItems;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.resources.model.ClientItemInfoLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientItemInfoLoader.class)
abstract class ClientItemInfoLoaderMixin {
    @ModifyReturnValue(method = "scheduleLoad", at = @At("RETURN"))
    private static CompletableFuture<ClientItemInfoLoader.LoadedClientInfos> joinery$addGeneratedItems(
            CompletableFuture<ClientItemInfoLoader.LoadedClientInfos> loading) {
        return loading.thenApply(GeneratedItems::addTo);
    }
}

package com.thenathe.joinery.cells.mixin;

import com.thenathe.joinery.cells.CellStorage;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerChunkCache.class)
abstract class ServerChunkCacheMixin {
    @Shadow @Final private ServerLevel level;

    /** Chunks are unloaded and saved in here, so what has changed since the last tick goes into them first. */
    @Inject(method = "tick(Ljava/util/function/BooleanSupplier;Z)V", at = @At("HEAD"))
    private void joinery$writeSpaces(BooleanSupplier haveTime, boolean tickChunks, CallbackInfo callback) {
        CellStorage.write(level);
    }
}

package com.thenathe.joinery.cells.mixin;

import com.thenathe.joinery.cells.CellChanges;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A button that isn't the block in the world still gets the tick that lets it spring back. */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    @Inject(method = "tickBlock", at = @At("HEAD"), cancellable = true)
    private void joinery$tickPiece(BlockPos pos, Block type, CallbackInfo callback) {
        ServerLevel level = (ServerLevel) (Object) this;
        if (CellChanges.tickPiece(level, pos, type)) {
            callback.cancel();
        }
    }
}

package com.thenathe.joinery.cells.mixin;

import com.thenathe.joinery.cells.CellStore;
import com.thenathe.joinery.cells.Cells;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    @Shadow @Final private Level level;

    /** A chunk the client is sent again has all its blocks replaced at once. */
    @Inject(method = "replaceWithPacketData", at = @At("RETURN"))
    private void joinery$noticeNewBlocks(CallbackInfo callback) {
        CellStore.changed();
    }

    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void joinery$noticeChange(BlockPos pos, BlockState state, int flags, CallbackInfoReturnable<BlockState> callback) {
        if (callback.getReturnValue() != null) {
            CellStore.changed();
        }
        if (level instanceof ServerLevel serverLevel) {
            Cells.onBlockChanged(serverLevel, pos, callback.getReturnValue(), state);
        }
    }
}

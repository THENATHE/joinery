package com.thenathe.joinery.cells.mixin;

import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.CellStore;
import com.thenathe.joinery.cells.MiniRedstone;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Level.class)
abstract class LevelMixin implements CellLevel {
    @Unique private final CellStore joinery$cells = new CellStore();

    @Override
    public CellStore joinery$cells() {
        return joinery$cells;
    }

    /** The game tells its own comparators when a container beside them changes; the small ones hear it here. */
    @Inject(method = "updateNeighbourForOutputSignal", at = @At("HEAD"))
    private void joinery$tellSmallComparators(BlockPos pos, Block changed, CallbackInfo callback) {
        if ((Object) this instanceof ServerLevel level) {
            MiniRedstone.containerChanged(level, pos);
        }
    }
}

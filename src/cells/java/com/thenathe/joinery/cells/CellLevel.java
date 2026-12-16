package com.thenathe.joinery.cells;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;

/** Added to every level, and to the region mobs path through. */
public interface CellLevel {
    CellStore joinery$cells();

    static CellStore of(BlockGetter level) {
        return ((CellLevel) level).joinery$cells();
    }

    /** The cell at a position, or null when there is none or this view of the world has no cells. */
    static Cell find(BlockGetter level, BlockPos pos) {
        return level instanceof CellLevel cells ? cells.joinery$cells().get(pos) : null;
    }
}

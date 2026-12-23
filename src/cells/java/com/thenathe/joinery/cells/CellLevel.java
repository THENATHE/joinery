package com.thenathe.joinery.cells;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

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

    /** The block at a place, or null when it isn't loaded. Asking the level itself for such a block would load it. */
    static BlockState loadedBlock(ServerLevel level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos)) {
            return null;
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        return chunk == null ? null : chunk.getBlockState(pos);
    }

    /** How bright the brightest piece at a position is, given how bright the block in the world is. */
    static int lightAt(BlockGetter level, long pos, int hostLight) {
        Cell cell = level instanceof CellLevel cells ? cells.joinery$cells().get(pos) : null;
        return cell == null ? hostLight : Math.max(hostLight, cell.partsLight());
    }
}

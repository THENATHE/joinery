package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.Piece;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class PieceLooks {
    private PieceLooks() {}

    /** How far a space's host is drawn from its corner: its slot, or the block's usual offset when it isn't shared. */
    public static Vec3 hostOffset(BlockPos pos, BlockState state, Vec3 usual) {
        Cell cell = ClientCells.get(pos);
        if (cell == null) {
            return usual;
        }
        Piece host = cell.host(state);
        return new Vec3(host.dx() / 16.0, host.dy() / 16.0, host.dz() / 16.0);
    }
}

package com.thenathe.joinery.cells;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Redstone power from pieces that aren't the block in the world. The game asks the block at a place for its signal;
 * a lever or button standing beside it in the same space answers through here.
 */
public final class CellSignals {
    /** Set while a piece is asked, so the question doesn't come back here for the whole space. */
    private static final ThreadLocal<Boolean> ASKING_PIECE = ThreadLocal.withInitial(() -> false);

    private CellSignals() {}

    /** The strongest signal the other pieces give in a direction, or zero. */
    public static int ofParts(BlockGetter level, BlockPos pos, Direction direction, boolean direct) {
        if (ASKING_PIECE.get()) {
            return 0;
        }
        Cell cell = CellLevel.find(level, pos);
        if (cell == null) {
            return 0;
        }
        int strongest = 0;
        ASKING_PIECE.set(true);
        try {
            for (Piece part : cell.parts()) {
                BlockState state = part.state();
                // Quarter-size redstone answers through the port, by where each piece lies.
                if (state.isSignalSource() && !Mini.is(part)) {
                    strongest = Math.max(strongest, direct ? state.getDirectSignal(level, pos, direction) : state.getSignal(level, pos, direction));
                }
            }
        } finally {
            ASKING_PIECE.set(false);
        }
        return strongest;
    }

    /** The strongest signal the other pieces give to the dust lying in their own space. */
    public static int intoOwnSpace(BlockGetter level, BlockPos pos) {
        int strongest = 0;
        for (Direction direction : Direction.values()) {
            strongest = Math.max(strongest, ofParts(level, pos, direction, false));
        }
        return strongest;
    }
}

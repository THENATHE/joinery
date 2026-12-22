package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.Piece;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Flames, smoke and sparks in a shared space: every piece gives its own, where it stands or hangs. */
public final class PieceEffects {
    /** How far the piece whose effects are being made is from the middle of its space. Only the client's thread uses it. */
    private static Vec3 moved = Vec3.ZERO;

    private PieceEffects() {}

    public static void animate(BlockPos pos, BlockState host, Consumer<BlockState> effects) {
        Cell cell = ClientCells.get(pos);
        if (cell == null) {
            effects.accept(host);
            return;
        }
        for (Piece piece : cell.pieces(host)) {
            if (Mini.is(piece)) {
                continue;
            }
            moved = new Vec3(piece.dx() / 16.0, piece.dy() / 16.0, piece.dz() / 16.0);
            try {
                effects.accept(piece.state());
            } finally {
                moved = Vec3.ZERO;
            }
        }
    }

    public static Vec3 moved() {
        return moved;
    }
}

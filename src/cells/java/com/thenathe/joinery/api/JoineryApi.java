package com.thenathe.joinery.api;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.PieceDrawing;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What other mods may ask Joinery. Every call works on the client and the server and from any thread, and changes
 * nothing. Calls here are only ever added to, never changed or removed, so a newer Joinery keeps working with an
 * older caller.
 *
 * <p>The world stores one block of a shared space, its host; the others are Joinery's. The calls take the host from
 * the caller, so a worker with its own copy of a chunk section never has to read the live level.
 */
public final class JoineryApi {
    private JoineryApi() {}

    /** Every block in a shared space, the host first, or an empty list when the block there is an ordinary one. */
    public static List<SharedPiece> piecesAt(Level level, BlockPos pos, BlockState host) {
        Cell cell = CellLevel.find(level, pos);
        if (cell == null) {
            return List.of();
        }
        List<SharedPiece> pieces = new ArrayList<>();
        for (Piece piece : cell.pieces(host)) {
            pieces.add(new SharedPiece(piece.state(), piece.dx() / 16f, piece.dy() / 16f, piece.dz() / 16f, pieces.isEmpty()));
        }
        return List.copyOf(pieces);
    }

    /** The outline of everything in a shared space together, or null when the block there is an ordinary one. */
    public static VoxelShape outlineAt(Level level, BlockPos pos, BlockState host) {
        Cell cell = CellLevel.find(level, pos);
        return cell == null ? null : cell.outline(host);
    }

    /** Layers of real snow Joinery keeps in a shared space, 1 to 8, or 0 for none. */
    public static int snowLayersAt(Level level, BlockPos pos) {
        Cell cell = CellLevel.find(level, pos);
        if (cell == null) {
            return 0;
        }
        return cell.parts().stream().filter(part -> part.state().getBlock() instanceof SnowLayerBlock)
                .mapToInt(part -> part.state().getValue(SnowLayerBlock.LAYERS)).max().orElse(0);
    }

    /**
     * True on this thread while Joinery draws one piece of a shared space through that block's own model. A mod that
     * wraps block models to add something once per space should add nothing then: its wrapper round the host's model
     * runs as well, with this false.
     */
    public static boolean isDrawingPiece() {
        return PieceDrawing.isActive();
    }
}

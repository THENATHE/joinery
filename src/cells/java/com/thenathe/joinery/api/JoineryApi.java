package com.thenathe.joinery.api;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.PieceDrawing;
import com.thenathe.joinery.cells.RedstoneRule;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
 *
 * <p>A space with quarter-size redstone has an invisible host, {@link #isSmallRedstonePort the port}, and pieces that
 * {@link #sizeOf} tells apart from full-size ones.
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
        boolean resting = RedstoneRule.rests(level);
        for (Piece kept : cell.pieces(host)) {
            Piece piece = resting ? Mini.atRest(kept) : kept;
            pieces.add(new SharedPiece(piece.state(), piece.dx() / 16f, piece.dy() / 16f, piece.dz() / 16f, pieces.isEmpty()));
        }
        return List.copyOf(pieces);
    }

    /** The outline of everything in a shared space together, or null when the block there is an ordinary one. */
    public static VoxelShape outlineAt(Level level, BlockPos pos, BlockState host) {
        Cell cell = CellLevel.find(level, pos);
        return cell == null ? null : cell.outline(host);
    }

    /**
     * The outline of a shared space as it is in the world, or null when the block there is an ordinary one. Unlike
     * {@link #outlineAt} it has the rails between fences, panes and walls that stand in quarters. It looks at the
     * blocks around the space as well, so it is only for the thread that owns the level.
     */
    public static VoxelShape outlineWithRailsAt(Level level, BlockPos pos, BlockState host) {
        Cell cell = CellLevel.find(level, pos);
        return cell == null ? null : cell.outline(host, level, pos);
    }

    /**
     * How large a block of a shared space is drawn: 0.5 for quarter-size dust, repeaters and comparators, whose block
     * states are those of the full-size ones, and 1 for everything else. Half-size ones stand on the middle of their floor,
     * or of the surface that {@link #surfacesAt} names.
     */
    public static float sizeOf(SharedPiece piece) {
        int moved = (piece.x() != 0 ? 1 : 0) + (piece.y() != 0 ? 1 : 0) + (piece.z() != 0 ? 1 : 0);
        return moved >= 2 && Mini.canBeMini(piece.state()) ? 0.5f : 1;
    }

    /**
     * The side of the space each block of {@link #piecesAt} lies against, in the same order. Dust, repeaters and
     * comparators on a wall or ceiling have the block state they would have on the floor, and are drawn turned about
     * the middle of the space so that the floor comes to that side and north, on a wall, points up.
     */
    public static List<Direction> surfacesAt(Level level, BlockPos pos, BlockState host) {
        Cell cell = CellLevel.find(level, pos);
        return cell == null ? List.of() : cell.pieces(host).stream().map(Piece::heldFrom).toList();
    }

    /**
     * True for the block the world holds where a space has quarter-size redstone in it. It is the host of that space,
     * draws nothing and has no shape of its own: everything there is to see is among the other pieces.
     */
    public static boolean isSmallRedstonePort(BlockState state) {
        return Mini.isPort(state);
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

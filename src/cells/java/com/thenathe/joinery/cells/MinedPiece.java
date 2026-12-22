package com.thenathe.joinery.cells;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * The piece of a shared space that a player is mining. The block in the world stays what it is meanwhile, so a player
 * who gives up leaves nothing changed, and two players can mine two pieces of one space.
 */
public record MinedPiece(BlockPos pos, Piece piece) {
    /** What tells two pieces of the same block in the same place apart. Anything else may change while it is mined. */
    private static final List<Property<?>> PLACE = List.of(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.FACING, BlockStateProperties.ATTACH_FACE,
            BlockStateProperties.SLAB_TYPE, BlockStateProperties.HALF, BlockStateProperties.HANGING);

    /** The piece as it is now, or null when it is gone. A line may have another strength by now, or a torch gone out. */
    public Piece now(Level level) {
        BlockState host = level.getBlockState(pos);
        Cell cell = CellLevel.of(level).get(pos);
        List<Piece> pieces = cell == null ? List.of(new Piece(host, 0, 0, 0)) : cell.pieces(host);
        return pieces.contains(piece) ? piece : pieces.stream().filter(this::isSame).findFirst().orElse(null);
    }

    private boolean isSame(Piece other) {
        return isSame(pos, piece, other);
    }

    /** Whether two pieces are one block in one place, whatever else about it has changed. */
    static boolean isSame(BlockPos pos, Piece piece, Piece other) {
        return other.state().is(piece.state().getBlock()) && Spot.of(pos, piece).holds(other)
                && PLACE.stream().allMatch(property -> other.state().getOptionalValue(property).equals(piece.state().getOptionalValue(property)));
    }
}

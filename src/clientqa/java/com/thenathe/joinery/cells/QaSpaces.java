package com.thenathe.joinery.cells;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Builds shared spaces from a list of pieces, for circuits too large to click together. */
public final class QaSpaces {
    /** How far the middle of a quarter is from the middle of its space. */
    private static final int QUARTER = 4;

    private QaSpaces() {}

    /** Puts the pieces into a space as if they had been placed there one after the other. */
    public static void build(ServerLevel level, BlockPos pos, List<Piece> given) {
        List<Piece> pieces = new ArrayList<>(Mini.withPort(given));
        Piece host = pieces.stream().filter(piece -> Mini.isPort(piece.state())).findFirst()
                .or(() -> pieces.stream().filter(piece -> Sharing.mustBeHost(piece.state())).findFirst()).orElse(pieces.getFirst());
        pieces.remove(host);
        CellChanges.apply(level, pos, host.state(), new Cell(host.dx(), host.dy(), host.dz(), pieces), Block.UPDATE_ALL);
        if (Mini.hasAny(pieces)) {
            MiniRedstone.spaceChanged(level, pos, true);
        }
    }

    /** Empties a place, whatever is in it, without dropping anything. */
    public static void clear(ServerLevel level, BlockPos pos) {
        CellChanges.apply(level, pos, Blocks.AIR.defaultBlockState(), null, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE
                | Block.UPDATE_SUPPRESS_DROPS);
    }

    /** A place on a grid of half blocks. */
    public record Quarter(int x, int z) {
        public BlockPos space(int y) {
            return new BlockPos(x >> 1, y, z >> 1);
        }

        int dx() {
            return (x & 1) == 0 ? -QUARTER : QUARTER;
        }

        int dz() {
            return (z & 1) == 0 ? -QUARTER : QUARTER;
        }
    }

    public static Piece small(BlockState state, Quarter at) {
        return new Piece(state, at.dx(), 0, at.dz());
    }

    public static Piece dust(Quarter at) {
        return small(Blocks.REDSTONE_WIRE.defaultBlockState(), at);
    }

    /** Small dust lying on the wall behind a space, seen from the north, at one of four places. */
    public static Piece wallDust(boolean right, boolean high) {
        return new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), right ? QUARTER : -QUARTER, high ? QUARTER : -QUARTER, 0, 0, Direction.SOUTH);
    }

    /** The same piece against another side of its space. */
    public static Piece on(Piece piece, Direction side) {
        return new Piece(piece.state(), piece.dx(), piece.dy(), piece.dz(), piece.data(), side);
    }

    /** A lever on the floor in the corner of its space. */
    public static Piece lever(int dx, int dz) {
        return new Piece(Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR), dx, 0, dz);
    }

    public static Piece button(int dx, int dz) {
        return new Piece(Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.FLOOR), dx, 0, dz);
    }

    /** Switches the lever or presses the button of a space, as a click on it does. */
    public static void use(ServerLevel level, BlockPos pos) {
        Cell cell = CellLevel.of(level).get(pos);
        Piece piece = cell.pieces(level.getBlockState(pos)).stream().filter(one -> Sharing.worksAsPiece(one.state())).findFirst().orElseThrow();
        CellChanges.actOnPiece(level, pos, piece, () -> {
            use(level, pos, level.getBlockState(pos));
            return null;
        });
    }

    /** The same for a lever or button that has its space for itself. */
    public static void use(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof LeverBlock lever) {
            lever.pull(state, level, pos, null);
        } else if (state.getBlock() instanceof ButtonBlock button && !state.getValue(BlockStateProperties.POWERED)) {
            button.press(state, level, pos, null);
        }
    }

    /**
     * A ring of two small repeaters and four pieces of small dust with one pulse going round in it, two quarters wide
     * and four long. It runs until something stops it.
     */
    public static void clock(ServerLevel level, BlockPos pos) {
        int x = 2 * pos.getX();
        int z = 2 * pos.getZ();
        BlockState repeater = Blocks.REPEATER.defaultBlockState();
        // A repeater faces what powers it.
        BlockState east = repeater.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST).setValue(BlockStateProperties.POWERED, true);
        BlockState west = repeater.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        build(level, pos.east(), List.of(dust(new Quarter(x + 2, z)), dust(new Quarter(x + 2, z + 1))));
        build(level, pos, List.of(dust(new Quarter(x, z)), small(east, new Quarter(x + 1, z)), dust(new Quarter(x, z + 1)),
                small(west, new Quarter(x + 1, z + 1))));
    }
}

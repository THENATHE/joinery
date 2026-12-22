package com.thenathe.joinery.cells;

import java.util.EnumSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.RedstoneSide;

/**
 * What a quarter-size line joins and where it points. The server uses this for the power a space gives its
 * neighbours, the client for drawing the lines, so both always agree.
 */
public final class MiniLinks {
    private MiniLinks() {}

    /** The blocks and cells of a level, or of the part of one that is being drawn. */
    public interface View {
        Cell cell(BlockPos pos);

        BlockState block(BlockPos pos);

        static View of(BlockGetter level) {
            return new View() {
                @Override
                public Cell cell(BlockPos pos) {
                    return CellLevel.find(level, pos);
                }

                @Override
                public BlockState block(BlockPos pos) {
                    // Asking a level for a block outside what is loaded would load it; a line must never do that.
                    return level instanceof Level loaded && !loaded.isLoaded(pos) ? Blocks.AIR.defaultBlockState()
                            : level.getBlockState(pos);
                }
            };
        }
    }

    /** The quarter-size piece standing at a spot, or null. */
    public static Piece at(View view, Spot spot) {
        Cell cell = view.cell(spot.pos());
        if (cell == null) {
            return null;
        }
        for (Piece piece : cell.parts()) {
            if (spot.holds(piece) && Mini.is(piece)) {
                return piece;
            }
        }
        // A piece that is being mined is the block in the world for that long.
        Piece host = cell.host(view.block(spot.pos()));
        return spot.holds(host) && Mini.is(host) ? host : null;
    }

    /**
     * The sides a line is joined on: to another small line, to a small repeater or comparator that faces along it,
     * or, at the edge of its space, to whatever full-size dust would join there.
     */
    public static Set<Direction> links(View view, Spot spot) {
        Set<Direction> links = EnumSet.noneOf(Direction.class);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Spot next = spot.step(side);
            Piece piece = at(view, next);
            if (piece != null) {
                if (!Mini.isRepeater(piece) || Mini.output(piece).getAxis() == side.getAxis()) {
                    links.add(side);
                }
            } else if (!next.pos().equals(spot.pos())) {
                BlockState beside = view.block(next.pos());
                if (!Mini.isPort(beside) && beside.shouldRedstoneWireConnectTo(EmptyBlockGetter.INSTANCE, next.pos(), side)) {
                    links.add(side);
                }
            }
        }
        return links;
    }

    /**
     * True when the line runs towards that side, so it powers what lies beyond: a line on its own is a cross, a line
     * joined on one side runs straight on, a corner or a T only goes where it is joined.
     */
    public static boolean pointsAt(Set<Direction> links, Direction side) {
        return links.contains(side) || links.isEmpty() || links.size() == 1 && links.contains(side.getOpposite());
    }

    /** The line's block state with its arms set as it is drawn. */
    public static BlockState drawn(View view, BlockPos pos, Piece wire) {
        Set<Direction> links = links(view, Spot.of(pos, wire));
        BlockState state = wire.state();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            EnumProperty<RedstoneSide> arm = RedstoneWireBlock.PROPERTY_BY_DIRECTION.get(side);
            state = state.setValue(arm, pointsAt(links, side) ? RedstoneSide.SIDE : RedstoneSide.NONE);
        }
        return state;
    }

    /**
     * The power the small pieces of a space give out of one side of it. Lines power what they run towards and the
     * block they lie on; a repeater or comparator powers what is in front of it.
     */
    public static int emitted(View view, BlockPos pos, Direction side, boolean lines) {
        Cell cell = view.cell(pos);
        if (cell == null || side == Direction.UP) {
            return 0;
        }
        int power = 0;
        for (Piece piece : cell.parts()) {
            if (Mini.isWire(piece)) {
                if (!lines || Mini.power(piece) <= power) {
                    continue;
                }
                boolean gives = side == Direction.DOWN ? piece.dy() == 0
                        : Mini.onFace(piece, side) && pointsAt(links(view, Spot.of(pos, piece)), side);
                if (gives) {
                    power = Mini.power(piece);
                }
            } else if (Mini.isDiode(piece) && Mini.onFace(piece, side) && Mini.output(piece) == side) {
                power = Math.max(power, Mini.outputPower(piece));
            }
        }
        return power;
    }
}

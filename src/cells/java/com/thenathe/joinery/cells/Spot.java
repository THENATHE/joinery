package com.thenathe.joinery.cells;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Where a piece of Joinery's own redstone lies: on one surface of a block space, the floor, a wall or the ceiling, in
 * one quarter of it or all over it, and how far off it.
 *
 * @param on the side of the space that surface is on
 */
public record Spot(BlockPos pos, int dx, int dy, int dz, Direction on) {
    private static final List<Direction> ON_FLOOR = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    private static final List<Direction> ALONG_X = List.of(Direction.UP, Direction.EAST, Direction.DOWN, Direction.WEST);
    private static final List<Direction> ALONG_Z = List.of(Direction.UP, Direction.SOUTH, Direction.DOWN, Direction.NORTH);

    public Spot(BlockPos pos, int dx, int dy, int dz) {
        this(pos, dx, dy, dz, Direction.DOWN);
    }

    public static Spot of(BlockPos pos, Piece piece) {
        return new Spot(pos.immutable(), piece.dx(), piece.dy(), piece.dz(), piece.heldFrom());
    }

    public boolean holds(Piece piece) {
        return piece.dx() == dx && piece.dy() == dy && piece.dz() == dz && piece.heldFrom() == on;
    }

    /** The four directions that run along the surface. */
    public List<Direction> sides() {
        return switch (on.getAxis()) {
            case X -> ALONG_Z;
            case Y -> ON_FLOOR;
            case Z -> ALONG_X;
        };
    }

    /** True for a full-size line, which takes the whole of its surface. */
    public boolean isWhole() {
        return switch (on.getAxis()) {
            case X -> dy == 0 && dz == 0;
            case Y -> dx == 0 && dz == 0;
            case Z -> dx == 0 && dy == 0;
        };
    }

    /** How far the piece reaches from its middle, in sixteenths. */
    int reach() {
        return isWhole() ? 8 : 4;
    }

    private int offset(Direction.Axis axis) {
        return axis.choose(dx, dy, dz);
    }

    /** Where the middle of the piece lies on its surface, in sixteenths from the corner of another space. */
    int middle(Direction.Axis axis, BlockPos from) {
        int corner = 16 * (axis.choose(pos.getX(), pos.getY(), pos.getZ()) - axis.choose(from.getX(), from.getY(), from.getZ()));
        int within = axis != on.getAxis() ? 8 : on.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 16 : 0;
        return corner + within + offset(axis);
    }

    /** Where the edge of the piece on one side lies, in sixteenths from the corner of another space. */
    int edge(Direction side, BlockPos from) {
        return middle(side.getAxis(), from) + side.getAxisDirection().getStep() * reach();
    }

    /** True when the piece runs up to that side of its space. */
    public boolean isAtBorder(Direction side) {
        return side.getAxis() != on.getAxis() && offset(side.getAxis()) * side.getAxisDirection().getStep() >= 0;
    }

    /** True when the surface is that of the block beside the space, not of another piece in it. */
    boolean liesOnNeighbour() {
        return offset(on.getAxis()) == 0;
    }

    /** How much further this spot is from the surface than another on the same surface, in sixteenths of a block. */
    public int heightAbove(Spot other) {
        Direction off = on.getOpposite();
        return (middle(off.getAxis(), other.pos) - other.middle(off.getAxis(), other.pos)) * off.getAxisDirection().getStep();
    }

    /** The place on the same surface half a block on to one side, or a whole one for a full-size line. It may lie in the next space. */
    public Spot step(Direction side) {
        BlockPos next = isAtBorder(side) ? pos.relative(side) : pos;
        return switch (side.getAxis()) {
            case X -> new Spot(next, -dx, dy, dz, on);
            case Y -> new Spot(next, dx, -dy, dz, on);
            case Z -> new Spot(next, dx, dy, -dz, on);
        };
    }
}

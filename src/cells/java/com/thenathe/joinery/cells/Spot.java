package com.thenathe.joinery.cells;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** One quarter of a block space at one height: where a quarter-size redstone piece stands. */
public record Spot(BlockPos pos, int dx, int dy, int dz) {
    public static Spot of(BlockPos pos, Piece piece) {
        return new Spot(pos.immutable(), piece.dx(), piece.dy(), piece.dz());
    }

    public boolean holds(Piece piece) {
        return piece.dx() == dx && piece.dy() == dy && piece.dz() == dz;
    }

    /** How much higher this spot is than another, in sixteenths of a block. */
    public int heightAbove(Spot other) {
        return 16 * (pos.getY() - other.pos.getY()) + dy - other.dy;
    }

    /** The quarter half a block on to one side, which may lie in the next space. */
    public Spot step(Direction side) {
        boolean alongX = side.getStepX() != 0;
        boolean leaves = alongX ? Integer.signum(dx) == side.getStepX() : Integer.signum(dz) == side.getStepZ();
        return new Spot(leaves ? pos.relative(side) : pos, alongX ? -dx : dx, dy, alongX ? dz : -dz);
    }
}

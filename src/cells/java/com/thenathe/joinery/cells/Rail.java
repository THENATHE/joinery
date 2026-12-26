package com.thenathe.joinery.cells;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A rail as the post at one end of it has it. The post at the other end, which may stand in another space, has the same
 * rail the other way round; each draws its own half.
 *
 * @param from the post
 * @param dx how far the other post is from it, in sixteenths
 * @param start how far from the middle of the post the rail begins, in sixteenths. Only the arm of an ordinary fence
 *         that is carried on into the next space begins anywhere but in the post.
 * @param tall whether the rail of a wall is raised to meet the block above it
 */
public record Rail(Piece from, int dx, int dz, int start, boolean tall) {
    /** How far a diagonal may move sideways from one of the boxes that stand in for it to the next, in sixteenths. */
    private static final int SIDESTEP = 2;

    public boolean isDiagonal() {
        return dx != 0 && dz != 0;
    }

    /** The side the rail leaves its post by, or for a diagonal the one it leans towards. */
    public Direction side() {
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx > 0 ? Direction.EAST : Direction.WEST;
        }
        return dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** From the middle of one post to the middle of the other, in sixteenths. */
    public double length() {
        return Math.hypot(dx, dz);
    }

    /** The post with only an arm to that side, which is what the rail is measured and drawn from. */
    public BlockState look() {
        return Posts.armed(from.state(), side(), tall);
    }

    /**
     * The part of the rail that lies inside the post's space, up to a share of the way to the other post. It is as wide
     * and as high as the block's own arm. A diagonal is a few boxes in steps, each overlapping the next.
     */
    VoxelShape shape(boolean collision, double share) {
        Direction.Axis across = side().getClockWise().getAxis();
        AABB arm = arm(collision);
        double halfWidth = 8 * (arm.max(across) - arm.min(across));
        boolean alongX = across == Direction.Axis.Z;
        int along = alongX ? dx : dz;
        int aside = alongX ? dz : dx;
        int steps = isDiagonal() ? Math.max(2, Math.ceilDiv(Math.abs(aside), SIDESTEP)) : 1;
        double halfStep = (along * share - Integer.signum(along) * start) / steps / 2;
        double halfSide = Math.max(halfWidth, Math.abs(aside) * share / steps / 2 + 0.5);
        VoxelShape shape = Shapes.empty();
        for (int step = 0; step < steps; step++) {
            double middle = Integer.signum(along) * start + halfStep * (2 * step + 1);
            double sideways = aside * share * (2 * step + 1) / (2 * steps);
            double x = 8 + from.dx() + (alongX ? middle : sideways);
            double z = 8 + from.dz() + (alongX ? sideways : middle);
            double reachX = alongX ? Math.abs(halfStep) : halfSide;
            double reachZ = alongX ? halfSide : Math.abs(halfStep);
            shape = Shapes.or(shape, within(x - reachX, z - reachZ, x + reachX, z + reachZ, arm));
        }
        return shape;
    }

    /** A box as high as the arm, less what lies outside the space. */
    private VoxelShape within(double minX, double minZ, double maxX, double maxZ, AABB arm) {
        double west = Math.max(0, minX) / 16;
        double north = Math.max(0, minZ) / 16;
        double east = Math.min(16, maxX) / 16;
        double south = Math.min(16, maxZ) / 16;
        double raised = from.dy() / 16.0;
        return west < east && north < south ? Shapes.box(west, arm.minY + raised, north, east, arm.maxY + raised, south) : Shapes.empty();
    }

    /** What sticks out of the bare post on the side of the rail. A wall's arm comes without a post. */
    private AABB arm(boolean collision) {
        VoxelShape shape = Posts.shape(look(), collision);
        VoxelShape post = Posts.shape(from.state().getBlock().defaultBlockState(), collision);
        return (Posts.isWall(from.state()) ? shape : Shapes.join(shape, post, BooleanOp.ONLY_FIRST)).bounds();
    }
}

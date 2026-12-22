package com.thenathe.joinery.cells;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Fences and panes standing in the quarters of a shared space. Each is a bare post in the world's data; which posts
 * join up is worked out from where they stand, here for the server and for drawing alike.
 */
public final class Posts {
    private Posts() {}

    public static boolean isPost(Piece piece) {
        return piece.state().getBlock() instanceof CrossCollisionBlock && piece.dx() != 0 && piece.dz() != 0;
    }

    public static List<Piece> in(Cell cell, BlockState host) {
        return cell.pieces(host).stream().filter(Posts::isPost).toList();
    }

    /** How far the post stands from the middle of its space towards a side, in sixteenths. */
    public static int towards(Piece post, Direction side) {
        return post.dx() * side.getStepX() + post.dz() * side.getStepZ();
    }

    /** Whether two fences or panes join, as far as their kinds go: like with like, and any wood with any wood. */
    public static boolean joins(BlockState one, BlockState other) {
        if (one.getBlock() == other.getBlock()) {
            return true;
        }
        return one.is(BlockTags.WOODEN_FENCES) && other.is(BlockTags.WOODEN_FENCES)
                || one.getBlock() instanceof IronBarsBlock && other.getBlock() instanceof IronBarsBlock;
    }

    /** True when an ordinary fence beside the space, on the given side of it, has a post on that side to join. */
    public static boolean reaches(Cell cell, BlockState host, Direction side, BlockState fence) {
        return in(cell, host).stream().anyMatch(post -> post.dy() == 0 && towards(post, side) > 0 && joins(post.state(), fence));
    }

    /** An ordinary fence in the middle of its space that holds out an arm to the given side. */
    public static boolean isFenceReaching(BlockState state, Cell cell, Direction side) {
        return state.getBlock() instanceof CrossCollisionBlock && (cell == null || !cell.host(state).isMoved())
                && state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side));
    }

    /**
     * A fence or pane as it stands beside spaces of posts: with an arm to each such space where posts stand on its
     * side of it, and without one where they don't. Anything else comes back as it is.
     */
    public static BlockState besidePosts(BlockState fence, BlockGetter level, BlockPos pos) {
        if (!(fence.getBlock() instanceof CrossCollisionBlock)) {
            return fence;
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = pos.relative(side);
            Cell cell = CellLevel.find(level, beside);
            BlockState host = level.getBlockState(beside);
            if (cell != null && !in(cell, host).isEmpty()) {
                fence = fence.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), reaches(cell, host, side.getOpposite(), fence));
            }
        }
        return fence;
    }

    /** True when another post that joins this one stands half a block on to the given side, here or in the next space. */
    public static boolean hasPartner(MiniLinks.View view, BlockPos pos, Piece post, Direction side, List<Piece> posts) {
        List<Piece> candidates = posts;
        if (towards(post, side) > 0) {
            BlockPos beside = pos.relative(side);
            Cell cell = view.cell(beside);
            if (cell == null) {
                return false;
            }
            candidates = in(cell, view.block(beside));
        }
        Direction across = side.getClockWise();
        for (Piece other : candidates) {
            if (other != post && other.dy() == post.dy() && towards(other, across) == towards(post, across)
                    && towards(other, side) == -towards(post, side) && joins(post.state(), other.state())) {
                return true;
            }
        }
        return false;
    }

    /** The cells and blocks on the four sides of a space, which is all its rails depend on besides the space itself. */
    static List<Object> around(MiniLinks.View view, BlockPos pos) {
        List<Object> around = new ArrayList<>(8);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = pos.relative(side);
            around.add(view.cell(beside));
            around.add(view.block(beside));
        }
        return around;
    }

    /**
     * The rails of a space as a shape, so they can be aimed at and block the way like the arms of an ordinary
     * fence: from each post half way to the post it joins, and from the edge of the space to the posts that an
     * ordinary fence beside it joins. Only what lies inside the space is part of it; the next space has the rest.
     */
    public static VoxelShape rails(MiniLinks.View view, BlockPos pos, Cell cell, BlockState host, boolean collision) {
        List<Piece> posts = in(cell, host);
        VoxelShape rails = Shapes.empty();
        for (Piece post : posts) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (hasPartner(view, pos, post, side, posts)) {
                    boolean positive = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                    rails = Shapes.or(rails, arm(post, side, positive ? 0.5 : 0, positive ? 1 : 0.5, collision));
                }
            }
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = pos.relative(side);
            BlockState fence = view.block(beside);
            if (!isFenceReaching(fence, view.cell(beside), side.getOpposite())) {
                continue;
            }
            List<Piece> near = posts.stream().filter(post -> post.dy() == 0 && towards(post, side) > 0 && joins(post.state(), fence)).toList();
            if (near.isEmpty()) {
                continue;
            }
            // The neighbour's arm, carried on from the edge of this space to the row the posts stand in.
            boolean positive = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
            Piece middle = new Piece(near.getFirst().state(), 0, 0, 0);
            rails = Shapes.or(rails, arm(middle, side, positive ? 0.75 : 0, positive ? 1 : 0.25, collision));
            Direction across = side.getClockWise();
            for (Piece post : near) {
                boolean joinedAcross = near.stream().anyMatch(other -> other != post && joins(post.state(), other.state()));
                if (!joinedAcross) {
                    Direction inwards = towards(post, across) > 0 ? across.getOpposite() : across;
                    boolean inwardsPositive = inwards.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                    rails = Shapes.or(rails, arm(post, inwards, inwardsPositive ? 0.5 : 0.25, inwardsPositive ? 0.75 : 0.5, collision));
                }
            }
        }
        return rails.isEmpty() ? rails : Shapes.join(rails, Shapes.box(0, 0, 0, 1, 2, 1), BooleanOp.AND);
    }

    /**
     * The arm a fence holds out to one side, kept between {@code from} and {@code to} along that side's axis (in
     * blocks, before it is moved) and then moved to where the post stands.
     */
    private static VoxelShape arm(Piece post, Direction side, double from, double to, boolean collision) {
        BlockState bare = post.state().getBlock().defaultBlockState();
        BlockState armed = bare.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), true);
        VoxelShape arm = Shapes.join(shape(armed, collision), shape(bare, collision), BooleanOp.ONLY_FIRST);
        VoxelShape kept = side.getAxis() == Direction.Axis.X ? Shapes.box(from, 0, 0, to, 2, 1) : Shapes.box(0, 0, from, 1, 2, to);
        return Shapes.join(arm, kept, BooleanOp.AND).move(post.dx() / 16.0, post.dy() / 16.0, post.dz() / 16.0);
    }

    private static VoxelShape shape(BlockState state, boolean collision) {
        return collision ? state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty())
                : state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
    }
}

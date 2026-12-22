package com.thenathe.joinery.cells;

import com.thenathe.joinery.cells.mixin.WallBlockInvoker;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Fences, panes and walls standing in the quarters of a shared space. Each is a bare post in the world's data; which
 * posts join up is worked out from where they stand, here for the server and for drawing alike.
 *
 * <p>The posts of walls are as wide as a quarter, so they touch and a rail between them wouldn't show. As in the game,
 * a wall therefore only keeps its post at ends and corners: where it runs straight on, the lower and thinner rail is
 * all there is.
 */
public final class Posts {
    /** The middle of a wall seen from above, which a block over it has to cover for the wall to reach up to it. */
    private static final VoxelShape WALL_MIDDLE = Block.column(2, 0, 16);

    private Posts() {}

    public static boolean isPost(Piece piece) {
        return hasArms(piece.state()) && piece.dx() != 0 && piece.dz() != 0;
    }

    private static boolean hasArms(BlockState state) {
        return state.getBlock() instanceof CrossCollisionBlock || isWall(state);
    }

    private static boolean isWall(BlockState state) {
        return state.getBlock() instanceof WallBlock;
    }

    public static List<Piece> in(Cell cell, BlockState host) {
        return cell.pieces(host).stream().filter(Posts::isPost).toList();
    }

    /** How far the post stands from the middle of its space towards a side, in sixteenths. */
    public static int towards(Piece post, Direction side) {
        return post.dx() * side.getStepX() + post.dz() * side.getStepZ();
    }

    /** Whether two posts join, as far as their kinds go: like with like, any wood with any wood, any wall with any wall. */
    public static boolean joins(BlockState one, BlockState other) {
        if (one.getBlock() == other.getBlock()) {
            return true;
        }
        return one.is(BlockTags.WOODEN_FENCES) && other.is(BlockTags.WOODEN_FENCES)
                || one.getBlock() instanceof IronBarsBlock && other.getBlock() instanceof IronBarsBlock
                || isWall(one) && isWall(other);
    }

    /** True when an ordinary fence beside the space, on the given side of it, has a post on that side to join. */
    public static boolean reaches(Cell cell, BlockState host, Direction side, BlockState fence) {
        return in(cell, host).stream().anyMatch(post -> post.dy() == 0 && towards(post, side) > 0 && joins(post.state(), fence));
    }

    /** An ordinary fence or wall in the middle of its space that holds out an arm to the given side. */
    public static boolean isFenceReaching(BlockState state, Cell cell, Direction side) {
        return hasArms(state) && (cell == null || !cell.host(state).isMoved()) && hasArm(state, side);
    }

    private static boolean hasArm(BlockState state, Direction side) {
        return isWall(state) ? state.getValue(WallBlock.PROPERTY_BY_DIRECTION.get(side)) != WallSide.NONE
                : state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side));
    }

    /** True for an ordinary wall whose arm to that side is raised to meet the block above it. */
    public static boolean isArmTall(BlockState state, Direction side) {
        return isWall(state) && state.getValue(WallBlock.PROPERTY_BY_DIRECTION.get(side)) == WallSide.TALL;
    }

    /** A post with one arm, as the block's own shape and model have it. A wall comes without its post. */
    public static BlockState armed(BlockState post, Direction side, boolean tall) {
        BlockState bare = post.getBlock().defaultBlockState();
        if (isWall(post)) {
            return bare.setValue(WallBlock.UP, false)
                    .setValue(WallBlock.PROPERTY_BY_DIRECTION.get(side), tall ? WallSide.TALL : WallSide.LOW);
        }
        return bare.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), true);
    }

    /**
     * A fence, pane or wall as it stands beside spaces of posts: with an arm to each such space where posts stand on
     * its side of it, and without one where they don't. Anything else comes back as it is.
     */
    public static BlockState besidePosts(BlockState fence, LevelReader level, BlockPos pos) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            fence = towardsPosts(fence, level, pos, side);
        }
        return fence;
    }

    /** The same for one side. How walls stand to fences and panes in quarters is left to the game. */
    public static BlockState towardsPosts(BlockState fence, LevelReader level, BlockPos pos, Direction side) {
        BlockPos beside = pos.relative(side);
        Cell cell = hasArms(fence) ? CellLevel.find(level, beside) : null;
        if (cell == null) {
            return fence;
        }
        BlockState host = level.getBlockState(beside);
        if (in(cell, host).stream().noneMatch(post -> isWall(post.state()) == isWall(fence))) {
            return fence;
        }
        boolean reaches = reaches(cell, host, side.getOpposite(), fence);
        if (!isWall(fence)) {
            return fence.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), reaches);
        }
        if (reaches == hasArm(fence, side)) {
            return fence;
        }
        // The wall itself decides whether it still needs its post, and how high its arms are.
        BlockPos above = pos.above();
        return ((WallBlockInvoker) fence.getBlock()).joinery$connect(level, fence, above, level.getBlockState(above),
                side == Direction.NORTH ? reaches : hasArm(fence, Direction.NORTH),
                side == Direction.EAST ? reaches : hasArm(fence, Direction.EAST),
                side == Direction.SOUTH ? reaches : hasArm(fence, Direction.SOUTH),
                side == Direction.WEST ? reaches : hasArm(fence, Direction.WEST));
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

    /**
     * True for a wall in a quarter that runs straight on to both sides, so only its rails show. As in the game it has
     * its post after all where a block lies on it that the rails don't both reach up to.
     */
    public static boolean hidesPost(MiniLinks.View view, BlockPos pos, Piece post, List<Piece> posts) {
        if (!isWall(post.state())) {
            return false;
        }
        Set<Direction> joined = EnumSet.noneOf(Direction.class);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (hasPartner(view, pos, post, side, posts)) {
                joined.add(side);
            }
        }
        boolean straight = joined.size() == 2 && joined.stream().allMatch(side -> joined.contains(side.getOpposite()));
        return straight && (!isCovered(view, Spot.of(pos, post))
                || joined.stream().allMatch(side -> isRailTall(view, pos, post, side)));
    }

    /** Whether the rail from a wall's post to the next one is raised to meet what lies on both of them. */
    public static boolean isRailTall(MiniLinks.View view, BlockPos pos, Piece post, Direction side) {
        Spot spot = Spot.of(pos, post);
        return isWall(post.state()) && isCovered(view, spot) && isCovered(view, spot.step(side));
    }

    private static boolean isCovered(MiniLinks.View view, Spot spot) {
        BlockPos above = spot.pos().above();
        BlockState state = view.block(above);
        if (state.isAir() || spot.dy() != 0) {
            return false;
        }
        Cell cell = view.cell(above);
        VoxelShape resting = (cell == null ? new Piece(state, 0, 0, 0).collision() : cell.collision(state)).getFaceShape(Direction.DOWN);
        return !Shapes.joinIsNotEmpty(WALL_MIDDLE.move(spot.dx() / 16.0, 0, spot.dz() / 16.0), resting, BooleanOp.ONLY_FIRST);
    }

    /** The cells and blocks that the rails of a space depend on besides the space itself. */
    static List<Object> around(MiniLinks.View view, BlockPos pos, List<Piece> posts) {
        List<Object> around = new ArrayList<>(18);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            addTo(around, view, pos.relative(side));
        }
        if (posts.stream().anyMatch(post -> isWall(post.state()))) {
            BlockPos above = pos.above();
            addTo(around, view, above);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                addTo(around, view, above.relative(side));
            }
        }
        return around;
    }

    /** Whether that is still the same as it was. Asked for every shape query on a space with posts. */
    static boolean isAround(List<Object> around, MiniLinks.View view, BlockPos pos) {
        Iterator<Object> known = around.iterator();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (!isNext(known, view, pos.relative(side))) {
                return false;
            }
        }
        if (known.hasNext()) {
            BlockPos above = pos.above();
            if (!isNext(known, view, above)) {
                return false;
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (!isNext(known, view, above.relative(side))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isNext(Iterator<Object> known, MiniLinks.View view, BlockPos pos) {
        return known.next() == view.cell(pos) && known.next() == view.block(pos);
    }

    private static void addTo(List<Object> around, MiniLinks.View view, BlockPos pos) {
        around.add(view.cell(pos));
        around.add(view.block(pos));
    }

    /** The shape a piece shows in its space: its own, or its rails where it is a wall without its post. */
    public static VoxelShape outline(BlockGetter level, BlockPos pos, Piece piece) {
        Cell cell = CellLevel.find(level, pos);
        if (cell == null || !isPost(piece)) {
            return piece.outline();
        }
        MiniLinks.View view = MiniLinks.View.of(level);
        List<Piece> posts = in(cell, level.getBlockState(pos));
        return hidesPost(view, pos, piece, posts) ? railsOf(view, pos, piece, posts, false) : piece.outline();
    }

    /** The rails from one post to those it joins, each half way: the other post has the rest. */
    private static VoxelShape railsOf(MiniLinks.View view, BlockPos pos, Piece post, List<Piece> posts, boolean collision) {
        VoxelShape rails = Shapes.empty();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (hasPartner(view, pos, post, side, posts)) {
                boolean positive = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                rails = Shapes.or(rails, arm(post, side, positive ? 0.5 : 0.25, positive ? 0.75 : 0.5,
                        isRailTall(view, pos, post, side), collision));
            }
        }
        return rails;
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
            rails = Shapes.or(rails, railsOf(view, pos, post, posts, collision));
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
            boolean tall = isArmTall(fence, side.getOpposite());
            Piece middle = new Piece(near.getFirst().state(), 0, 0, 0);
            rails = Shapes.or(rails, arm(middle, side, positive ? 0.75 : 0, positive ? 1 : 0.25, tall, collision));
            Direction across = side.getClockWise();
            for (Piece post : near) {
                boolean joinedAcross = near.stream().anyMatch(other -> other != post && joins(post.state(), other.state()));
                if (!joinedAcross) {
                    Direction inwards = towards(post, across) > 0 ? across.getOpposite() : across;
                    boolean inwardsPositive = inwards.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                    rails = Shapes.or(rails, arm(post, inwards, inwardsPositive ? 0.5 : 0.25, inwardsPositive ? 0.75 : 0.5, tall, collision));
                }
            }
        }
        return rails.isEmpty() ? rails : Shapes.join(rails, Shapes.box(0, 0, 0, 1, 2, 1), BooleanOp.AND);
    }

    /**
     * The arm a fence holds out to one side, kept between {@code from} and {@code to} along that side's axis (in
     * blocks, before it is moved) and then moved to where the post stands.
     */
    private static VoxelShape arm(Piece post, Direction side, double from, double to, boolean tall, boolean collision) {
        VoxelShape arm = shape(armed(post.state(), side, tall), collision);
        if (!isWall(post.state())) {
            arm = Shapes.join(arm, shape(post.state().getBlock().defaultBlockState(), collision), BooleanOp.ONLY_FIRST);
        }
        VoxelShape kept = side.getAxis() == Direction.Axis.X ? Shapes.box(from, 0, 0, to, 2, 1) : Shapes.box(0, 0, from, 1, 2, to);
        return Shapes.join(arm, kept, BooleanOp.AND).move(post.dx() / 16.0, post.dy() / 16.0, post.dz() / 16.0);
    }

    private static VoxelShape shape(BlockState state, boolean collision) {
        return collision ? state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty())
                : state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
    }
}

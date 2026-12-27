package com.thenathe.joinery.cells;

import com.thenathe.joinery.cells.mixin.WallBlockInvoker;
import java.util.ArrayList;
import java.util.List;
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
 * <p>Two posts of kinds that join, at the same height, are joined when they are no further apart than {@link #REACH} and
 * no third post that could join both is nearer to each of them than they are to each other. That goes for a post in a
 * quarter and an ordinary fence in the middle of its space as well as for two in quarters. It is the same seen from
 * either end and doesn't depend on any order. What is near enough always hangs together, by the shortest rails there
 * are: a square gets its four sides and nothing across. Where two such rails would still cross, the shorter one stays,
 * and neither if they are as long. A rail runs straight where the posts are in line and diagonally where they are not.
 *
 * <p>Two exceptions keep to what the game does. An ordinary fence beside a row of two posts holds its arm out
 * straight, to the middle of the rail between them. And a rail never runs through a space that neither of its posts
 * stands in, as nothing there could block the way.
 *
 * <p>The posts of walls are as wide as a quarter, so they touch and a rail between them wouldn't show. As in the game,
 * a wall therefore only keeps its post at ends and corners: where it runs straight on, the lower and thinner rail is
 * all there is.
 */
public final class Posts {
    /**
     * How far apart two joined posts may stand, in sixteenths. That is from one corner of two spaces side by side to
     * the corner opposite: a block and a half along and half a block across.
     */
    private static final int REACH = 26;
    /**
     * The same for an ordinary fence in the middle of its space. It only holds an arm out to a space with posts on its
     * side of it, and those are no further away than this, also over the corner of a block.
     */
    private static final int MIDDLE_REACH = 18;
    /** How many spaces away a post may stand and still decide about the rails of a space. */
    static final int NEAR = 2;
    /** The middle of a wall seen from above, which a block over it has to cover for the wall to reach up to it. */
    private static final VoxelShape WALL_MIDDLE = Block.column(2, 0, 16);

    private Posts() {}

    /** A fence, pane or wall where it stands: in a quarter of a space, or as an ordinary block in the middle of one. */
    record Post(BlockPos pos, Piece piece) {
        int x() {
            return 16 * pos.getX() + piece.dx();
        }

        int z() {
            return 16 * pos.getZ() + piece.dz();
        }

        boolean isInMiddle() {
            return Posts.isInMiddle(piece);
        }

        /** The square of how far apart two posts are. */
        int distance(Post other) {
            int alongX = other.x() - x();
            int alongZ = other.z() - z();
            return alongX * alongX + alongZ * alongZ;
        }

        /** The side of this post's space the other's space lies on, or null when that is over a corner or the same. */
        Direction sideOf(Post other) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (pos.getX() + side.getStepX() == other.pos.getX() && pos.getZ() + side.getStepZ() == other.pos.getZ()) {
                    return side;
                }
            }
            return null;
        }
    }

    public static boolean isPost(Piece piece) {
        return hasArms(piece.state()) && piece.dx() != 0 && piece.dz() != 0;
    }

    /** True for fences, panes, bars and walls. */
    public static boolean hasArms(BlockState state) {
        return state.getBlock() instanceof CrossCollisionBlock || isWall(state);
    }

    static boolean isWall(BlockState state) {
        return state.getBlock() instanceof WallBlock;
    }

    public static boolean isInMiddle(Piece piece) {
        return hasArms(piece.state()) && !piece.isMoved();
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

    public static boolean hasArm(BlockState state, Direction side) {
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

    static BlockState withoutArm(BlockState fence, Direction side) {
        return isWall(fence) ? fence.setValue(WallBlock.PROPERTY_BY_DIRECTION.get(side), WallSide.NONE)
                : fence.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), false);
    }

    /** A wall with its post, whether or not it runs straight on. Everything else always has one. */
    static BlockState withPost(BlockState fence) {
        return isWall(fence) ? fence.setValue(WallBlock.UP, true) : fence;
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

    /** The posts of one space: those in its quarters, or the ordinary fence in its middle. */
    static List<Post> standingIn(MiniLinks.View view, BlockPos pos) {
        BlockState block = view.block(pos);
        Cell cell = view.cell(pos);
        List<Post> posts = new ArrayList<>();
        if (cell != null) {
            in(cell, block).forEach(piece -> posts.add(new Post(pos, piece)));
        }
        // Only the block in the world has arms the game keeps for it.
        if (hasArms(block) && (cell == null || !cell.host(block).isMoved())) {
            posts.add(new Post(pos, new Piece(block, 0, 0, 0)));
        }
        return posts;
    }

    /**
     * The posts of a space and of those up to two away from it. A rail from the space reaches no further than the next
     * one, but whether it is there also depends on the rails that might cross it, and those may lead one space on.
     */
    static List<Post> near(MiniLinks.View view, BlockPos pos) {
        List<Post> near = new ArrayList<>();
        for (int z = -NEAR; z <= NEAR; z++) {
            for (int x = -NEAR; x <= NEAR; x++) {
                near.addAll(standingIn(view, pos.offset(x, 0, z)));
            }
        }
        return near;
    }

    /** The rule this class describes. {@code near} has to hold every post up to {@link #NEAR} spaces from the first. */
    static boolean areJoined(Post one, Post other, List<Post> near) {
        return isShortest(one, other, near) && !isCrossed(one, other, near);
    }

    /** Whether two posts can join and no third stands between them that both would sooner join. */
    private static boolean isShortest(Post one, Post other, List<Post> near) {
        if (!canJoin(one, other)) {
            return false;
        }
        int distance = one.distance(other);
        for (Post third : near) {
            if (Math.max(one.distance(third), third.distance(other)) < distance && canJoin(one, third) && canJoin(third, other)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether a rail between two other posts would cross this one and is no longer than it. The shorter rail stays, and
     * of two that are as long neither does.
     */
    private static boolean isCrossed(Post one, Post other, List<Post> near) {
        int distance = one.distance(other);
        for (int first = 0; first < near.size(); first++) {
            Post from = near.get(first);
            if (side(one, other, from) == 0) {
                continue;
            }
            for (int second = first + 1; second < near.size(); second++) {
                Post to = near.get(second);
                if (from.distance(to) <= distance && cross(one, other, from, to) && isShortest(from, to, near)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether two rails cross anywhere but at a post. */
    static boolean cross(Post a, Post b, Post c, Post d) {
        return side(a, b, c) * side(a, b, d) < 0 && side(c, d, a) * side(c, d, b) < 0;
    }

    /** On which side of the line from one post to another a third stands, or 0 when it stands on it. */
    private static int side(Post from, Post to, Post third) {
        return Integer.signum((to.x() - from.x()) * (third.z() - from.z()) - (to.z() - from.z()) * (third.x() - from.x()));
    }

    /** Whether two posts would join if there were no others. */
    private static boolean canJoin(Post one, Post other) {
        int distance = one.distance(other);
        int reach = one.isInMiddle() || other.isInMiddle() ? MIDDLE_REACH : REACH;
        if (distance == 0 || distance > reach * reach || one.piece.dy() != other.piece.dy() || !joins(one.piece.state(), other.piece.state())) {
            return false;
        }
        Direction side = one.sideOf(other);
        if (side != null) {
            // An ordinary fence that was made to hold out no arm on that side has none.
            return (!one.isInMiddle() || hasArm(one.piece.state(), side)) && (!other.isInMiddle() || hasArm(other.piece.state(), side.getOpposite()));
        }
        // Over the corner of four spaces a rail only keeps out of the other two if it runs through that very corner.
        return one.pos.equals(other.pos) || Math.abs(one.x() - other.x()) == Math.abs(one.z() - other.z());
    }

    /** Whether a post is one of two in a row across the arm of an ordinary fence in the next space. */
    static boolean isInRow(Post post, Post fence, List<Post> near) {
        Direction side = post.sideOf(fence);
        if (side == null || post.isInMiddle() || !fence.isInMiddle()) {
            return false;
        }
        boolean alongX = side.getAxis() == Direction.Axis.X;
        return near.stream().anyMatch(other -> other.pos.equals(post.pos) && canJoin(post, other)
                && other.piece.dx() == (alongX ? post.piece.dx() : -post.piece.dx())
                && other.piece.dz() == (alongX ? -post.piece.dz() : post.piece.dz()));
    }

    /** Whether the block above lies on the middle of a wall's post. */
    static boolean isCovered(MiniLinks.View view, Post post) {
        BlockPos above = post.pos.above();
        BlockState state = view.block(above);
        if (state.isAir() || post.piece.dy() != 0) {
            return false;
        }
        Cell cell = view.cell(above);
        VoxelShape resting = (cell == null ? new Piece(state, 0, 0, 0).collision() : cell.collision(state)).getFaceShape(Direction.DOWN);
        return !Shapes.joinIsNotEmpty(WALL_MIDDLE.move(post.piece.dx() / 16.0, 0, post.piece.dz() / 16.0), resting, BooleanOp.ONLY_FIRST);
    }

    /** The shape a piece shows in its space: its own, or its rails where it is a wall without its post. */
    public static VoxelShape outline(BlockGetter level, BlockPos pos, Piece piece) {
        boolean stands = isPost(piece) || isInMiddle(piece);
        return stands ? Fencing.of(MiniLinks.View.of(level), pos).outline(piece) : piece.outline();
    }

    /** The shape of a block outside any world. */
    static VoxelShape shape(BlockState state, boolean collision) {
        return collision ? state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty())
                : state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
    }
}

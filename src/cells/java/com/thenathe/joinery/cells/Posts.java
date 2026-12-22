package com.thenathe.joinery.cells;

import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;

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
}

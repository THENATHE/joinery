package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.Fencing;
import com.thenathe.joinery.cells.MiniLinks;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.Posts;
import com.thenathe.joinery.cells.Rail;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

/**
 * The world as a fence, pane or wall of a shared space should seem to its own model: with a block like it wherever a
 * rail joins it to one, and none where it stands alone. Models that pick their textures by their neighbours, as those
 * of connected textures do, look at the blocks around a place. There they would find the blocks the spaces happen to
 * be kept under, which say nothing about what is joined to what.
 *
 * <p>Above and below, a post counts as joined to a like post in the same quarter, and a rail to a like rail.
 */
final class AsJoined implements BlockAndTintGetter {
    private final BlockAndTintGetter level;
    private final MiniLinks.View view;
    private final BlockPos pos;
    private final Fencing fencing;
    private final Fencing[] stacked = new Fencing[2];
    private BlockState drawn;
    private Piece post;
    private Rail rail;

    AsJoined(BlockAndTintGetter level, MiniLinks.View view, BlockPos pos, Fencing fencing) {
        this.level = level;
        this.view = view;
        this.pos = pos.immutable();
        this.fencing = fencing;
    }

    /** The world around a post while it is drawn. */
    AsJoined around(Piece post) {
        this.drawn = post.state();
        this.post = post;
        this.rail = null;
        return this;
    }

    /** The world around a rail while it is drawn with the look it has. */
    AsJoined around(Rail rail) {
        this.drawn = rail.look();
        this.post = rail.from();
        this.rail = rail;
        return this;
    }

    @Override
    public BlockState getBlockState(BlockPos where) {
        int x = where.getX() - pos.getX();
        int y = where.getY() - pos.getY();
        int z = where.getZ() - pos.getZ();
        if (x == 0 && y == 0 && z == 0) {
            return drawn;
        }
        BlockState there = level.getBlockState(where);
        if (Math.abs(x) + Math.abs(z) > 1 || Math.abs(y) > 1) {
            return there;
        }
        // What it is joined to may stand in its own space, half a block on. To the model that is the next block all the same.
        Direction side = x == 0 && z == 0 ? null : Direction.getNearest(x, 0, z, null);
        if ((side == null || reaches(side)) && (y == 0 || isStacked(y))) {
            return drawn;
        }
        boolean mayLookJoined = Posts.hasArms(there) || view.cell(where) != null;
        return mayLookJoined ? Blocks.AIR.defaultBlockState() : there;
    }

    /** Whether what is drawn runs on to a side: a rail along its own line, a post where one of its rails leads. */
    private boolean reaches(Direction side) {
        if (rail != null) {
            return side.getAxis() == rail.side().getAxis();
        }
        if (Posts.isInMiddle(post) && Posts.hasArm(level.getBlockState(pos), side)) {
            return true;
        }
        return fencing.rails().stream().anyMatch(other -> isFrom(other, post) && other.side() == side);
    }

    /** Whether the same stands a block higher or lower: the post, and for a rail one that leads the same way. */
    private boolean isStacked(int y) {
        BlockPos where = pos.above(y);
        BlockState host = view.block(where);
        Cell cell = view.cell(where);
        boolean hasPost = cell == null ? Posts.isInMiddle(post) && host.getBlock() == post.state().getBlock()
                : cell.pieces(host).stream().anyMatch(piece -> isLike(piece, post));
        if (!hasPost || rail == null) {
            return hasPost;
        }
        int index = y > 0 ? 1 : 0;
        if (stacked[index] == null) {
            stacked[index] = Fencing.of(view, where);
        }
        return stacked[index].rails().stream().anyMatch(other -> isFrom(other, post) && other.dx() == rail.dx() && other.dz() == rail.dz());
    }

    private static boolean isFrom(Rail rail, Piece post) {
        return isLike(rail.from(), post);
    }

    private static boolean isLike(Piece piece, Piece post) {
        return piece.state().getBlock() == post.state().getBlock() && piece.dx() == post.dx() && piece.dy() == post.dy() && piece.dz() == post.dz();
    }

    @Override
    public CardinalLighting cardinalLighting() {
        return level.cardinalLighting();
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return level.getLightEngine();
    }

    @Override
    public int getBlockTint(BlockPos where, ColorResolver color) {
        return level.getBlockTint(where, color);
    }

    @Override
    public BlockEntity getBlockEntity(BlockPos where) {
        return level.getBlockEntity(where);
    }

    @Override
    public FluidState getFluidState(BlockPos where) {
        return level.getFluidState(where);
    }

    @Override
    public int getHeight() {
        return level.getHeight();
    }

    @Override
    public int getMinY() {
        return level.getMinY();
    }

    @Override
    public Object getBlockEntityRenderData(BlockPos where) {
        return level.getBlockEntityRenderData(where);
    }

    @Override
    public boolean hasBiomes() {
        return level.hasBiomes();
    }

    @Override
    public Holder<Biome> getBiomeFabric(BlockPos where) {
        return level.getBiomeFabric(where);
    }
}

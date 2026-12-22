package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.PieceDrawing;
import com.thenathe.joinery.cells.Posts;
import java.util.List;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Draws the rails between fence posts that stand in the quarters of shared spaces. The rails are the fence's own
 * side model, moved to the post and cut to length, so every fence and pane, modded ones too, joins in its own look.
 *
 * Two posts half a block apart get one rail, drawn by the one to the north or west. A post next to an ordinary
 * fence in the neighbouring space is joined by carrying that fence's arm a little into this space and turning it
 * to the post.
 */
final class PostArms {
    private static final float EPSILON = 1.0E-4f;
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    private PostArms() {}

    static void emit(Cell cell, BlockState host, QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, RandomSource random) {
        List<Piece> posts = Posts.in(cell, host);
        if (posts.isEmpty()) {
            return;
        }
        for (Piece post : posts) {
            for (Direction side : new Direction[] {Direction.EAST, Direction.SOUTH}) {
                if (hasPartner(post, side, posts, level, pos)) {
                    // From the middle of this post to the middle of the next, half a block on.
                    rail(post.state(), side, 0.5f, 1, post.dx() / 16f, post.dy() / 16f, post.dz() / 16f, emitter, level, pos, random);
                }
            }
        }
        for (Direction side : HORIZONTAL) {
            BlockPos beside = pos.relative(side);
            BlockState fence = level.getBlockState(beside);
            if (!Posts.isFenceReaching(fence, ClientCells.get(beside), side.getOpposite())) {
                continue;
            }
            List<Piece> near = posts.stream()
                    .filter(post -> post.dy() == 0 && Posts.towards(post, side) > 0 && Posts.joins(post.state(), fence)).toList();
            if (near.isEmpty()) {
                continue;
            }
            // The neighbour's arm, carried on from the edge of this space to the row the posts stand in.
            boolean positive = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
            rail(near.getFirst().state(), side, positive ? 0.75f : 0, positive ? 1 : 0.25f, 0, 0, 0, emitter, level, pos, random);
            Direction across = side.getClockWise();
            for (Piece post : near) {
                Direction inwards = Posts.towards(post, across) > 0 ? across.getOpposite() : across;
                // Two posts in the row are already joined by their own rail, which crosses the arm.
                boolean joinedAcross = near.stream().anyMatch(other -> other != post && Posts.joins(post.state(), other.state()));
                if (!joinedAcross) {
                    boolean inwardsPositive = inwards.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                    rail(post.state(), inwards, inwardsPositive ? 0.5f : 0.25f, inwardsPositive ? 0.75f : 0.5f,
                            post.dx() / 16f, 0, post.dz() / 16f, emitter, level, pos, random);
                }
            }
        }
    }

    /** True when another post that joins this one stands half a block on to the given side, here or in the next space. */
    private static boolean hasPartner(Piece post, Direction side, List<Piece> posts, BlockAndTintGetter level, BlockPos pos) {
        List<Piece> candidates = posts;
        if (Posts.towards(post, side) > 0) {
            BlockPos beside = pos.relative(side);
            Cell cell = ClientCells.get(beside);
            if (cell == null) {
                return false;
            }
            candidates = Posts.in(cell, level.getBlockState(beside));
        }
        Direction across = side.getClockWise();
        for (Piece other : candidates) {
            if (other != post && other.dy() == post.dy() && Posts.towards(other, across) == Posts.towards(post, across)
                    && Posts.towards(other, side) == -Posts.towards(post, side) && Posts.joins(post.state(), other.state())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Emits the fence's arm to one side, kept between {@code from} and {@code to} along that side's axis (in blocks,
     * before it is moved) and then moved by the given distance.
     */
    private static void rail(BlockState post, Direction side, float from, float to, float dx, float dy, float dz, QuadEmitter emitter,
            BlockAndTintGetter level, BlockPos pos, RandomSource random) {
        BlockState bare = post.getBlock().defaultBlockState();
        BlockState armed = bare.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), true);
        int axis = side.getAxis().ordinal();
        AABB postBox = bare.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty()).bounds();
        boolean positive = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        float postEdge = (float) (positive ? postBox.max(side.getAxis()) : postBox.min(side.getAxis()));

        emitter.pushTransform(quad -> {
            float least = Float.MAX_VALUE;
            float most = -Float.MAX_VALUE;
            for (int vertex = 0; vertex < 4; vertex++) {
                least = Math.min(least, quad.posByIndex(vertex, axis));
                most = Math.max(most, quad.posByIndex(vertex, axis));
            }
            // The post itself is part of the model; only what sticks out of it is the arm.
            boolean arm = positive ? most > postEdge + EPSILON : least < postEdge - EPSILON;
            if (!arm || most <= from + EPSILON || least >= to - EPSILON) {
                return false;
            }
            cut(quad, axis, from, to);
            for (int vertex = 0; vertex < 4; vertex++) {
                quad.pos(vertex, quad.x(vertex) + dx, quad.y(vertex) + dy, quad.z(vertex) + dz);
            }
            quad.cullFace(null);
            return true;
        });
        random.setSeed(armed.getSeed(pos));
        var model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(armed);
        PieceDrawing.run(() -> model.emitQuads(emitter, level, pos, armed, random, direction -> false));
        emitter.popTransform();
    }

    /** Shortens a quad to lie between two planes, and its texture with it. */
    private static void cut(MutableQuadView quad, int axis, float from, float to) {
        float[][] position = new float[4][3];
        float[] u = new float[4];
        float[] v = new float[4];
        for (int vertex = 0; vertex < 4; vertex++) {
            for (int index = 0; index < 3; index++) {
                position[vertex][index] = quad.posByIndex(vertex, index);
            }
            u[vertex] = quad.u(vertex);
            v[vertex] = quad.v(vertex);
        }
        for (int vertex = 0; vertex < 4; vertex++) {
            float here = position[vertex][axis];
            float kept = Math.clamp(here, from, to);
            if (kept == here) {
                continue;
            }
            // The corner next to this one along the cut tells how the texture runs.
            int next = (vertex + 1) % 4;
            int along = Math.abs(position[next][axis] - here) > EPSILON ? next : (vertex + 3) % 4;
            float there = position[along][axis];
            if (Math.abs(there - here) <= EPSILON) {
                continue;
            }
            float share = (kept - there) / (here - there);
            float[] moved = position[vertex].clone();
            moved[axis] = kept;
            quad.pos(vertex, moved[0], moved[1], moved[2]);
            quad.uv(vertex, u[along] + share * (u[vertex] - u[along]), v[along] + share * (v[vertex] - v[along]));
        }
    }
}

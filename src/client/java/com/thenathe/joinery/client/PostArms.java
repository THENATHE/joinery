package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.PieceDrawing;
import com.thenathe.joinery.cells.Rail;
import java.util.List;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Draws the rails between fence posts, panes and walls that stand in the quarters of shared spaces, and from those to
 * ordinary ones beside them. A rail is the block's own side model, cut to length, moved to the post and turned to where
 * the rail leads, so every fence, pane and wall, modded ones too, joins in its own look.
 *
 * <p>As in the game each post draws half of a rail, from its own middle to half way to the other post. There the two
 * halves meet, and at the post the end is hidden inside it.
 */
final class PostArms {
    private static final float EPSILON = 1.0E-4f;
    /** How long the arm of a model is, from the middle of its post to the edge of the block. */
    private static final float ARM = 0.5f;
    /** A rail at an angle runs on inside the post. This much lower, its top doesn't flicker where the post is as high. */
    private static final float SUNK = 0.001f;

    private PostArms() {}

    static void emit(List<Rail> rails, QuadEmitter emitter, AsJoined level, BlockPos pos, RandomSource random) {
        for (Rail rail : rails) {
            BlockState look = rail.look();
            emitter.pushTransform(quad -> shape(quad, rail, look));
            random.setSeed(look.getSeed(pos));
            var model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(look);
            PieceDrawing.run(() -> model.emitQuads(emitter, level.around(rail), pos, look, random, direction -> false));
            emitter.popTransform();
        }
    }

    /** Turns a face of a post with one arm into its part of the rail. False for what belongs to the post. */
    private static boolean shape(MutableQuadView quad, Rail rail, BlockState look) {
        Direction side = rail.side();
        int axis = side.getAxis().ordinal();
        AABB post = look.getBlock().defaultBlockState().getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty()).bounds();
        boolean positive = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        float postEdge = (float) (positive ? post.max(side.getAxis()) : post.min(side.getAxis()));
        float half = (float) rail.length() / 32;
        if (rail.isDiagonal() || half > ARM) {
            // The arms of panes end at the edge of the post. Turned, they would leave a gap there. And an arm is only
            // half a block long, so a longer rail would leave one half way.
            stretch(quad, axis, postEdge, half);
        }
        // A short rail has the outer end of the arm, so that the joint half way looks like that between two blocks.
        float slide = Math.max(0, ARM - half);
        float near = slide + (rail.start() > 0 ? rail.start() / 16f : beginsInMiddle(rail) ? 0 : Math.abs(postEdge - 0.5f));
        float from = positive ? 0.5f + near : 0.5f - slide - half;
        float to = positive ? 0.5f + slide + half : 0.5f - near;
        float least = Float.MAX_VALUE;
        float most = -Float.MAX_VALUE;
        for (int vertex = 0; vertex < 4; vertex++) {
            least = Math.min(least, quad.posByIndex(vertex, axis));
            most = Math.max(most, quad.posByIndex(vertex, axis));
        }
        boolean arm = positive ? most > postEdge + EPSILON : least < postEdge - EPSILON;
        if (!arm || most <= from + EPSILON || least >= to - EPSILON) {
            return false;
        }
        cut(quad, axis, from, to);
        quad.translate(-slide * side.getStepX(), 0, -slide * side.getStepZ());
        if (rail.isDiagonal()) {
            turn(quad, rail, side);
        }
        Piece piece = rail.from();
        quad.translate(piece.dx() / 16f, piece.dy() / 16f, piece.dz() / 16f);
        quad.cullFace(null);
        return true;
    }

    /** Whether a rail runs into its post. Straight ones only touch it, unless it is a wall whose post may be hidden. */
    private static boolean beginsInMiddle(Rail rail) {
        return rail.isDiagonal() || rail.look().getBlock() instanceof WallBlock;
    }

    /** Draws the near end of an arm into the middle of its post, and the far end out where the rail is longer than an arm. */
    private static void stretch(MutableQuadView quad, int axis, float postEdge, float half) {
        float longer = Math.max(1, half / ARM);
        for (int vertex = 0; vertex < 4; vertex++) {
            float here = quad.posByIndex(vertex, axis);
            float moved = Math.abs(here - postEdge) < EPSILON ? 0.5f : 0.5f + (here - 0.5f) * longer;
            quad.pos(vertex, axis == 0 ? moved : quad.x(vertex), quad.y(vertex), axis == 0 ? quad.z(vertex) : moved);
        }
    }

    /** Turns a face about the middle of the block, from the side its arm was made for to where the rail leads. */
    private static void turn(MutableQuadView quad, Rail rail, Direction side) {
        float length = (float) rail.length();
        float cos = (side.getStepX() * rail.dx() + side.getStepZ() * rail.dz()) / length;
        float sin = (side.getStepX() * rail.dz() - side.getStepZ() * rail.dx()) / length;
        for (int vertex = 0; vertex < 4; vertex++) {
            float x = quad.x(vertex) - 0.5f;
            float z = quad.z(vertex) - 0.5f;
            quad.pos(vertex, 0.5f + x * cos - z * sin, quad.y(vertex) - SUNK, 0.5f + x * sin + z * cos);
        }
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

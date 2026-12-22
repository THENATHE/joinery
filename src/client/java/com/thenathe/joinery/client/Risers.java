package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.PieceDrawing;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RedstoneSide;

/**
 * Draws redstone dust climbing a step. The game has a model for dust that runs up the side of a block; this is that
 * strip, moved to where the lower dust lies and cut down to the height of the step.
 */
final class Risers {
    private static final float EPSILON = 1.0E-4f;

    private Risers() {}

    /**
     * Draws the strip on one side of the place where the lower dust lies.
     *
     * @param dust the lower dust, which gives the strip its colour
     * @param side the side of that place the step is on
     * @param x how far the place is moved from the block being drawn, in blocks, and so for {@code y} and {@code z}
     * @param size one for full-size dust, a half for the quarter-size kind
     * @param rise the height of the step, in blocks
     */
    static void emit(BlockState dust, Direction side, float x, float y, float z, float size, float rise, QuadEmitter emitter,
            BlockAndTintGetter level, BlockPos pos, RandomSource random) {
        BlockState climbing = dust.getBlock().defaultBlockState()
                .setValue(RedstoneWireBlock.POWER, dust.getValue(RedstoneWireBlock.POWER))
                .setValue(RedstoneWireBlock.PROPERTY_BY_DIRECTION.get(side), RedstoneSide.UP);
        for (Direction other : Direction.Plane.HORIZONTAL) {
            if (other != side) {
                climbing = climbing.setValue(RedstoneWireBlock.PROPERTY_BY_DIRECTION.get(other), RedstoneSide.NONE);
            }
        }
        BlockState look = climbing;
        emitter.pushTransform(quad -> {
            // The model also holds the line on the floor, which lies flat; only the upright strip is wanted.
            boolean upright = Math.abs(quad.y(0) - quad.y(1)) > EPSILON || Math.abs(quad.y(0) - quad.y(2)) > EPSILON;
            if (!upright) {
                return false;
            }
            for (int vertex = 0; vertex < 4; vertex++) {
                quad.pos(vertex, 0.5f + (quad.x(vertex) - 0.5f) * size + x, quad.y(vertex) * rise + y,
                        0.5f + (quad.z(vertex) - 0.5f) * size + z);
            }
            quad.cullFace(null);
            if (quad.tintIndex() != -1) {
                BlockTintSource tint = Minecraft.getInstance().getBlockColors().getTintSource(look, quad.tintIndex());
                if (tint != null) {
                    quad.multiplyColor(0xFF000000 | tint.colorInWorld(look, level, pos));
                }
                quad.tintIndex(-1);
            }
            return true;
        });
        random.setSeed(look.getSeed(pos));
        var model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(look);
        PieceDrawing.run(() -> model.emitQuads(emitter, level, pos, look, random, direction -> false));
        emitter.popTransform();
    }
}

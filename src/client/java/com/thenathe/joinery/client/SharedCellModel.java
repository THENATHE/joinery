package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.PieceDrawing;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Wraps every block that can be a host. In a shared space it draws the host where it stands and then the other
 * pieces. This goes through Fabric's renderer interface, which Sodium also implements, so one path serves both.
 */
final class SharedCellModel extends WrapperBlockStateModel {
    private static final Predicate<Direction> DRAW_ALL_FACES = direction -> false;

    SharedCellModel(BlockStateModel wrapped) {
        super(wrapped);
    }

    private static Cell cellAt(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        Cell cell = ClientCells.get(pos);
        // A piece is drawn through its block's finished model, which may be this class inside another mod's wrapper.
        // One equal to the host would then draw the whole space again, without end.
        // A block drawn somewhere other than the world's grid, such as one on a piston, isn't the host.
        return cell != null && !PieceDrawing.isActive() && level.getBlockState(pos) == state ? cell : null;
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
            Predicate<Direction> cullTest) {
        Cell cell = cellAt(level, pos, state);
        if (cell == null) {
            super.emitQuads(emitter, level, pos, state, random, cullTest);
            return;
        }
        Piece host = cell.host(state);
        // The renderer shifts flowers and grass at random; pieces take that back to stand exactly in their slots.
        Vec3 shift = state.getOffset(pos);
        if (host.isMoved() || !shift.equals(Vec3.ZERO)) {
            emit(wrapped, host, shift, emitter, level, pos, random);
        } else {
            super.emitQuads(emitter, level, pos, state, random, cullTest);
        }
        var models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        for (Piece part : cell.parts()) {
            random.setSeed(part.state().getSeed(pos));
            emit(models.get(part.state()), part, shift, emitter, level, pos, random);
        }
    }

    private static void emit(BlockStateModel model, Piece piece, Vec3 shift, QuadEmitter emitter, BlockAndTintGetter level,
            BlockPos pos, RandomSource random) {
        float x = (float) (piece.dx() / 16.0 - shift.x);
        float y = (float) (piece.dy() / 16.0 - shift.y);
        float z = (float) (piece.dz() / 16.0 - shift.z);
        emitter.pushTransform(quad -> {
            for (int vertex = 0; vertex < 4; vertex++) {
                quad.pos(vertex, quad.x(vertex) + x, quad.y(vertex) + y, quad.z(vertex) + z);
            }
            // Its faces no longer line up with the neighbours that would hide them.
            quad.cullFace(null);
            if (quad.tintIndex() != -1) {
                // The renderer would ask for the host's colours.
                BlockTintSource tint = Minecraft.getInstance().getBlockColors().getTintSource(piece.state(), quad.tintIndex());
                if (tint != null) {
                    quad.multiplyColor(0xFF000000 | tint.colorInWorld(piece.state(), level, pos));
                }
                quad.tintIndex(-1);
            }
            return true;
        });
        PieceDrawing.run(() -> model.emitQuads(emitter, level, pos, piece.state(), random, DRAW_ALL_FACES));
        emitter.popTransform();
    }

    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return cellAt(level, pos, state) == null ? super.createGeometryKey(level, pos, state, random) : null;
    }
}

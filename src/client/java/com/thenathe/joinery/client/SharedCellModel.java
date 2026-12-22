package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.MiniLinks;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.Posts;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.BooleanOp;
import java.util.List;
import com.thenathe.joinery.cells.Sharing;
import com.thenathe.joinery.cells.SharePlan;
import com.thenathe.joinery.cells.Spot;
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
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Wraps every block that can be a host. In a shared space it draws the host where it stands and then the other
 * pieces. This goes through Fabric's renderer interface, which Sodium also implements, so one path serves both.
 */
final class SharedCellModel extends WrapperBlockStateModel {
    private static final Predicate<Direction> DRAW_ALL_FACES = direction -> false;
    private static final float DRAWN_IN = 0.996f;
    private static final float LIFT = 0.002f;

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
        MiniLinks.View view = ClientCells.view(level);
        List<Piece> posts = Posts.in(cell, state);
        // The renderer shifts flowers and grass at random; pieces take that back to stand exactly in their slots.
        Vec3 shift = state.getOffset(pos);
        if (Posts.isPost(host) && Posts.hidesPost(view, pos, host, posts)) {
            // A wall that runs straight on is all rail.
        } else if (Mini.is(host)) {
            emitSmall(host, shift, emitter, level, pos, random);
        } else if (runsThroughAnotherPiece(host, cell.pieces(state))) {
            emitDrawnIn(wrapped, host, shift, emitter, level, pos, random);
        } else if (host.isMoved() || !shift.equals(Vec3.ZERO)) {
            emit(wrapped, host, shift, emitter, level, pos, random);
        } else {
            super.emitQuads(emitter, level, pos, state, random, cullTest);
        }
        if (host.state().getBlock() instanceof RedstoneWireBlock && !Mini.is(host)) {
            emitStepsDown(host, shift, emitter, level, pos, random);
        }
        var models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        for (Piece part : cell.parts()) {
            if (Posts.isPost(part) && Posts.hidesPost(view, pos, part, posts)) {
                continue;
            }
            random.setSeed(part.state().getSeed(pos));
            if (Mini.is(part)) {
                emitSmall(part, shift, emitter, level, pos, random);
            } else if (runsThroughAnotherPiece(part, cell.pieces(state))) {
                emitDrawnIn(models.get(part.state()), part, shift, emitter, level, pos, random);
            } else {
                emit(models.get(part.state()), part, shift, emitter, level, pos, random);
            }
        }
        PostArms.emit(cell, state, emitter, level, pos, random);
    }

    /**
     * Full-size dust lying on a slab is joined to dust beside its space that lies lower. The game draws both flat;
     * the strip down the step between them is added here, by the higher of the two.
     */
    private static void emitStepsDown(Piece dust, Vec3 shift, QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, RandomSource random) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (!dust.state().getValue(RedstoneWireBlock.PROPERTY_BY_DIRECTION.get(side)).isConnected()) {
                continue;
            }
            BlockPos beside = pos.relative(side);
            BlockState lower = level.getBlockState(beside);
            if (!(lower.getBlock() instanceof RedstoneWireBlock)) {
                continue;
            }
            Cell cell = ClientCells.get(beside);
            Piece lying = cell == null ? new Piece(lower, 0, 0, 0) : cell.host(lower);
            int rise = dust.dy() - lying.dy();
            if (rise > 0 && !Mini.is(lying)) {
                Risers.emit(lower, side.getOpposite(), (float) (side.getStepX() - shift.x), (float) (lying.dy() / 16.0 - shift.y),
                        (float) (side.getStepZ() - shift.z), 1, rise / 16f, emitter, level, pos, random);
            }
        }
    }

    /** True for a carpet that runs under or through another piece of its space: stairs, a bed's feet, an end rod. */
    private static boolean runsThroughAnotherPiece(Piece piece, List<Piece> pieces) {
        VoxelShape shape = piece.outline();
        if (!SharePlan.isFlat(shape)) {
            return false;
        }
        for (Piece other : pieces) {
            if (other != piece && Shapes.joinIsNotEmpty(shape, other.outline(), BooleanOp.AND)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Draws a carpet a hair smaller. Where it runs through another piece its faces would lie exactly in that piece's
     * faces and flicker; drawn in a little, that part is hidden inside the piece and the rest looks the same.
     */
    private static void emitDrawnIn(BlockStateModel model, Piece piece, Vec3 shift, QuadEmitter emitter, BlockAndTintGetter level,
            BlockPos pos, RandomSource random) {
        emitter.pushTransform(quad -> {
            for (int vertex = 0; vertex < 4; vertex++) {
                quad.pos(vertex, 0.5f + (quad.x(vertex) - 0.5f) * DRAWN_IN, quad.y(vertex) + LIFT, 0.5f + (quad.z(vertex) - 0.5f) * DRAWN_IN);
            }
            return true;
        });
        emit(model, piece, shift, emitter, level, pos, random);
        emitter.popTransform();
    }

    /**
     * Draws quarter-size redstone: the game's own model at half size, standing on the middle of its floor. A line is
     * drawn with arms towards what it joins, which no block state of the piece itself records.
     */
    private static void emitSmall(Piece piece, Vec3 shift, QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, RandomSource random) {
        BlockState look = piece.state();
        MiniLinks.View view = ClientCells.view(level);
        if (Mini.isWire(piece)) {
            look = MiniLinks.drawn(view, pos, piece);
        }
        emit(Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(look), piece.withState(look), shift, emitter, level,
                pos, random);
        if (Mini.isWire(piece)) {
            BlockState dust = look;
            // Where the line joins something that stands higher, it runs up the step between them.
            MiniLinks.climbs(view, Spot.of(pos, piece)).forEach((side, rise) -> Risers.emit(dust, side,
                    (float) (piece.dx() / 16.0 - shift.x), (float) (piece.dy() / 16.0 - shift.y), (float) (piece.dz() / 16.0 - shift.z),
                    0.5f, rise / 16f, emitter, level, pos, random));
        }
    }

    private static void emit(BlockStateModel model, Piece piece, Vec3 shift, QuadEmitter emitter, BlockAndTintGetter level,
            BlockPos pos, RandomSource random) {
        float x = (float) (piece.dx() / 16.0 - shift.x);
        float y = (float) (piece.dy() / 16.0 - shift.y);
        float z = (float) (piece.dz() / 16.0 - shift.z);
        float size = Mini.is(piece) ? 0.5f : 1;
        emitter.pushTransform(quad -> {
            for (int vertex = 0; vertex < 4; vertex++) {
                quad.pos(vertex, 0.5f + (quad.x(vertex) - 0.5f) * size + x, quad.y(vertex) * size + y,
                        0.5f + (quad.z(vertex) - 0.5f) * size + z);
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

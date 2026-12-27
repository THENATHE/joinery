package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.Faces;
import com.thenathe.joinery.cells.Fencing;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.MiniLinks;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.PieceDrawing;
import com.thenathe.joinery.cells.Posts;
import com.thenathe.joinery.cells.RedstoneRule;
import com.thenathe.joinery.cells.Sharing;
import com.thenathe.joinery.cells.Spot;
import java.util.List;
import java.util.Map;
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
            Fencing beside = besidePosts(level, pos, state);
            if (!beside.rails().isEmpty()) {
                emitFence(beside, emitter, level, pos, random, cullTest);
                return;
            }
            Piece dust = new Piece(state, 0, 0, 0);
            Map<Direction, Integer> climbs = runsOverSteps(level, pos, state) ? DustSteps.climbs(dust, level, pos) : Map.of();
            if (climbs.isEmpty()) {
                super.emitQuads(emitter, level, pos, state, random, cullTest);
            } else {
                emitDust(dust, Vec3.ZERO, emitter, level, pos, random);
            }
            return;
        }
        boolean resting = RedstoneRule.rests(Minecraft.getInstance().level);
        Piece host = resting ? Mini.atRest(cell.host(state)) : cell.host(state);
        var models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        MiniLinks.View view = ClientCells.view(level);
        Fencing fencing = Fencing.of(view, pos);
        AsJoined joined = new AsJoined(level, view, pos, fencing);
        // The renderer shifts flowers and grass at random; pieces take that back to stand exactly in their slots.
        Vec3 shift = state.getOffset(pos);
        Piece shown = fencing.shown(host);
        if (shown == null) {
            // A wall that runs straight on is all rail.
        } else if (shown != host) {
            emit(models.get(shown.state()), shown, shift, emitter, level, joined.around(shown), pos, random);
        } else if (Mini.is(host)) {
            emitSmall(host, shift, emitter, level, pos, random);
        } else if (state.getBlock() instanceof RedstoneWireBlock) {
            emitDust(host, shift, emitter, level, pos, random);
        } else if (cell.runsThroughAnotherPiece(state, host)) {
            emitDrawnIn(wrapped, host, shift, emitter, level, pos, random);
        } else if (host.isMoved() || !shift.equals(Vec3.ZERO)) {
            emit(wrapped, host, shift, emitter, level, seenBy(host, level, joined), pos, random);
        } else {
            super.emitQuads(emitter, seenBy(host, level, joined), pos, state, random, cullTest);
        }
        for (Piece part : cell.parts()) {
            if (fencing.shown(part) == null) {
                continue;
            }
            random.setSeed(part.state().getSeed(pos));
            if (Mini.is(part)) {
                Piece small = resting ? Mini.atRest(part) : part;
                emitSmall(small, shift, emitter, level, pos, random);
                emitRunOnAbove(small, shift, emitter, level, pos, random);
            } else if (cell.runsThroughAnotherPiece(state, part)) {
                emitDrawnIn(models.get(part.state()), part, shift, emitter, level, pos, random);
            } else {
                emit(models.get(part.state()), part, shift, emitter, level, seenBy(part, level, joined), pos, random);
            }
        }
        PostArms.emit(fencing.rails(), emitter, joined, pos, random);
    }

    /** A fence, pane or wall sees the world as its rails join it; everything else sees it as it is. */
    private static BlockAndTintGetter seenBy(Piece piece, BlockAndTintGetter level, AsJoined joined) {
        return Posts.hasArms(piece.state()) ? joined.around(piece) : level;
    }

    /** How an ordinary fence, pane or wall stands with posts around it. Without rails for anything else. */
    private static Fencing besidePosts(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        boolean mayBeJoined = Posts.hasArms(state) && !PieceDrawing.isActive() && ClientCells.mayHavePostsNear(pos) && level.getBlockState(pos) == state;
        return mayBeJoined ? Fencing.of(ClientCells.view(level), pos) : Fencing.NONE;
    }

    /** An ordinary fence that is joined to a post at an angle: without the arms that would miss it, and with the rail that doesn't. */
    private static void emitFence(Fencing fencing, QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, RandomSource random,
            Predicate<Direction> cullTest) {
        BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(fencing.middle());
        AsJoined joined = new AsJoined(level, ClientCells.view(level), pos, fencing);
        Piece middle = new Piece(fencing.middle(), 0, 0, 0);
        PieceDrawing.run(() -> model.emitQuads(emitter, joined.around(middle), pos, fencing.middle(), random, cullTest));
        PostArms.emit(fencing.rails(), emitter, joined, pos, random);
    }

    /** The game's own dust in a shared space, with the strips up and down the steps around it. */
    private void emitDust(Piece dust, Vec3 shift, QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, RandomSource random) {
        Map<Direction, Integer> climbs = DustSteps.climbs(dust, level, pos);
        BlockState look = DustSteps.withoutStrips(dust.state(), climbs);
        BlockStateModel model = look == dust.state() ? wrapped : Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(look);
        emit(model, dust.withState(look), shift, emitter, level, pos, random);
        DustSteps.emitUp(dust, climbs, shift, emitter, level, pos, random);
        DustSteps.emitDown(dust, shift, emitter, level, pos, random);
    }

    /** Whether dust that lies in a space of its own may run up a step the game draws nothing on. */
    private static boolean runsOverSteps(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return state.getBlock() instanceof RedstoneWireBlock && !PieceDrawing.isActive() && ClientConfig.get().redstoneDrawnOverEdges
                && level.getBlockState(pos) == state;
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
     * Draws redstone of Joinery's own: the game's model, at half size in a quarter, turned with the surface it lies on.
     * A line is drawn with arms towards what it joins, which no block state of the piece itself records.
     */
    private static void emitSmall(Piece lying, Vec3 shift, QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, RandomSource random) {
        SurfaceLook.emitOn(lying.heldFrom(), emitter, () -> emitOnFloor(lying, shift, emitter, level, pos, random));
    }

    private static void emitOnFloor(Piece lying, Vec3 shift, QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, RandomSource random) {
        Piece piece = Faces.toFloor(lying);
        MiniLinks.View view = ClientCells.view(level);
        BlockState look = Mini.isWire(lying) ? MiniLinks.drawn(view, pos, lying) : piece.state();
        emit(Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(look), piece.withState(look), shift, emitter, level,
                pos, random);
        if (Mini.isWire(lying)) {
            Direction surface = lying.heldFrom();
            float size = Mini.is(piece) ? 0.5f : 1;
            // Where the line joins something that stands higher, it runs up the step between them.
            MiniLinks.climbs(view, Spot.of(pos, lying)).forEach((side, rise) -> Risers.emit(look, Faces.toFloor(surface, side),
                    (float) (piece.dx() / 16.0 - shift.x), (float) (piece.dy() / 16.0 - shift.y), (float) (piece.dz() / 16.0 - shift.z),
                    size, rise / 16f, emitter, level, pos, random));
            if (ClientConfig.get().redstoneDrawnOverEdges && size < 1) {
                MiniLinks.meetsMiddle(view, Spot.of(pos, lying)).forEach(side -> Risers.emitToMiddle(look, Faces.toFloor(surface, side),
                        piece, shift, emitter, level, pos, random));
            }
        }
    }

    /** A line up a wall that reaches something on a slab on top of that wall runs on up the side of the slab. */
    private static void emitRunOnAbove(Piece line, Vec3 shift, QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, RandomSource random) {
        int gap = Mini.isWire(line) ? MiniLinks.gapAbove(ClientCells.view(level), Spot.of(pos, line)) : 0;
        if (gap > 0) {
            Direction wall = line.heldFrom();
            float size = Mini.isWhole(line) ? 1 : 0.5f;
            // The strip is drawn on the side of a place that lies against the wall, on a level with the wall's top.
            float reach = (1 - size) / 2;
            Risers.emit(line.state(), wall, (float) (line.dx() / 16.0 + wall.getStepX() * reach - shift.x), (float) (1 - shift.y),
                    (float) (line.dz() / 16.0 + wall.getStepZ() * reach - shift.z), size, gap / 16f, emitter, level, pos, random);
        }
    }

    private static void emit(BlockStateModel model, Piece piece, Vec3 shift, QuadEmitter emitter, BlockAndTintGetter level,
            BlockPos pos, RandomSource random) {
        emit(model, piece, shift, emitter, level, level, pos, random);
    }

    /** Draws a piece in its place. {@code seen} is the world as its model is to find it, which for a fence isn't the world as it is. */
    private static void emit(BlockStateModel model, Piece piece, Vec3 shift, QuadEmitter emitter, BlockAndTintGetter level,
            BlockAndTintGetter seen, BlockPos pos, RandomSource random) {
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
        PieceDrawing.run(() -> model.emitQuads(emitter, seen, pos, piece.state(), random, DRAW_ALL_FACES));
        emitter.popTransform();
    }

    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        boolean fixed = cellAt(level, pos, state) == null && !runsOverSteps(level, pos, state) && besidePosts(level, pos, state).rails().isEmpty();
        return fixed ? super.createGeometryKey(level, pos, state, random) : null;
    }
}

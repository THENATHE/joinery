package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.Spot;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import net.minecraft.world.phys.Vec3;

/**
 * The game's own dust where it runs over a step that the game draws nothing on, or draws at the wrong height: up a
 * tower of slabs, or to and from dust that lies on a slab in a shared space.
 */
final class DustSteps {
    private static final int BLOCK = 16;

    private DustSteps() {}

    /**
     * How high dust climbs on each side to what it is joined to a block higher, in sixteenths. Only sides are named
     * where that isn't what the game draws by itself.
     */
    static Map<Direction, Integer> climbs(Piece dust, BlockAndTintGetter level, BlockPos pos) {
        Map<Direction, Integer> climbs = new EnumMap<>(Direction.class);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            RedstoneSide arm = dust.state().getValue(RedstoneWireBlock.PROPERTY_BY_DIRECTION.get(side));
            if (!arm.isConnected() || level.getBlockState(pos.above()).isRedstoneConductor(level, pos.above())) {
                continue;
            }
            Integer above = heightOfDust(level, pos.relative(side).above(), side.getOpposite());
            if (above == null) {
                continue;
            }
            int rise = BLOCK + above - dust.dy();
            if (rise > 0 && (arm != RedstoneSide.UP || rise != BLOCK)) {
                climbs.put(side, rise);
            }
        }
        return climbs;
    }

    /** How high above the floor of a space the dust there lies that reaches one of its sides, or null without any. */
    private static Integer heightOfDust(BlockAndTintGetter level, BlockPos pos, Direction side) {
        BlockState state = level.getBlockState(pos);
        Cell cell = ClientCells.get(pos);
        if (cell == null) {
            return state.getBlock() instanceof RedstoneWireBlock ? 0 : null;
        }
        List<Piece> pieces = cell.pieces(state);
        return pieces.stream().filter(piece -> piece.state().getBlock() instanceof RedstoneWireBlock && piece.heldFrom() == Direction.DOWN
                && Spot.of(pos, piece).isAtBorder(side)).map(Piece::dy).findFirst().orElse(null);
    }

    /** The dust without the strips the game would draw where they are drawn here. */
    static BlockState withoutStrips(BlockState dust, Map<Direction, Integer> climbs) {
        BlockState look = dust;
        for (Direction side : climbs.keySet()) {
            look = look.setValue(RedstoneWireBlock.PROPERTY_BY_DIRECTION.get(side), RedstoneSide.SIDE);
        }
        return look;
    }

    static void emitUp(Piece dust, Map<Direction, Integer> climbs, Vec3 shift, QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos,
            RandomSource random) {
        climbs.forEach((side, rise) -> Risers.emit(dust.state(), side, (float) -shift.x, (float) (dust.dy() / 16.0 - shift.y),
                (float) -shift.z, 1, rise / 16f, emitter, level, pos, random));
    }

    /**
     * Full-size dust lying on a slab is joined to dust beside its space that lies lower. The game draws both flat;
     * the strip down the step between them is added here, by the higher of the two.
     */
    static void emitDown(Piece dust, Vec3 shift, QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, RandomSource random) {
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
}

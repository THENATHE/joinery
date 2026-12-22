package com.thenathe.joinery.cells;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The power that reaches a quarter-size piece from everything that isn't a small line: the blocks around its space,
 * the levers and buttons in it, and small repeaters and comparators facing it.
 */
final class MiniPower {
    private MiniPower() {}

    /** Power, zero to fifteen, a line gets from outside its network. */
    static int intoLine(ServerLevel level, Spot line) {
        BlockPos pos = line.pos();
        MiniLinks.View view = MiniLinks.View.of(level);
        int power = fromSwitches(level, line);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            for (Spot next : MiniLinks.beside(view, line, side)) {
                Piece piece = MiniLinks.at(view, next);
                if (Mini.isDiode(piece) && Mini.output(piece) == side.getOpposite()) {
                    power = Math.max(power, Mini.outputPower(piece));
                }
            }
            BlockPos beside = line.step(side).pos();
            if (!beside.equals(pos)) {
                power = Math.max(power, fromBlock(level, beside, side));
            }
        }
        power = Math.max(power, fromBlock(level, pos.above(), Direction.UP));
        if (line.dy() == 0) {
            power = Math.max(power, fromBlock(level, pos.below(), Direction.DOWN));
        }
        return power;
    }

    /**
     * What a block beside the space gives a line, as it would give full-size dust lying there. Full-size dust passes
     * on one less than it has. A solid block passes on what powers it, but not what dust gave it: otherwise a line
     * and the dust on the other side of a block would keep each other lit for ever.
     */
    private static int fromBlock(ServerLevel level, BlockPos pos, Direction towards) {
        if (!level.isLoaded(pos)) {
            return 0;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof RedstoneWireBlock) {
            return towards.getAxis().isHorizontal() ? Math.max(0, state.getValue(RedstoneWireBlock.POWER) - 1) : 0;
        }
        if (Mini.isPort(state)) {
            // Its small pieces are neighbours in the network; only its levers and buttons count as outside.
            return CellSignals.ofParts(level, pos, towards, false);
        }
        if (state.isRedstoneConductor(level, pos)) {
            return strongPowerInto(level, pos);
        }
        return state.getSignal(level, pos, towards);
    }

    private static int strongPowerInto(ServerLevel level, BlockPos block) {
        MiniLinks.View view = MiniLinks.View.of(level);
        int power = 0;
        for (Direction side : Direction.values()) {
            BlockPos pos = block.relative(side);
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof RedstoneWireBlock) {
                continue;
            }
            if (Mini.isPort(state)) {
                power = Math.max(power, MiniLinks.emitted(view, pos, side.getOpposite(), false));
                power = Math.max(power, CellSignals.ofParts(level, pos, side, true));
            } else {
                power = Math.max(power, state.getDirectSignal(level, pos, side));
            }
        }
        return power;
    }

    /** Fifteen when a lever or button of the same space is on and stands in the line's quarter or one beside it. */
    private static int fromSwitches(ServerLevel level, Spot spot) {
        Cell cell = CellLevel.of(level).get(spot.pos());
        for (Piece piece : cell.pieces(level.getBlockState(spot.pos()))) {
            boolean on = Sharing.worksAsPiece(piece.state()) && piece.state().getValue(BlockStateProperties.POWERED);
            boolean opposite = piece.dx() == -spot.dx() && piece.dz() == -spot.dz();
            if (on && !opposite) {
                return 15;
            }
        }
        return 0;
    }

    /** The signal behind a repeater or comparator. */
    static int intoRear(ServerLevel level, Spot spot, Piece diode) {
        Direction back = diode.state().getValue(BlockStateProperties.HORIZONTAL_FACING);
        MiniLinks.View view = MiniLinks.View.of(level);
        List<Spot> joined = MiniLinks.beside(view, spot, back);
        Spot behind = spot.step(back);
        if (!joined.isEmpty()) {
            Piece piece = MiniLinks.at(view, joined.getFirst());
            if (Mini.isWire(piece)) {
                return Mini.power(piece);
            }
            return Mini.output(piece) == back.getOpposite() ? Mini.outputPower(piece) : 0;
        }
        BlockPos pos = behind.pos();
        if (pos.equals(spot.pos())) {
            return fromSwitches(level, behind);
        }
        if (!level.isLoaded(pos)) {
            return 0;
        }
        BlockState state = level.getBlockState(pos);
        if (Mini.isPort(state)) {
            return CellSignals.ofParts(level, pos, back, false);
        }
        int signal = level.getSignal(pos, back);
        if (state.getBlock() instanceof RedstoneWireBlock) {
            signal = Math.max(signal, state.getValue(RedstoneWireBlock.POWER));
        }
        return Mini.isComparator(diode) ? measured(level, pos, state, back, signal) : signal;
    }

    /** A comparator reads how full a container behind it is, directly or through one solid block, as the game's does. */
    private static int measured(ServerLevel level, BlockPos pos, BlockState state, Direction back, int signal) {
        if (state.hasAnalogOutputSignal()) {
            return state.getAnalogOutputSignal(level, pos, back.getOpposite());
        }
        if (signal < 15 && state.isRedstoneConductor(level, pos)) {
            BlockPos beyond = pos.relative(back);
            BlockState container = level.getBlockState(beyond);
            if (container.hasAnalogOutputSignal()) {
                return Math.max(signal, container.getAnalogOutputSignal(level, beyond, back.getOpposite()));
            }
        }
        return signal;
    }

    /**
     * The stronger of the signals at the two sides. A repeater is only locked by another repeater or comparator; a
     * comparator also takes dust and whatever else gives a signal there.
     */
    static int intoSide(ServerLevel level, Spot spot, Piece diode, boolean diodesOnly) {
        Direction back = diode.state().getValue(BlockStateProperties.HORIZONTAL_FACING);
        MiniLinks.View view = MiniLinks.View.of(level);
        int power = 0;
        for (Direction side : new Direction[] {back.getClockWise(), back.getCounterClockWise()}) {
            Spot beside = spot.step(side);
            List<Spot> joined = MiniLinks.beside(view, spot, side);
            if (!joined.isEmpty()) {
                Piece piece = MiniLinks.at(view, joined.getFirst());
                if (Mini.isWire(piece)) {
                    power = Math.max(power, diodesOnly ? 0 : Mini.power(piece));
                } else if (Mini.output(piece) == side.getOpposite()) {
                    power = Math.max(power, Mini.outputPower(piece));
                }
            } else if (!beside.pos().equals(spot.pos()) && level.isLoaded(beside.pos())
                    && !Mini.isPort(level.getBlockState(beside.pos()))) {
                power = Math.max(power, level.getControlInputSignal(beside.pos(), side, diodesOnly));
            }
        }
        return power;
    }
}

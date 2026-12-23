package com.thenathe.joinery.cells;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

/**
 * The power that reaches a quarter-size piece from everything that isn't a small line: the blocks around its space,
 * the levers, buttons and torches in it, and small repeaters and comparators facing it.
 */
final class MiniPower {
    /** How far from a line on a wall a lever or button may be to power it, in blocks. */
    private static final double NEAR = 3.0 / 16;

    private MiniPower() {}

    /**
     * What solid blocks pass on, for as long as the world stays as it is. The lines of one space ask this of the same
     * block below them, and it means looking at all that is around that block.
     */
    static final class ThroughBlocks {
        private final ServerLevel level;
        private final Long2IntOpenHashMap known = new Long2IntOpenHashMap(4);

        ThroughBlocks(ServerLevel level) {
            this.level = level;
            known.defaultReturnValue(-1);
        }

        private int into(BlockPos block) {
            long key = block.asLong();
            int power = known.get(key);
            if (power < 0) {
                power = strongPowerInto(level, block);
                known.put(key, power);
            }
            return power;
        }
    }

    /** Power, zero to fifteen, a line gets from outside its network, apart from full-size dust. */
    static int intoLine(ServerLevel level, MiniNet.Node node, ThroughBlocks throughBlocks) {
        Spot line = node.spot;
        if (Pulses.powers(level, line)) {
            return 15;
        }
        BlockPos pos = line.pos();
        MiniLinks.View view = MiniLinks.View.of(level);
        MiniNet net = CellLevel.of(level).net();
        int power = Math.max(fromSwitches(level, line), MiniObservers.intoLine(level, line));
        // Fifteen is the most there is, so whatever else is around makes no difference then.
        for (Direction side : line.sides()) {
            if (power < 15) {
                power = Math.max(power, net.fromDiodes(view, node, side));
            }
            if (power < 15 && line.isAtBorder(side)) {
                power = Math.max(power, fromBlock(level, pos.relative(side), side, throughBlocks));
            }
        }
        if (power < 15 && line.on() == Direction.DOWN) {
            power = Math.max(power, fromBlock(level, pos.above(), Direction.UP, throughBlocks));
        }
        if (power < 15 && line.liesOnNeighbour()) {
            power = Math.max(power, fromBlock(level, pos.relative(line.on()), line.on(), throughBlocks));
        }
        return power;
    }

    /**
     * What a block beside the space gives a line, as it would give full-size dust lying there. A solid block passes
     * on what powers it, but not what dust gave it: otherwise a line and the dust on the other side of a block would
     * keep each other lit for ever. Full-size dust itself is counted by {@link #fromDust}.
     */
    private static int fromBlock(ServerLevel level, BlockPos pos, Direction towards, ThroughBlocks throughBlocks) {
        if (!level.isLoaded(pos)) {
            return 0;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof RedstoneWireBlock) {
            // A lever or torch may share the dust's space.
            return CellSignals.ofParts(level, pos, towards, false);
        }
        if (Mini.isPort(state)) {
            // Its small pieces are neighbours in the network; only its levers and buttons count as outside.
            return CellSignals.ofParts(level, pos, towards, false);
        }
        if (state.isRedstoneConductor(level, pos)) {
            return throughBlocks.into(pos);
        }
        return state.getSignal(level, pos, towards);
    }

    /**
     * Power a line gets from the game's own dust beside its space or over an edge, which passes on one less than it has. With
     * {@code standingAlone} the dust only counts for what it would have without any small line.
     */
    static int fromDust(ServerLevel level, Spot line, boolean standingAlone, Map<BlockPos, Integer> known) {
        MiniLinks.View view = MiniLinks.View.of(level);
        int power = 0;
        for (Direction side : line.sides()) {
            if (!line.isAtBorder(side)) {
                continue;
            }
            for (Spot over : MiniLinks.dustOverTheEdge(view, line, side)) {
                power = Math.max(power, fromDust(level, over.pos(), standingAlone, known));
            }
            if (line.on() == Direction.DOWN) {
                power = Math.max(power, fromDust(level, line.pos().relative(side), standingAlone, known));
            }
        }
        return power;
    }

    private static int fromDust(ServerLevel level, BlockPos beside, boolean standingAlone, Map<BlockPos, Integer> known) {
        BlockState state = level.isLoaded(beside) ? level.getBlockState(beside) : null;
        if (state == null || !(state.getBlock() instanceof RedstoneWireBlock) || state.getValue(RedstoneWireBlock.POWER) == 0) {
            return 0;
        }
        return (standingAlone ? known.computeIfAbsent(beside, pos -> dustWithoutLines(level, pos)) : state.getValue(RedstoneWireBlock.POWER)) - 1;
    }

    /**
     * The strength full-size dust would have if no small line gave it any: what the blocks around it give, and
     * around the dust it is joined to. Dust that a small line holds up must not hold that line up in turn, or the
     * two would fade a step at a time once their source is gone.
     */
    static int dustWithoutLines(ServerLevel level, BlockPos dust) {
        return PortBlock.withoutLines(() -> {
            int power = 0;
            Set<BlockPos> seen = new HashSet<>();
            seen.add(dust);
            List<BlockPos> ring = List.of(dust);
            // Dust that many steps away gives that much less, so the search ends once nothing further can win.
            for (int distance = 0; power < 15 - distance && !ring.isEmpty(); distance++) {
                List<BlockPos> next = new ArrayList<>();
                for (BlockPos pos : ring) {
                    power = Math.max(power, ownPower(level, pos) - distance);
                    for (BlockPos joined : joinedDust(level, pos)) {
                        if (seen.add(joined)) {
                            next.add(joined);
                        }
                    }
                }
                ring = next;
            }
            return power;
        });
    }

    /** What a piece of full-size dust gets from everything but other dust. */
    private static int ownPower(ServerLevel level, BlockPos pos) {
        RedstoneWireBlock wire = (RedstoneWireBlock) level.getBlockState(pos).getBlock();
        return Math.max(wire.getBlockSignal(level, pos), CellSignals.intoDust(level, pos));
    }

    /** The lit full-size dust a piece of dust takes power from, the way the game joins it: beside it, and a block up or down. */
    private static List<BlockPos> joinedDust(ServerLevel level, BlockPos pos) {
        List<BlockPos> joined = new ArrayList<>(4);
        boolean coveredAbove = level.getBlockState(pos.above()).isRedstoneConductor(level, pos.above());
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = pos.relative(side);
            if (!level.isLoaded(beside)) {
                continue;
            }
            boolean solid = level.getBlockState(beside).isRedstoneConductor(level, beside);
            for (BlockPos candidate : List.of(beside, solid ? beside.above() : beside.below())) {
                boolean climbs = !candidate.equals(beside);
                if (climbs && solid && coveredAbove) {
                    continue;
                }
                BlockState state = level.getBlockState(candidate);
                if (state.getBlock() instanceof RedstoneWireBlock && state.getValue(RedstoneWireBlock.POWER) > 0) {
                    joined.add(candidate);
                }
            }
        }
        return joined;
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
                power = Math.max(power, CellSignals.ofParts(level, pos, side, true));
            } else if (Mini.isPort(state)) {
                power = Math.max(power, MiniLinks.emitted(view, pos, side.getOpposite(), false));
                power = Math.max(power, CellSignals.ofParts(level, pos, side, true));
            } else {
                power = Math.max(power, state.getDirectSignal(level, pos, side));
            }
        }
        return power;
    }

    /**
     * Fifteen when a lever or button of the same space is on and stands in the line's quarter or one beside it, or
     * when a redstone torch anywhere in the space is lit. Off the floor that quarter is whatever touches the line.
     */
    private static int fromSwitches(ServerLevel level, Spot spot) {
        if (SharedTorches.powers(level, spot.pos())) {
            return 15;
        }
        Cell cell = CellLevel.of(level).get(spot.pos());
        for (Piece piece : cell.parts()) {
            if (isSwitchedOnNear(cell, spot, piece)) {
                return 15;
            }
        }
        return isSwitchedOnNear(cell, spot, cell.host(level.getBlockState(spot.pos()))) ? 15 : 0;
    }

    private static boolean isSwitchedOnNear(Cell cell, Spot spot, Piece piece) {
        if (!Sharing.worksAsPiece(piece.state()) || !piece.state().getValue(BlockStateProperties.POWERED)) {
            return false;
        }
        return spot.on() == Direction.DOWN ? spot.isWhole() || piece.dx() != -spot.dx() || piece.dz() != -spot.dz() : touches(cell, spot, piece);
    }

    private static boolean touches(Cell cell, Spot spot, Piece piece) {
        return cell.parts().stream().filter(part -> Mini.is(part) && spot.holds(part)).anyMatch(line ->
                line.outline().bounds().inflate(NEAR).intersects(piece.outline().bounds()));
    }

    /** The signal behind a repeater or comparator. A lit torch in its space counts as that, whichever way it faces. */
    static int intoRear(ServerLevel level, Spot spot, Piece diode) {
        if (SharedTorches.powers(level, spot.pos()) || Pulses.powers(level, spot)) {
            return 15;
        }
        Direction back = Mini.output(diode).getOpposite();
        if (MiniObservers.power(level, spot, Mini.output(diode)) > 0) {
            return 15;
        }
        MiniLinks.View view = MiniLinks.View.of(level);
        List<Joint> joints = MiniLinks.joints(view, spot, back);
        Spot behind = spot.step(back);
        if (!joints.isEmpty()) {
            Piece piece = MiniLinks.at(view, joints.getFirst().spot());
            if (Mini.isWire(piece)) {
                return Mini.power(piece);
            }
            return Mini.output(piece) == joints.getFirst().at() ? Mini.outputPower(piece) : 0;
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
        if (state.getBlock() instanceof RedstoneWireBlock && spot.on() == Direction.DOWN) {
            signal = Math.max(signal, state.getValue(RedstoneWireBlock.POWER));
        }
        return Mini.isComparator(diode) ? measured(level, pos, state, back, signal) : signal;
    }

    /**
     * A comparator reads how full a container behind it is, directly or through one solid block, and an item frame
     * hanging on the far side of that block, as the game's does.
     */
    private static int measured(ServerLevel level, BlockPos pos, BlockState state, Direction back, int signal) {
        if (state.hasAnalogOutputSignal()) {
            return state.getAnalogOutputSignal(level, pos, back.getOpposite());
        }
        if (signal < 15 && state.isRedstoneConductor(level, pos)) {
            BlockPos beyond = pos.relative(back);
            BlockState container = level.getBlockState(beyond);
            int read = container.hasAnalogOutputSignal() ? container.getAnalogOutputSignal(level, beyond, back.getOpposite()) : -1;
            List<ItemFrame> frames = level.getEntitiesOfClass(ItemFrame.class, new AABB(beyond), frame -> frame.getDirection() == back);
            if (frames.size() == 1) {
                read = Math.max(read, frames.getFirst().getAnalogOutput());
            }
            return read < 0 ? signal : read;
        }
        return signal;
    }

    /**
     * The stronger of the signals at the two sides. A repeater is only locked by another repeater or comparator; a
     * comparator also takes dust and whatever else gives a signal there.
     */
    static int intoSide(ServerLevel level, Spot spot, Piece diode, boolean diodesOnly) {
        Direction output = Mini.output(diode);
        MiniLinks.View view = MiniLinks.View.of(level);
        int power = 0;
        for (Direction side : spot.sides()) {
            if (side.getAxis() == output.getAxis()) {
                continue;
            }
            if (!diodesOnly) {
                power = Math.max(power, MiniObservers.power(level, spot, side.getOpposite()));
            }
            Spot beside = spot.step(side);
            List<Joint> joints = MiniLinks.joints(view, spot, side);
            if (!joints.isEmpty()) {
                Piece piece = MiniLinks.at(view, joints.getFirst().spot());
                if (Mini.isWire(piece)) {
                    power = Math.max(power, diodesOnly ? 0 : Mini.power(piece));
                } else if (Mini.output(piece) == joints.getFirst().at()) {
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

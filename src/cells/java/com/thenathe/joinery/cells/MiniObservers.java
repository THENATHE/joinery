package com.thenathe.joinery.cells;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Small observers. Each fills an eighth of a block space and watches the eighth in front of it, which may lie in the
 * next space, and gives its pulse to the one behind it. Eighths are named by their place in a grid of half blocks.
 */
final class MiniObservers {
    /** How long an observer waits before its pulse, and how long that lasts, in ticks. */
    static final int DELAY = 2;
    private static final int HALF = 8;

    private MiniObservers() {}

    private static BlockPos eighth(BlockPos pos, Piece observer) {
        return new BlockPos(2 * pos.getX() + (observer.dx() > 0 ? 1 : 0), 2 * pos.getY() + (observer.dy() >= HALF ? 1 : 0),
                2 * pos.getZ() + (observer.dz() > 0 ? 1 : 0));
    }

    private static BlockPos spaceOf(BlockPos eighth) {
        return new BlockPos(eighth.getX() >> 1, eighth.getY() >> 1, eighth.getZ() >> 1);
    }

    /** The eighths a line, repeater or comparator lies in: one for a small piece, four for full-size dust. */
    private static List<BlockPos> eighthsOf(Spot spot) {
        List<BlockPos> eighths = List.of(BlockPos.ZERO);
        for (Direction.Axis axis : Direction.Axis.VALUES) {
            int middle = spot.middle(axis, BlockPos.ZERO);
            int first;
            int last;
            if (axis == spot.on().getAxis()) {
                boolean fromBelow = spot.on().getAxisDirection() == Direction.AxisDirection.NEGATIVE;
                first = Math.floorDiv(fromBelow ? middle : middle - 1, HALF);
                last = first;
            } else {
                first = Math.floorDiv(middle - spot.reach(), HALF);
                last = Math.floorDiv(middle + spot.reach() - 1, HALF);
            }
            List<BlockPos> longer = new ArrayList<>();
            for (BlockPos eighth : eighths) {
                for (int at = first; at <= last; at++) {
                    longer.add(eighth.relative(axis, at));
                }
            }
            eighths = longer;
        }
        return eighths;
    }

    private static Piece at(MiniLinks.View view, BlockPos eighth) {
        BlockPos pos = spaceOf(eighth);
        Cell cell = view.cell(pos);
        if (cell == null) {
            return null;
        }
        for (Piece piece : cell.parts()) {
            if (Mini.isObserver(piece) && eighth(pos, piece).equals(eighth)) {
                return piece;
            }
        }
        return null;
    }

    /** Whether an observer beside a line gives its pulse into it from that side. */
    static boolean joins(MiniLinks.View view, Spot line, Direction side) {
        for (BlockPos eighth : eighthsOf(line)) {
            Piece observer = at(view, eighth.relative(side));
            if (observer != null && Mini.output(observer) == side.getOpposite()) {
                return true;
            }
        }
        return false;
    }

    /** The pulse a piece of small redstone gets from an observer whose signal runs in the given direction. */
    static int power(ServerLevel level, Spot spot, Direction towards) {
        if (!CellLevel.of(level).mayHaveObserversNear(spot.pos())) {
            return 0;
        }
        return power(MiniLinks.View.of(level), eighthsOf(spot), towards);
    }

    private static int power(MiniLinks.View view, List<BlockPos> eighths, Direction towards) {
        for (BlockPos eighth : eighths) {
            Piece observer = at(view, eighth.relative(towards.getOpposite()));
            if (observer != null && Mini.output(observer) == towards && Mini.outputPower(observer) > 0) {
                return Mini.outputPower(observer);
            }
        }
        return 0;
    }

    static int intoLine(ServerLevel level, Spot line) {
        if (!CellLevel.of(level).mayHaveObserversNear(line.pos())) {
            return 0;
        }
        MiniLinks.View view = MiniLinks.View.of(level);
        List<BlockPos> eighths = eighthsOf(line);
        int power = 0;
        for (Direction towards : Direction.values()) {
            power = Math.max(power, power(view, eighths, towards));
        }
        return power;
    }

    /** Whether an observer's back is at the edge of its space, so that its pulse goes to what is beside the space. */
    static boolean givesOutOfSpace(Piece observer) {
        BlockPos eighth = eighth(BlockPos.ZERO, observer);
        return !spaceOf(eighth.relative(Mini.output(observer))).equals(BlockPos.ZERO);
    }

    /** The pieces of a space before a change to it, or null when no observer is near enough to see one. */
    static List<Piece> before(ServerLevel level, BlockPos pos) {
        return CellLevel.of(level).mayHaveObserversNear(pos) ? pieces(level, pos) : null;
    }

    private static List<Piece> pieces(ServerLevel level, BlockPos pos) {
        Cell cell = CellLevel.of(level).get(pos);
        BlockState host = level.getBlockState(pos);
        return cell == null ? List.of(new Piece(host, 0, 0, 0)) : cell.pieces(host);
    }

    /** Starts the observers in and around a space that see a difference to the pieces it had before. */
    static void compare(ServerLevel level, BlockPos pos, List<Piece> before) {
        if (before == null) {
            return;
        }
        List<Piece> after = pieces(level, pos);
        if (after.equals(before)) {
            return;
        }
        // What is the same before and after can't make a difference to any observer.
        List<Piece> gone = without(before, after);
        List<Piece> come = without(after, before);
        List<BlockPos> spaces = new ArrayList<>(List.of(pos));
        for (Direction side : Direction.values()) {
            spaces.add(pos.relative(side));
        }
        for (BlockPos space : spaces) {
            Cell cell = CellLevel.of(level).get(space);
            if (cell == null) {
                continue;
            }
            for (Piece observer : cell.parts()) {
                if (Mini.isObserver(observer)) {
                    BlockPos seen = eighth(space, observer).relative(Mini.output(observer).getOpposite());
                    if (spaceOf(seen).equals(pos) && !in(seen, gone).equals(in(seen, come))) {
                        see(level, space, observer);
                    }
                }
            }
        }
    }

    private static List<Piece> without(List<Piece> pieces, List<Piece> others) {
        return pieces.stream().filter(piece -> !others.contains(piece)).toList();
    }

    /** What stands in one eighth of a space. How strong a line is within one step of power is nothing to see. */
    private static Set<Piece> in(BlockPos eighth, List<Piece> pieces) {
        double x = (eighth.getX() & 1) / 2.0;
        double y = (eighth.getY() & 1) / 2.0;
        double z = (eighth.getZ() & 1) / 2.0;
        AABB box = new AABB(x, y, z, x + 0.5, y + 0.5, z + 0.5).deflate(1.0E-4);
        Set<Piece> inside = new HashSet<>();
        for (Piece piece : pieces) {
            VoxelShape shape = piece.outline();
            if (shape.toAabbs().stream().anyMatch(box::intersects)) {
                inside.add(piece.withData(0));
            }
        }
        return inside;
    }

    /** The game says the block at one side of a space has changed. What this mod changes itself is told by {@link #compare}. */
    static void blockChanged(ServerLevel level, BlockPos pos, Direction side) {
        CellStore store = CellLevel.of(level);
        Cell cell = store.get(pos);
        if (cell == null || !store.mayHaveObserversNear(pos) || store.changing == pos.relative(side).asLong()) {
            return;
        }
        for (Piece observer : cell.parts()) {
            if (Mini.isObserver(observer) && Mini.output(observer) == side.getOpposite()
                    && !spaceOf(eighth(BlockPos.ZERO, observer).relative(side)).equals(BlockPos.ZERO)) {
                see(level, pos, observer);
            }
        }
    }

    private static void see(ServerLevel level, BlockPos pos, Piece observer) {
        if (!observer.state().getValue(BlockStateProperties.POWERED) && !RedstoneRule.rests(level)) {
            MiniRedstone.startWait(level, Spot.of(pos, observer), DELAY);
        }
    }
}

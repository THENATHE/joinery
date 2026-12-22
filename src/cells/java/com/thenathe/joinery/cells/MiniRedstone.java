package com.thenathe.joinery.cells;

import com.thenathe.joinery.cells.MiniDiodes.RepeaterStep;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ComparatorMode;

/**
 * What quarter-size redstone does. The game's wiring never sees these pieces; this works out their power itself and
 * meets the rest of the world at the edges of each space, through the {@link PortBlock} that stands there.
 *
 * <p>Lines are settled a whole network at a time by {@link WirePass}. Around that, the saving ideas of Alternate
 * Current by Space Walker (MIT) are followed as well: a space is written once for all its lines, the lines of a
 * network are never told about each other, and every block around a changed network is told once, however many
 * changed lines it touches. Changes that arrive while a pass is running wait for it to finish, so nothing recurses.
 */
public final class MiniRedstone {
    private static final Map<ServerLevel, State> STATES = new WeakHashMap<>();

    private MiniRedstone() {}

    private static final class State {
        final Set<BlockPos> touched = new LinkedHashSet<>();
        final Set<BlockPos> loaded = new LinkedHashSet<>();
        final Set<BlockPos> lowered = new LinkedHashSet<>();
        final MiniTicks<Spot> ticks = new MiniTicks<>();
        boolean running;
    }

    private static State state(ServerLevel level) {
        return STATES.computeIfAbsent(level, key -> new State());
    }

    static void register() {
        Mini.register();
        ServerTickEvents.END_LEVEL_TICK.register(MiniRedstone::tick);
        // Waits aren't saved. Whatever was waiting when the chunk was put away is looked at again.
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> CellLevel.of(level).forEachIn(chunk.getPos(), (pos, cell) -> {
            if (Mini.hasAny(cell.parts())) {
                state(level).loaded.add(pos);
            }
        }));
    }

    private static void tick(ServerLevel level) {
        State state = state(level);
        if (!state.loaded.isEmpty()) {
            List<BlockPos> loaded = List.copyOf(state.loaded);
            state.loaded.clear();
            loaded.forEach(pos -> touched(level, pos));
        }
        if (!state.lowered.isEmpty()) {
            // By now the full-size dust around a network that was let down has settled too.
            List<BlockPos> lowered = List.copyOf(state.lowered);
            state.lowered.clear();
            lowered.forEach(pos -> touched(level, pos));
        }
        for (Spot spot : state.ticks.takeDue(level.getGameTime())) {
            if (level.isLoaded(spot.pos())) {
                finishWait(level, spot);
            }
        }
    }

    /** Something in or beside a space changed: its lines, repeaters and comparators look at their surroundings again. */
    public static void touched(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return;
        }
        State state = state(level);
        state.touched.add(pos.immutable());
        if (state.running) {
            return;
        }
        state.running = true;
        try {
            while (!state.touched.isEmpty()) {
                BlockPos next = state.touched.iterator().next();
                state.touched.remove(next);
                settle(level, next);
            }
        } finally {
            state.running = false;
        }
    }

    /** Pieces were added to or taken from a space, or a lever in it was switched. */
    static void spaceChanged(ServerLevel level, BlockPos pos) {
        touched(level, pos);
        // A line may climb to this space from one beside it that lies a block lower, or drop to it from one higher.
        for (Direction side : Direction.Plane.HORIZONTAL) {
            for (BlockPos diagonal : List.of(pos.relative(side).above(), pos.relative(side).below())) {
                if (level.isLoaded(diagonal) && Mini.isPort(level.getBlockState(diagonal))) {
                    touched(level, diagonal);
                }
            }
        }
        // What the space gives its surroundings may be different now, also through a block it powered.
        level.updateNeighborsAt(pos, Mini.port());
        for (Direction side : Direction.values()) {
            BlockPos beside = pos.relative(side);
            if (level.getBlockState(beside).isRedstoneConductor(level, beside)) {
                level.updateNeighborsAtExceptFromFacing(beside, Mini.port(), side.getOpposite(), null);
            }
        }
    }

    /** A chest or the like changed what a comparator reads from it. */
    public static void containerChanged(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = pos.relative(side);
            if (!level.hasChunkAt(beside)) {
                continue;
            }
            BlockState state = level.getBlockState(beside);
            if (state.isRedstoneConductor(level, beside)) {
                beside = beside.relative(side);
                state = level.getBlockState(beside);
            }
            if (Mini.isPort(state)) {
                touched(level, beside);
            }
        }
    }

    private static void settle(ServerLevel level, BlockPos pos) {
        if (Mini.isPort(level.getBlockState(pos))) {
            CellChanges.dropUnsupported(level, pos);
        }
        Cell cell = CellLevel.of(level).get(pos);
        if (cell == null || !Mini.hasAny(cell.pieces(level.getBlockState(pos)))) {
            if (Mini.isPort(level.getBlockState(pos))) {
                // A port without anything to answer for.
                level.removeBlock(pos, false);
            }
            return;
        }
        List<Spot> lines = new ArrayList<>();
        for (Piece piece : cell.parts()) {
            if (Mini.isWire(piece)) {
                lines.add(Spot.of(pos, piece));
            }
        }
        if (!lines.isEmpty()) {
            settleLines(level, lines);
        }
        Cell settled = CellLevel.of(level).get(pos);
        if (settled != null) {
            for (Piece piece : settled.parts()) {
                if (Mini.isDiode(piece)) {
                    check(level, Spot.of(pos, piece));
                }
            }
        }
    }

    private static void settleLines(ServerLevel level, List<Spot> starts) {
        MiniLinks.View view = MiniLinks.View.of(level);
        Lines lines = new Lines(level, view, false);
        Map<Spot, Integer> changes = WirePass.settle(lines, starts, Mini.MOST);
        if (changes.isEmpty()) {
            return;
        }
        boolean falls = changes.entrySet().stream().anyMatch(change -> change.getValue() < lines.strength(change.getKey()));
        if (falls && lines.drawsFromDust) {
            // A network that loses strength may only be held up by full-size dust that it lights itself. It is let
            // down to what it has without such dust, and looked at once more when the dust has had its turn.
            changes = WirePass.settle(new Lines(level, view, true), starts, Mini.MOST);
            starts.forEach(start -> state(level).lowered.add(start.pos()));
        }

        // Each space is written once, whatever number of its lines changed.
        Map<BlockPos, Map<Piece, Piece>> bySpace = new LinkedHashMap<>();
        Set<BlockPos> givesAnotherPower = new LinkedHashSet<>();
        changes.forEach((line, strength) -> {
            Piece before = MiniLinks.at(view, line);
            Piece after = Mini.wire(before, strength);
            bySpace.computeIfAbsent(line.pos(), key -> new LinkedHashMap<>()).put(before, after);
            if (Mini.power(before) != Mini.power(after)) {
                givesAnotherPower.add(line.pos());
            }
        });
        bySpace.forEach((pos, swaps) -> CellChanges.swapParts(level, pos, swaps));

        // Each block around the network is told once. The network's own spaces need no telling.
        Set<BlockPos> toTell = new LinkedHashSet<>();
        for (BlockPos pos : givesAnotherPower) {
            for (Direction side : Direction.values()) {
                BlockPos beside = pos.relative(side);
                toTell.add(beside);
                if (side != Direction.UP && level.getBlockState(beside).isRedstoneConductor(level, beside)) {
                    for (Direction onward : Direction.values()) {
                        toTell.add(beside.relative(onward));
                    }
                }
            }
        }
        toTell.removeAll(bySpace.keySet());
        toTell.removeIf(pos -> !level.isLoaded(pos));
        toTell.forEach(pos -> level.neighborChanged(pos, Mini.port(), null));

        for (Spot line : changes.keySet()) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (Spot next : MiniLinks.beside(view, line, side)) {
                    if (Mini.isDiode(MiniLinks.at(view, next))) {
                        check(level, next);
                    }
                }
            }
        }
    }

    /** The small lines of a level as a network, with the power each gets from outside it. */
    private static final class Lines implements WirePass.Net<Spot> {
        private final ServerLevel level;
        private final MiniLinks.View view;
        private final boolean dustStandingAlone;
        private final Map<BlockPos, Integer> dustAlone = new HashMap<>();
        boolean drawsFromDust;

        Lines(ServerLevel level, MiniLinks.View view, boolean dustStandingAlone) {
            this.level = level;
            this.view = view;
            this.dustStandingAlone = dustStandingAlone;
        }

        @Override
        public List<Spot> neighbours(Spot line) {
            List<Spot> joined = new ArrayList<>(4);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (Spot next : MiniLinks.beside(view, line, side)) {
                    if (Mini.isWire(MiniLinks.at(view, next))) {
                        joined.add(next);
                    }
                }
            }
            return joined;
        }

        @Override
        public int strength(Spot line) {
            return MiniLinks.at(view, line).data();
        }

        @Override
        public int outside(Spot line) {
            int dust = MiniPower.fromDust(level, line, dustStandingAlone, dustAlone);
            drawsFromDust |= dust > 0;
            return 2 * Math.max(dust, MiniPower.intoLine(level, line));
        }
    }

    /** Looks at what a repeater or comparator is given and starts its wait when that asks for a change. */
    private static void check(ServerLevel level, Spot spot) {
        Piece piece = MiniLinks.at(MiniLinks.View.of(level), spot);
        if (piece == null || !Mini.isDiode(piece)) {
            return;
        }
        MiniTicks<Spot> ticks = state(level).ticks;
        BlockState state = piece.state();
        if (Mini.isRepeater(piece)) {
            boolean locked = MiniPower.intoSide(level, spot, piece, true) > 0;
            if (locked != state.getValue(RepeaterBlock.LOCKED)) {
                swap(level, spot, piece, piece.withState(state.setValue(RepeaterBlock.LOCKED, locked)));
            }
            boolean input = MiniPower.intoRear(level, spot, piece) > 0;
            if (MiniDiodes.repeaterShouldWait(state.getValue(RepeaterBlock.POWERED), locked, input)) {
                ticks.schedule(spot, level.getGameTime() + MiniDiodes.repeaterDelay(state.getValue(RepeaterBlock.DELAY)));
            }
        } else if (!ticks.isWaiting(spot)) {
            boolean subtract = state.getValue(ComparatorBlock.MODE) == ComparatorMode.SUBTRACT;
            int rear = MiniPower.intoRear(level, spot, piece);
            int side = MiniPower.intoSide(level, spot, piece, false);
            if (MiniDiodes.comparatorOutput(subtract, rear, side) != piece.data()
                    || MiniDiodes.comparatorLit(subtract, rear, side) != state.getValue(ComparatorBlock.POWERED)) {
                ticks.schedule(spot, level.getGameTime() + MiniDiodes.COMPARATOR_DELAY);
            }
        }
    }

    private static void finishWait(ServerLevel level, Spot spot) {
        Piece piece = MiniLinks.at(MiniLinks.View.of(level), spot);
        if (piece == null) {
            return;
        }
        if (Mini.isComparator(piece)) {
            refreshComparator(level, spot, piece);
        } else if (Mini.isRepeater(piece)) {
            BlockState state = piece.state();
            boolean input = MiniPower.intoRear(level, spot, piece) > 0;
            RepeaterStep step = MiniDiodes.repeaterStep(state.getValue(RepeaterBlock.POWERED), state.getValue(RepeaterBlock.LOCKED), input);
            if (step == RepeaterStep.STAY) {
                return;
            }
            Piece changed = piece.withState(state.setValue(RepeaterBlock.POWERED, step != RepeaterStep.TURN_OFF));
            swap(level, spot, piece, changed);
            if (step == RepeaterStep.PULSE) {
                state(level).ticks.schedule(spot, level.getGameTime() + MiniDiodes.repeaterDelay(state.getValue(RepeaterBlock.DELAY)));
            }
            outputChanged(level, spot, changed);
        }
    }

    private static void refreshComparator(ServerLevel level, Spot spot, Piece piece) {
        BlockState state = piece.state();
        boolean subtract = state.getValue(ComparatorBlock.MODE) == ComparatorMode.SUBTRACT;
        int rear = MiniPower.intoRear(level, spot, piece);
        int side = MiniPower.intoSide(level, spot, piece, false);
        int output = MiniDiodes.comparatorOutput(subtract, rear, side);
        Piece changed = piece.withData(output)
                .withState(state.setValue(ComparatorBlock.POWERED, MiniDiodes.comparatorLit(subtract, rear, side)));
        if (!changed.equals(piece)) {
            swap(level, spot, piece, changed);
        }
        if (output != piece.data() || !subtract) {
            outputChanged(level, spot, changed);
        }
    }

    private static void swap(ServerLevel level, Spot spot, Piece before, Piece after) {
        CellChanges.swapParts(level, spot.pos(), Map.of(before, after));
    }

    /** A repeater or comparator gives another signal: its own space hears of it, and what lies in front of it. */
    private static void outputChanged(ServerLevel level, Spot spot, Piece diode) {
        touched(level, spot.pos());
        Direction front = Mini.output(diode);
        // What it faces may stand a little higher or lower, in the space above or below the next one.
        MiniLinks.beside(MiniLinks.View.of(level), spot, front).forEach(faced -> touched(level, faced.pos()));
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (!Mini.onFace(diode, side)) {
                continue;
            }
            BlockPos beside = spot.pos().relative(side);
            if (!level.isLoaded(beside)) {
                continue;
            }
            if (Mini.isPort(level.getBlockState(beside))) {
                touched(level, beside);
            } else if (side == front) {
                level.neighborChanged(beside, Mini.port(), null);
                level.updateNeighborsAtExceptFromFacing(beside, Mini.port(), side.getOpposite(), null);
            }
        }
    }

    /** A click on a small repeater sets its delay, one on a small comparator its mode, as on the full-size ones. */
    public static InteractionResult use(ServerLevel level, BlockPos pos, Piece piece, Player player) {
        if (!Mini.isDiode(piece) || !player.getAbilities().mayBuild) {
            return InteractionResult.PASS;
        }
        Spot spot = Spot.of(pos, piece);
        if (Mini.isRepeater(piece)) {
            swap(level, spot, piece, piece.withState(piece.state().cycle(RepeaterBlock.DELAY)));
            return InteractionResult.SUCCESS;
        }
        Piece changed = piece.withState(piece.state().cycle(ComparatorBlock.MODE));
        float pitch = changed.state().getValue(ComparatorBlock.MODE) == ComparatorMode.SUBTRACT ? 0.55f : 0.5f;
        level.playSound(null, pos, SoundEvents.COMPARATOR_CLICK, SoundSource.BLOCKS, 0.3f, pitch);
        swap(level, spot, piece, changed);
        refreshComparator(level, spot, changed);
        return InteractionResult.SUCCESS;
    }
}

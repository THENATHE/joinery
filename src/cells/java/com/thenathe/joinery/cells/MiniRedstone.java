package com.thenathe.joinery.cells;

import com.thenathe.joinery.cells.MiniDiodes.RepeaterStep;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * What quarter-size redstone does. The game's wiring never sees these pieces; this works out their power itself and
 * meets the rest of the world at the edges of each space, through the {@link PortBlock} that stands there.
 *
 * <p>Lines are settled a whole network at a time by {@link WirePass}, along the connections that {@link MiniNet}
 * remembers. Around that, the saving ideas of Alternate Current by Space Walker (MIT) are followed as well: a space
 * is written once for all its lines, the lines of a network are never told about each other, and every block around a
 * changed network is told once, however many changed lines it touches. Changes that arrive while a pass is running
 * wait for it to finish, so nothing recurses.
 */
public final class MiniRedstone {
    private static final Map<ServerLevel, State> STATES = new WeakHashMap<>();
    /** How often a wait that is over looks whether redstone runs again where it is. */
    private static final int PAUSE = 10;

    private MiniRedstone() {}

    private static final class State {
        final Set<BlockPos> touched = new LinkedHashSet<>();
        /** Spaces that look at their surroundings as soon as everything around them is loaded. */
        final Set<BlockPos> loaded = new LinkedHashSet<>();
        /**
         * Spaces of networks that were let down since the last tick. The dust around them is still fading, and would light
         * them again at every step it takes, so until the tick ends they only count dust that has power of its own.
         */
        final Set<BlockPos> lowered = new LinkedHashSet<>();
        /**
         * The strengths of the full-size dust around spaces whose lines were found in order with it. Emptied whenever any
         * line changes, so what is in here still holds.
         */
        final Map<BlockPos, Long> inOrder = new HashMap<>();
        final MiniTicks<Spot> ticks = new MiniTicks<>();
        /** Chunks whose waits have changed since they were last written into the chunk. */
        final Set<ChunkPos> unsavedWaits = new HashSet<>();
        boolean running;
    }

    private static State state(ServerLevel level) {
        return STATES.computeIfAbsent(level, key -> new State());
    }

    static void register() {
        Mini.register();
        ServerTickEvents.END_LEVEL_TICK.register(MiniRedstone::tick);
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
            State state = state(level);
            // The waits that were going on when the chunk was put away go on. One that is overdue ends on the next tick.
            for (CellStorage.Wait wait : CellStorage.waits(chunk)) {
                state.ticks.schedule(wait.spot(), Math.max(wait.until(), level.getGameTime() + 1));
            }
            // Its small pieces also look around once, because what is beside the chunk may have changed meanwhile.
            CellLevel.of(level).forEachIn(chunk.getPos(), (pos, cell) -> {
                if (Mini.hasAny(cell.parts())) {
                    state.loaded.add(pos);
                }
            });
        });
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            State state = state(level);
            saveWaits(level, state, chunk);
            state.unsavedWaits.remove(chunk.getPos());
            state.inOrder.clear();
            state.ticks.waiting().keySet().stream().filter(spot -> chunk.getPos().contains(spot.pos())).toList().forEach(state.ticks::cancel);
        });
        ServerLifecycleEvents.BEFORE_SAVE.register((server, flush, force) -> server.getAllLevels().forEach(MiniRedstone::saveWaits));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> STATES.clear());
    }

    /** Writes the waits of every chunk where they changed into that chunk, which saves them with the world. */
    private static void saveWaits(ServerLevel level) {
        State state = state(level);
        if (state.unsavedWaits.isEmpty()) {
            return;
        }
        Map<ChunkPos, List<CellStorage.Wait>> byChunk = new HashMap<>();
        state.unsavedWaits.forEach(chunk -> byChunk.put(chunk, new ArrayList<>()));
        state.ticks.waiting().forEach((spot, until) -> {
            List<CellStorage.Wait> waits = byChunk.get(ChunkPos.containing(spot.pos()));
            if (waits != null) {
                waits.add(new CellStorage.Wait(spot, until));
            }
        });
        byChunk.forEach((pos, waits) -> {
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
            if (chunk != null) {
                CellStorage.saveWaits(chunk, waits);
            }
        });
        state.unsavedWaits.clear();
    }

    private static void saveWaits(ServerLevel level, State state, LevelChunk chunk) {
        List<CellStorage.Wait> waits = new ArrayList<>();
        state.ticks.waiting().forEach((spot, until) -> {
            if (chunk.getPos().contains(spot.pos())) {
                waits.add(new CellStorage.Wait(spot, until));
            }
        });
        CellStorage.saveWaits(chunk, waits);
    }

    static void startWait(ServerLevel level, Spot spot, int ticks) {
        State state = state(level);
        if (state.ticks.schedule(spot, level.getGameTime() + ticks)) {
            state.unsavedWaits.add(ChunkPos.containing(spot.pos()));
        }
    }

    private static void tick(ServerLevel level) {
        State state = state(level);
        if (!state.loaded.isEmpty()) {
            state.loaded.removeIf(pos -> !level.isLoaded(pos));
            List<BlockPos> loaded = state.loaded.stream().filter(level::shouldTickBlocksAt).toList();
            loaded.forEach(state.loaded::remove);
            loaded.forEach(pos -> {
                CellChanges.lightPort(level, pos);
                Cells.disturb(level, pos);
                touched(level, pos);
                SharedTorches.look(level, pos);
            });
        }
        if (!state.lowered.isEmpty()) {
            // By now the full-size dust around a network that was let down has settled too.
            List<BlockPos> lowered = List.copyOf(state.lowered);
            state.lowered.clear();
            lowered.forEach(pos -> touched(level, pos));
        }
        // While redstone rests its waits stand still, and end once it runs again.
        List<Spot> due = RedstoneRule.rests(level) ? List.of() : state.ticks.takeDue(level.getGameTime());
        for (Spot spot : due) {
            if (level.isLoaded(spot.pos()) && !level.shouldTickBlocksAt(spot.pos())) {
                // The game's own repeaters stand still out there as well.
                state.ticks.schedule(spot, level.getGameTime() + PAUSE);
                continue;
            }
            state.unsavedWaits.add(ChunkPos.containing(spot.pos()));
            if (level.isLoaded(spot.pos())) {
                finishWait(level, spot);
            }
        }
        saveWaits(level);
    }

    /** Something in or beside a space changed: its lines, repeaters and comparators look at their surroundings again. */
    public static void touched(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return;
        }
        State state = state(level);
        if (!level.shouldTickBlocksAt(pos)) {
            // What lies around it may not be loaded. It looks once redstone runs there again.
            state.loaded.add(pos.immutable());
            return;
        }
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

    /**
     * Full-size dust near a space changed. The game tells everything within two blocks of each step in the strength of
     * dust, so a space hears of it dozens of times for one switch; mostly the dust its lines are joined to is as it was.
     */
    static void dustChanged(ServerLevel level, BlockPos pos) {
        State state = state(level);
        if (state.lowered.contains(pos)) {
            return;
        }
        Long known = state.inOrder.get(pos);
        if (known == null || known != dustAround(level, pos)) {
            touched(level, pos);
        }
    }

    /** The strengths of all full-size dust that lines in a space can be joined to: beside it and a block higher and lower. */
    private static long dustAround(ServerLevel level, BlockPos pos) {
        long strengths = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = pos.relative(side);
            for (int up = -1; up <= 1; up++) {
                BlockPos at = beside.above(up);
                BlockState state = CellLevel.loadedBlock(level, at);
                boolean dust = state != null && state.getBlock() instanceof RedstoneWireBlock;
                strengths = strengths << 4 | (dust ? state.getValue(RedstoneWireBlock.POWER) : 0);
            }
        }
        return strengths;
    }

    /**
     * A lever in a space was switched, or, with {@code piecesChanged}, pieces were added to it or taken from it.
     */
    static void spaceChanged(ServerLevel level, BlockPos pos, boolean piecesChanged) {
        touched(level, pos);
        // A line may climb to this space from one beside it that lies a block lower, or come around the edge of a block.
        List<BlockPos> overTheEdges = overTheEdges(pos);
        for (BlockPos diagonal : overTheEdges) {
            if (level.isLoaded(diagonal) && Mini.isPort(level.getBlockState(diagonal))) {
                touched(level, diagonal);
            }
        }
        tellAround(level, pos);
        if (!piecesChanged) {
            return;
        }
        // A line in the next space points another way once what it joined has come or gone. Its strength is the
        // same, but it may power something else now, so what lies around that space is told as well.
        List<BlockPos> joined = new ArrayList<>(overTheEdges);
        for (Direction side : Direction.values()) {
            joined.add(pos.relative(side));
        }
        for (BlockPos beside : joined) {
            if (level.isLoaded(beside) && Mini.isPort(level.getBlockState(beside))) {
                tellAround(level, beside);
            }
        }
        turnDust(level, pos);
    }

    /** The twelve spaces that only share an edge with this one. */
    private static List<BlockPos> overTheEdges(BlockPos pos) {
        List<BlockPos> spaces = new ArrayList<>(12);
        for (Direction one : Direction.values()) {
            for (Direction other : Direction.values()) {
                if (one.getAxis().ordinal() < other.getAxis().ordinal()) {
                    spaces.add(pos.relative(one).relative(other));
                }
            }
        }
        return spaces;
    }

    /** Lets the game's own dust over the edges of a space turn towards the lines in it, or away from those that went. */
    private static void turnDust(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            for (BlockPos dust : List.of(pos.relative(side).above(), pos.relative(side).below())) {
                if (level.isLoaded(dust) && Sharing.mustBeHost(level.getBlockState(dust))) {
                    BlockPos over = dust.relative(side.getOpposite());
                    level.neighborShapeChanged(side.getOpposite(), dust, over, level.getBlockState(over), Block.UPDATE_ALL, 512);
                    level.neighborChanged(dust, Mini.port(), null);
                }
            }
        }
    }

    /** Lets all full-size dust and repeaters beside a space look again whether they are joined to it or locked from it. */
    static void turnRedstoneBeside(ServerLevel level, BlockPos pos) {
        if (!Mini.isPort(level.getBlockState(pos))) {
            return;
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = pos.relative(side);
            if (level.isLoaded(beside) && (level.getBlockState(beside).getBlock() instanceof DiodeBlock
                    || Sharing.mustBeHost(level.getBlockState(beside)))) {
                level.neighborShapeChanged(side.getOpposite(), beside, pos, level.getBlockState(pos), Block.UPDATE_ALL, 512);
            }
        }
        turnDust(level, pos);
    }

    /** What a space gives its surroundings may be different now, also through a block it powered. */
    private static void tellAround(ServerLevel level, BlockPos pos) {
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
        for (Direction side : Direction.values()) {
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
        Cell cell = CellLevel.of(level).get(pos);
        if (cell == null || !Mini.hasAny(cell.pieces(level.getBlockState(pos)))) {
            if (Mini.isPort(level.getBlockState(pos))) {
                // A port without anything to answer for.
                level.removeBlock(pos, false);
            }
            return;
        }
        if (RedstoneRule.rests(level)) {
            return;
        }
        List<MiniNet.Node> lines = CellLevel.of(level).net().linesIn(MiniLinks.View.of(level), pos);
        if (!lines.isEmpty()) {
            long dust = dustAround(level, pos);
            boolean onlyLines = cell.parts().stream().noneMatch(Mini::isDiode);
            if (settleLines(level, lines) && onlyLines) {
                state(level).inOrder.put(pos, dust);
            }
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

    /** Returns true when the lines were in order already. */
    private static boolean settleLines(ServerLevel level, List<MiniNet.Node> starts) {
        MiniLinks.View view = MiniLinks.View.of(level);
        Lines lines = new Lines(level, view);
        Map<MiniNet.Node, Integer> changes = WirePass.settle(lines, starts, Mini.MOST);
        if (changes.isEmpty()) {
            return true;
        }
        state(level).inOrder.clear();
        boolean falls = changes.entrySet().stream().anyMatch(change -> change.getValue() < lines.strength(change.getKey()));
        if (falls && lines.drawsFromDust) {
            // A network that loses strength may only be held up by full-size dust that it lights itself. It is let
            // down to what it has without such dust, and looked at once more when the dust has had its turn.
            lines.dustStandingAlone = true;
            changes = WirePass.settle(lines, starts, Mini.MOST);
            starts.forEach(start -> state(level).lowered.add(start.pos()));
            changes.keySet().forEach(line -> state(level).lowered.add(line.pos()));
        }

        // Each space is written once, whatever number of its lines changed.
        Map<BlockPos, List<Piece>> bySpace = new LinkedHashMap<>();
        Set<BlockPos> givesAnotherPower = new LinkedHashSet<>();
        changes.forEach((line, strength) -> {
            Piece before = line.piece(view);
            Piece after = Mini.wire(before, strength);
            List<Piece> parts = bySpace.computeIfAbsent(line.pos(), pos -> new ArrayList<>(CellLevel.of(level).get(pos).parts()));
            if (line.index() >= 0) {
                parts.set(line.index(), after);
            }
            if (Mini.power(before) != Mini.power(after)) {
                givesAnotherPower.add(line.pos());
            }
        });
        List<Spot> changed = changes.keySet().stream().map(line -> line.spot).toList();
        bySpace.forEach((pos, parts) -> CellChanges.switchParts(level, pos, parts));

        // Each block around the network is told once. The network's own spaces need no telling, and air doesn't listen.
        LongLinkedOpenHashSet toTell = new LongLinkedOpenHashSet();
        for (BlockPos pos : givesAnotherPower) {
            for (Direction side : Direction.values()) {
                BlockPos beside = pos.relative(side);
                toTell.add(beside.asLong());
                boolean powersUpwards = side != Direction.UP || hasLinesOffTheFloor(level, pos);
                if (powersUpwards && level.getBlockState(beside).isRedstoneConductor(level, beside)) {
                    for (Direction onward : Direction.values()) {
                        toTell.add(BlockPos.offset(beside.asLong(), onward));
                    }
                }
            }
        }
        for (Spot line : changed) {
            for (Direction side : line.sides()) {
                MiniLinks.dustOverTheEdge(view, line, side).forEach(dust -> toTell.add(dust.pos().asLong()));
            }
        }
        bySpace.keySet().forEach(pos -> toTell.remove(pos.asLong()));
        toTell.forEach(packed -> {
            BlockPos pos = BlockPos.of(packed);
            if (hears(level, pos)) {
                level.neighborChanged(pos, Mini.port(), null);
            }
        });

        // A torch in one of them may be attached to a block that another line of the network powers.
        bySpace.keySet().forEach(pos -> SharedTorches.look(level, pos));

        for (Spot line : changed) {
            for (Direction side : line.sides()) {
                for (Joint next : MiniLinks.joints(view, line, side)) {
                    if (Mini.isDiode(MiniLinks.at(view, next.spot()))) {
                        check(level, next.spot());
                    }
                }
            }
        }
        return false;
    }

    private static boolean hears(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && (!level.getBlockState(pos).isAir() || CellLevel.of(level).get(pos) != null);
    }

    private static boolean hasLinesOffTheFloor(ServerLevel level, BlockPos pos) {
        Cell cell = CellLevel.of(level).get(pos);
        return cell != null && cell.parts().stream().anyMatch(piece -> Mini.isWire(piece) && piece.heldFrom() != Direction.DOWN);
    }

    /** The small lines of a level as a network, with the power each gets from outside it. For one look at a world that stands still. */
    private static final class Lines implements WirePass.Net<MiniNet.Node> {
        private final ServerLevel level;
        private final MiniLinks.View view;
        private final MiniNet net;
        private final Set<BlockPos> lowered;
        private final MiniPower.ThroughBlocks throughBlocks;
        private final Map<BlockPos, Integer> dustAlone = new HashMap<>();
        boolean dustStandingAlone;
        boolean drawsFromDust;

        Lines(ServerLevel level, MiniLinks.View view) {
            this.level = level;
            this.view = view;
            this.net = CellLevel.of(level).net();
            this.lowered = state(level).lowered;
            this.throughBlocks = new MiniPower.ThroughBlocks(level);
        }

        @Override
        public List<MiniNet.Node> neighbours(MiniNet.Node line) {
            return net.linesBeside(view, line);
        }

        @Override
        public int strength(MiniNet.Node line) {
            return line.piece(view).data();
        }

        /** Two half steps for each block: one into a quarter, both into a line as long as a block. */
        @Override
        public int cost(MiniNet.Node line) {
            return line.spot.isWhole() ? 2 : 1;
        }

        @Override
        public int outside(MiniNet.Node line) {
            int dust = MiniPower.fromDust(level, line.spot, dustStandingAlone || lowered.contains(line.pos()), dustAlone);
            drawsFromDust |= dust > 0;
            return 2 * Math.max(dust, MiniPower.intoLine(level, line, throughBlocks));
        }
    }

    /** Looks at what a repeater or comparator is given and starts its wait when that asks for a change. */
    private static void check(ServerLevel level, Spot spot) {
        Piece piece = MiniLinks.at(MiniLinks.View.of(level), spot);
        if (piece == null || !Mini.isDiode(piece)) {
            return;
        }
        BlockState state = piece.state();
        if (Mini.isRepeater(piece)) {
            boolean locked = MiniPower.intoSide(level, spot, piece, true) > 0;
            if (locked != state.getValue(RepeaterBlock.LOCKED)) {
                swap(level, spot, piece, piece.withState(state.setValue(RepeaterBlock.LOCKED, locked)));
            }
            boolean input = MiniPower.intoRear(level, spot, piece) > 0;
            if (MiniDiodes.repeaterShouldWait(state.getValue(RepeaterBlock.POWERED), locked, input)) {
                startWait(level, spot, MiniDiodes.repeaterDelay(state.getValue(RepeaterBlock.DELAY)));
            }
        } else if (!state(level).ticks.isWaiting(spot)) {
            boolean subtract = state.getValue(ComparatorBlock.MODE) == ComparatorMode.SUBTRACT;
            int rear = MiniPower.intoRear(level, spot, piece);
            int side = MiniPower.intoSide(level, spot, piece, false);
            if (MiniDiodes.comparatorOutput(subtract, rear, side) != piece.data()
                    || MiniDiodes.comparatorLit(subtract, rear, side) != state.getValue(ComparatorBlock.POWERED)) {
                startWait(level, spot, MiniDiodes.COMPARATOR_DELAY);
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
        } else if (Mini.isObserver(piece)) {
            boolean pulse = !piece.state().getValue(ObserverBlock.POWERED);
            swap(level, spot, piece, piece.withState(piece.state().setValue(ObserverBlock.POWERED, pulse)));
            if (pulse) {
                startWait(level, spot, MiniObservers.DELAY);
            }
            tellBehind(level, spot, piece);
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
                startWait(level, spot, MiniDiodes.repeaterDelay(state.getValue(RepeaterBlock.DELAY)));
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
        List<Piece> parts = new ArrayList<>(CellLevel.of(level).get(spot.pos()).parts());
        parts.replaceAll(part -> part.equals(before) ? after : part);
        CellChanges.switchParts(level, spot.pos(), parts);
    }

    /** A repeater or comparator gives another signal: its own space hears of it, and what lies in front of it. */
    private static void outputChanged(ServerLevel level, Spot spot, Piece diode) {
        touched(level, spot.pos());
        Direction front = Mini.output(diode);
        // What it faces may stand a little higher or lower, in the space above or below the next one.
        MiniLinks.beside(MiniLinks.View.of(level), spot, front).forEach(faced -> touched(level, faced.pos()));
        for (Direction side : spot.sides()) {
            if (!spot.isAtBorder(side)) {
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
                // A full-size repeater notes that it is locked when the shape of what is beside it changes.
                level.neighborShapeChanged(side.getOpposite(), beside, spot.pos(), level.getBlockState(spot.pos()), Block.UPDATE_ALL, 512);
            }
        }
    }

    /** The pulse of an observer starts or ends: what lies behind it hears of it. */
    private static void tellBehind(ServerLevel level, Spot spot, Piece observer) {
        Direction back = Mini.output(observer);
        BlockPos behind = MiniObservers.givesOutOfSpace(observer) ? spot.pos().relative(back) : spot.pos();
        if (!level.isLoaded(behind)) {
            return;
        }
        if (Mini.isPort(level.getBlockState(behind))) {
            touched(level, behind);
        } else {
            level.neighborChanged(behind, Mini.port(), null);
            level.updateNeighborsAtExceptFromFacing(behind, Mini.port(), back.getOpposite(), null);
        }
    }

    /** A click on a small repeater sets its delay, one on a small comparator its mode, as on the full-size ones. */
    public static InteractionResult use(ServerLevel level, BlockPos pos, Piece piece, Player player) {
        if (!Mini.isDiode(piece) || !player.getAbilities().mayBuild || RedstoneRule.rests(level)) {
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

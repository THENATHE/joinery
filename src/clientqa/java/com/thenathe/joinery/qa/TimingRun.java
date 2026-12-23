package com.thenathe.joinery.qa;

import com.google.gson.GsonBuilder;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.Pulses;
import com.thenathe.joinery.cells.QaSpaces;
import com.thenathe.joinery.config.ServerSettings;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Rough server time for redstone circuits, each beside the nearest one without Joinery. This is to find what is far too slow and
 * says nothing finer than that: the machine is shared, and a tick holds everything else the server does. The scenario
 * "timing" runs it; {@code --prop cases=a,b} picks circuits by the start of their names. Every circuit is built and
 * run twice, and only the second time counts.
 */
final class TimingRun {
    private static final int WARM_UP_TICKS = 80;
    private static final int TICKS = Integer.getInteger("joinery.qa.ticks", 240);
    private static final int FLOOR = -61;
    private static final int GROUND = -60;
    private static final int EDGE = 48;
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    /** What a circuit does at each tick, before the server's own work in that tick. */
    private interface Drive {
        void at(ServerLevel level, int tick);
    }

    /** @param witness a place that has to change while the circuit is driven, or null for one that does nothing */
    private record Circuit(Consumer<ServerLevel> build, Drive drive, BlockPos witness) {}

    /**
     * Milliseconds a tick takes. The first three are the processor time of the server's thread, which other work on the
     * machine hardly changes; {@code wall} is the time that went by.
     */
    private record Result(double mean, double p95, double worst, double wall, double wallWorst, int states, double frameMean, double frameWorst) {}

    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();

    private final JoineryQa qa;
    private final Map<String, Circuit> circuits = new LinkedHashMap<>();
    private final Map<String, Result> results = new LinkedHashMap<>();

    private Circuit running;
    private int tick;
    private long started;
    private long startedWall;
    private long[] times = new long[0];
    private long[] wallTimes = new long[0];
    private final Set<String> witnessed = new HashSet<>();

    TimingRun(JoineryQa qa) {
        this.qa = qa;
    }

    void run() {
        ServerTickEvents.START_SERVER_TICK.register(server -> startTick(server.overworld()));
        ServerTickEvents.END_SERVER_TICK.register(server -> endTick(server.overworld()));
        qa.command("gamemode spectator @a");
        qa.command("tp @a 0.5 -32 -30.5 0 50");
        qa.context.waitTicks(40);
        qa.command("fill -48 -61 -48 48 -61 48 stone");
        describe();
        String chosen = System.getProperty("joinery.qa.cases", "");
        for (boolean counts : new boolean[] {false, true}) {
            circuits.forEach((name, circuit) -> {
                if (chosen.isEmpty() || Arrays.stream(chosen.split(",")).anyMatch(name::startsWith)) {
                    measure(name, circuit, counts);
                }
            });
        }
        try {
            Files.writeString(Path.of("timings.json"), new GsonBuilder().setPrettyPrinting().create().toJson(results));
        } catch (IOException problem) {
            throw new UncheckedIOException(problem);
        }
    }

    // ---- measuring ------------------------------------------------------------------------------

    private void startTick(ServerLevel level) {
        if (running != null && running.witness() != null) {
            var cell = CellLevel.of(level).get(running.witness());
            witnessed.add(level.getBlockState(running.witness()) + (cell == null ? "" : cell.parts().toString()));
        }
        startedWall = System.nanoTime();
        started = THREADS.getCurrentThreadCpuTime();
        if (running != null) {
            running.drive().at(level, tick);
        }
    }

    private void endTick(ServerLevel level) {
        if (running != null && tick < times.length) {
            wallTimes[tick] = System.nanoTime() - startedWall;
            times[tick++] = THREADS.getCurrentThreadCpuTime() - started;
        }
    }

    private void start(Circuit circuit, int ticks) {
        qa.game.getServer().runOnServer(server -> {
            times = new long[ticks];
            wallTimes = new long[ticks];
            tick = 0;
            witnessed.clear();
            running = circuit;
        });
    }

    private void measure(String name, Circuit circuit, boolean counts) {
        qa.game.getServer().runOnServer(server -> {
            ServerSettings.get().flowingRedstone = name.startsWith("edges");
            clear(server.overworld());
            circuit.build().accept(server.overworld());
        });
        qa.context.waitTicks(40);
        start(circuit, WARM_UP_TICKS);
        qa.context.waitTicks(WARM_UP_TICKS);
        long[] frames = new long[TICKS];
        if (counts) {
            start(circuit, TICKS);
            for (int frame = 0; frame < TICKS; frame++) {
                qa.context.waitTick();
                frames[frame] = qa.context.computeOnClient(client -> client.getFrameTimeNs());
            }
            if (name.startsWith("line small")) {
                qa.picture("timing-line-small");
            }
        }
        qa.game.getServer().runOnServer(server -> running = null);
        if (counts) {
            record(name, circuit, frames);
        }
    }

    private void record(String name, Circuit circuit, long[] frames) {
        double[] sorted = Arrays.stream(times).mapToDouble(time -> time / 1e6).sorted().toArray();
        double mean = Arrays.stream(sorted).average().orElse(0);
        Result result = new Result(mean, sorted[(int) (sorted.length * 0.95)], sorted[sorted.length - 1],
                Arrays.stream(wallTimes).average().orElse(0) / 1e6, Arrays.stream(wallTimes).max().orElse(0) / 1e6, witnessed.size(),
                Arrays.stream(frames).average().orElse(0) / 1e6, Arrays.stream(frames).max().orElse(0) / 1e6);
        results.put(name, result);
        qa.check("timing: " + name, circuit.witness() == null || witnessed.size() > 1, "never changed: " + witnessed);
        System.out.printf("[timing] %-46s mean %.3f ms, p95 %.3f ms, worst %.3f ms, wall %.3f ms, frame %.2f ms%n", name, result.mean,
                result.p95, result.worst, result.wall, result.frameMean);
    }

    private static void clear(ServerLevel level) {
        for (BlockPos pos : BlockPos.betweenClosed(-EDGE, GROUND, -EDGE, EDGE, GROUND + 4, EDGE)) {
            if (!level.getBlockState(pos).isAir()) {
                QaSpaces.clear(level, pos.immutable());
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(-EDGE, FLOOR, -EDGE, EDGE, FLOOR, EDGE)) {
            if (!level.getBlockState(pos).is(Blocks.STONE)) {
                level.setBlock(pos, Blocks.STONE.defaultBlockState(), QUIET);
            }
        }
    }

    // ---- the circuits ---------------------------------------------------------------------------

    private static final BlockState DUST = Blocks.REDSTONE_WIRE.defaultBlockState();
    private static final BlockState LEVER = Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR);
    private static final BlockState BUTTON = Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.FLOOR);
    private static final BlockState LAMP = Blocks.REDSTONE_LAMP.defaultBlockState();

    /** A repeater, comparator or observer that gives its signal towards a side. */
    private static BlockState facing(Block block, Direction towards) {
        return block == Blocks.OBSERVER ? block.defaultBlockState().setValue(BlockStateProperties.FACING, towards.getOpposite())
                : block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, towards.getOpposite());
    }

    private static BlockPos at(int x, int z) {
        return new BlockPos(x, GROUND, z);
    }

    private static void set(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlockAndUpdate(pos, state);
    }

    private static QaSpaces.Quarter quarter(int x, int z) {
        return new QaSpaces.Quarter(x, z);
    }

    /** Switches levers together, every so many ticks. */
    private static Drive switching(List<BlockPos> levers, int every) {
        return (level, tick) -> {
            if (tick % every == 0) {
                for (BlockPos pos : levers) {
                    use(level, pos);
                }
            }
        };
    }

    private static void use(ServerLevel level, BlockPos pos) {
        if (CellLevel.of(level).get(pos) == null) {
            QaSpaces.use(level, pos, level.getBlockState(pos));
        } else {
            QaSpaces.use(level, pos);
        }
    }

    private static void nothing(ServerLevel level, int tick) {}

    /** A pair to compare: the first without Joinery. */
    private void pair(String name, Circuit plain, String kind, Circuit joinery) {
        circuits.put(name + " plain", plain);
        circuits.put(name + " " + kind, joinery);
    }

    private static final int[] ROWS = {-30, -10, 10, 30};
    private static final int ROW_LENGTH = 75;

    private void describe() {
        circuits.put("empty world", new Circuit(level -> {}, TimingRun::nothing, null));
        lines();
        fields();
        clocks();
        comparators();
        torches();
        walls();
        edges();
        observers();
        buttons();
        idle();
        probe();
    }

    /** Four lines of 75 blocks with a repeater after every fourteen, so all of each line switches. */
    private void lines() {
        List<BlockPos> beside = Arrays.stream(ROWS).mapToObj(z -> at(-41, z)).toList();
        List<BlockPos> within = Arrays.stream(ROWS).mapToObj(z -> at(-40, z)).toList();
        BlockPos end = at(-40 + ROW_LENGTH - 1, 10);
        pair("line", new Circuit(level -> {
            beside.forEach(pos -> set(level, pos, LEVER));
            fullLines(level, 0);
        }, switching(beside, 8), end), "lever in its space", new Circuit(level -> {
            fullLines(level, 1);
            within.forEach(pos -> QaSpaces.build(level, pos, List.of(new Piece(DUST, 0, 0, 0), QaSpaces.lever(-4, -4))));
        }, switching(within, 8), end));
        circuits.put("line small", new Circuit(level -> {
            beside.forEach(pos -> set(level, pos, LEVER));
            smallLines(level);
        }, switching(beside, 8), end));
        // Joinery's levers near dust they have nothing to do with.
        circuits.put("line plain near idle shared levers", new Circuit(level -> {
            for (int x = -44; x < 44; x += 8) {
                for (int z = -44; z < 44; z += 8) {
                    QaSpaces.build(level, at(x, z), List.of(new Piece(Blocks.LANTERN.defaultBlockState(), 4, 0, 4), QaSpaces.lever(-4, -4)));
                }
            }
            beside.forEach(pos -> set(level, pos, LEVER));
            fullLines(level, 0);
        }, switching(beside, 8), end));
        circuits.put("line plain near small dust", new Circuit(level -> {
            for (int x = -44; x < 44; x += 8) {
                for (int z = -44; z < 44; z += 8) {
                    QaSpaces.build(level, at(x, z), List.of(QaSpaces.dust(quarter(2 * x, 2 * z)), QaSpaces.dust(quarter(2 * x + 1, 2 * z))));
                }
            }
            beside.forEach(pos -> set(level, pos, LEVER));
            fullLines(level, 0);
        }, switching(beside, 8), end));
    }

    private static void fullLines(ServerLevel level, int from) {
        for (int z : ROWS) {
            for (int x = from; x < ROW_LENGTH; x++) {
                set(level, at(-40 + x, z), x % 15 == 14 && x < ROW_LENGTH - 1 ? facing(Blocks.REPEATER, Direction.EAST) : DUST);
            }
        }
    }

    /**
     * The same in small pieces: a line that goes from one side of its spaces to the other every two blocks, and over a slab every
     * ten. A corner takes a piece more, so repeaters come after twelve blocks.
     */
    private static void smallLines(ServerLevel level) {
        for (int z : ROWS) {
            for (int block = 0; block < ROW_LENGTH; block++) {
                int x = -40 + block;
                int side = block / 2 % 2;
                boolean onSlab = block % 10 == 5;
                List<Piece> pieces = new ArrayList<>();
                if (onSlab) {
                    pieces.add(new Piece(Blocks.SMOOTH_STONE_SLAB.defaultBlockState(), 0, 0, 0));
                }
                List<Piece> small = new ArrayList<>();
                if (block % 12 == 11) {
                    small.add(QaSpaces.small(facing(Blocks.REPEATER, Direction.EAST), quarter(2 * x, 2 * z + side)));
                } else {
                    small.add(QaSpaces.dust(quarter(2 * x, 2 * z + side)));
                }
                small.add(QaSpaces.dust(quarter(2 * x + 1, 2 * z + side)));
                if (block % 2 == 1) {
                    small.add(QaSpaces.dust(quarter(2 * x + 1, 2 * z + 1 - side)));
                }
                small.forEach(piece -> pieces.add(onSlab ? new Piece(piece.state(), piece.dx(), 8, piece.dz()) : piece));
                QaSpaces.build(level, at(x, z), pieces);
            }
        }
    }

    /** Dust that covers the ground, all of it joined: the worst there is for the game's own wiring. */
    private void fields() {
        BlockPos lever = at(-1, 0);
        pair("field", new Circuit(level -> {
            set(level, lever, LEVER);
            for (int x = 0; x < 10; x++) {
                for (int z = 0; z < 10; z++) {
                    set(level, at(x, z), DUST);
                }
            }
        }, switching(List.of(lever), 8), at(3, 3)), "small", new Circuit(level -> {
            set(level, lever, LEVER);
            for (int x = 0; x < 10; x++) {
                for (int z = 0; z < 10; z++) {
                    QaSpaces.build(level, at(x, z), List.of(QaSpaces.dust(quarter(2 * x, 2 * z)), QaSpaces.dust(quarter(2 * x + 1, 2 * z)),
                            QaSpaces.dust(quarter(2 * x, 2 * z + 1)), QaSpaces.dust(quarter(2 * x + 1, 2 * z + 1))));
                }
            }
        }, switching(List.of(lever), 8), at(3, 3)));
    }

    /** Fifty rings of two repeaters with a pulse going round in each. */
    private void clocks() {
        pair("clocks", new Circuit(level -> grid(50, 6, 5, (x, z) -> {
            for (BlockPos dust : List.of(at(x, z), at(x + 2, z), at(x, z + 1), at(x + 2, z + 1))) {
                set(level, dust, DUST);
            }
            set(level, at(x + 1, z + 1), facing(Blocks.REPEATER, Direction.WEST));
            BlockPos first = at(x + 1, z);
            level.setBlock(first, facing(Blocks.REPEATER, Direction.EAST).setValue(BlockStateProperties.POWERED, true), Block.UPDATE_ALL);
            level.updateNeighborsAt(first, Blocks.REPEATER);
            level.scheduleTick(first, Blocks.REPEATER, 2);
        }), TimingRun::nothing, at(-40, -40)), "small", new Circuit(level -> grid(50, 6, 5, (x, z) -> QaSpaces.clock(level, at(x, z))),
                TimingRun::nothing, at(-40, -40)));
    }

    private interface Unit {
        void build(int x, int z);
    }

    private static void grid(int count, int apartX, int apartZ, Unit unit) {
        int across = (EDGE - 4 + 40) / apartX;
        for (int index = 0; index < count; index++) {
            unit.build(-40 + index % across * apartX, -40 + index / across * apartZ);
        }
    }

    /** Thirty comparators that read a composter which fills and empties, each with a line of ten and a lamp behind it. */
    private void comparators() {
        Drive filling = (level, tick) -> {
            if (tick % 4 == 0) {
                BlockState composter = Blocks.COMPOSTER.defaultBlockState().setValue(BlockStateProperties.LEVEL_COMPOSTER, tick / 4 % 7);
                grid(30, 14, 5, (x, z) -> set(level, at(x, z), composter));
            }
        };
        pair("comparators", new Circuit(level -> grid(30, 14, 5, (x, z) -> {
            set(level, at(x, z), Blocks.COMPOSTER.defaultBlockState());
            set(level, at(x + 1, z), facing(Blocks.COMPARATOR, Direction.EAST));
            for (int dust = 2; dust < 11; dust++) {
                set(level, at(x + dust, z), DUST);
            }
            set(level, at(x + 11, z), LAMP);
        }), filling, at(-38, -40)), "small, into full-size dust", new Circuit(level -> grid(30, 14, 5, (x, z) -> {
            set(level, at(x, z), Blocks.COMPOSTER.defaultBlockState());
            QaSpaces.build(level, at(x + 1, z), List.of(QaSpaces.small(facing(Blocks.COMPARATOR, Direction.EAST), quarter(2 * x + 2, 2 * z)),
                    QaSpaces.dust(quarter(2 * x + 3, 2 * z))));
            for (int dust = 2; dust < 11; dust++) {
                set(level, at(x + dust, z), DUST);
            }
            set(level, at(x + 11, z), LAMP);
        }), filling, at(-38, -40)));

        // One small line along the ends of forty lines of the game's own dust, and what it is beside in full size.
        List<BlockPos> levers = List.of(at(-5, -20), at(-5, 0), at(-5, 20));
        pair("feeding", new Circuit(level -> feeding(level, levers, false), switching(levers, 8), at(8, 0)),
                "small line into full-size dust", new Circuit(level -> feeding(level, levers, true), switching(levers, 8), at(8, 0)));
    }

    /** Three lines of thirteen with a line of eight and a lamp off every other block, to both sides. */
    private static void feeding(ServerLevel level, List<BlockPos> levers, boolean small) {
        for (BlockPos lever : levers) {
            set(level, lever, LEVER);
            for (int along = 1; along <= 13; along++) {
                BlockPos pos = lever.east(along);
                if (small) {
                    int x = 2 * pos.getX();
                    int z = 2 * pos.getZ();
                    QaSpaces.build(level, pos, along % 2 == 0 ? List.of(QaSpaces.dust(quarter(x, z)), QaSpaces.dust(quarter(x + 1, z)),
                            QaSpaces.dust(quarter(x, z + 1))) : List.of(QaSpaces.dust(quarter(x, z)), QaSpaces.dust(quarter(x + 1, z))));
                } else {
                    set(level, pos, DUST);
                }
                for (int side : along % 2 == 0 ? new int[] {-1, 1} : new int[0]) {
                    for (int away = 1; away <= 8; away++) {
                        set(level, pos.south(side * away), DUST);
                    }
                    set(level, pos.south(side * 9), LAMP);
                }
            }
        }
    }

    /** Two hundred torches that go out and light again as the block under each is powered, with dust to light. */
    private void torches() {
        Drive powering = (level, tick) -> {
            if (tick % 10 == 0) {
                BlockState under = (tick / 10 % 2 == 0 ? Blocks.REDSTONE_BLOCK : Blocks.STONE).defaultBlockState();
                grid(200, 4, 4, (x, z) -> set(level, at(x, z).below(), under));
            }
        };
        pair("torches", new Circuit(level -> grid(200, 4, 4, (x, z) -> {
            set(level, at(x, z), Blocks.REDSTONE_TORCH.defaultBlockState());
            set(level, at(x + 1, z), DUST);
            set(level, at(x + 2, z), DUST);
        }), powering, at(-38, -40)), "in the space of dust", new Circuit(level -> grid(200, 4, 4, (x, z) -> {
            QaSpaces.build(level, at(x, z), List.of(new Piece(DUST, 0, 0, 0), new Piece(Blocks.REDSTONE_TORCH.defaultBlockState(), 4, 0, 4)));
            set(level, at(x + 1, z), DUST);
        }), powering, at(-39, -40)));
    }

    /** Fifteen lines over two obstacles each: steps for the game's dust, walls two high for small dust. */
    private void walls() {
        List<BlockPos> levers = new ArrayList<>();
        for (int x = -28; x <= 28; x += 4) {
            levers.add(at(x, -1));
        }
        pair("walls", new Circuit(level -> levers.forEach(lever -> {
            set(level, lever, LEVER);
            int[] heights = {0, 1, 2, 1, 0, 0, 1, 2, 1, 0};
            for (int along = 0; along < heights.length; along++) {
                BlockPos pos = lever.south(along + 1);
                for (int up = 0; up < heights[along]; up++) {
                    set(level, pos.above(up), Blocks.STONE.defaultBlockState());
                }
                set(level, pos.above(heights[along]), DUST);
            }
        }), switching(levers, 8), at(-28, 7).above(2)), "small, straight up and down", new Circuit(level -> levers.forEach(lever -> {
            set(level, lever, LEVER);
            for (int first : new int[] {1, 5}) {
                BlockPos wall = lever.south(first + 1);
                set(level, wall, Blocks.STONE.defaultBlockState());
                set(level, wall.above(), Blocks.STONE.defaultBlockState());
                int x = 2 * lever.getX();
                BlockPos before = wall.north();
                BlockPos behind = wall.south();
                QaSpaces.build(level, before.above(), List.of(QaSpaces.wallDust(false, false), QaSpaces.wallDust(false, true)));
                QaSpaces.build(level, before, List.of(QaSpaces.dust(quarter(x, 2 * before.getZ())), QaSpaces.dust(quarter(x, 2 * before.getZ() + 1)),
                        QaSpaces.wallDust(false, false), QaSpaces.wallDust(false, true)));
                QaSpaces.build(level, wall.above(2), List.of(QaSpaces.dust(quarter(x, 2 * wall.getZ())), QaSpaces.dust(quarter(x, 2 * wall.getZ() + 1))));
                QaSpaces.build(level, behind.above(), List.of(QaSpaces.on(QaSpaces.wallDust(false, false), Direction.NORTH),
                        QaSpaces.on(QaSpaces.wallDust(false, true), Direction.NORTH)));
                QaSpaces.build(level, behind, List.of(QaSpaces.dust(quarter(x, 2 * behind.getZ())), QaSpaces.dust(quarter(x, 2 * behind.getZ() + 1)),
                        QaSpaces.on(QaSpaces.wallDust(false, false), Direction.NORTH), QaSpaces.on(QaSpaces.wallDust(false, true), Direction.NORTH)));
                if (first == 1) {
                    BlockPos between = behind.south();
                    QaSpaces.build(level, between, List.of(QaSpaces.dust(quarter(x, 2 * between.getZ())),
                            QaSpaces.dust(quarter(x, 2 * between.getZ() + 1))));
                }
            }
        }), switching(levers, 8), at(-28, 6)));
    }

    /** Lines of fourteen blocks that go up and down a whole block every other block, with the rule for that on. */
    private void edges() {
        List<BlockPos> levers = new ArrayList<>();
        for (int x = -40; x <= 40; x += 4) {
            levers.add(at(x, -10));
        }
        pair("edges", new Circuit(level -> levers.forEach(lever -> edges(level, lever, false)), switching(levers, 8), at(-40, 3)),
                "small", new Circuit(level -> levers.forEach(lever -> edges(level, lever, true)), switching(levers, 8), at(-40, 3)));
    }

    private static void edges(ServerLevel level, BlockPos lever, boolean small) {
        set(level, lever, LEVER);
        for (int along = 1; along <= 13; along++) {
            BlockPos ground = lever.south(along);
            boolean raised = along % 4 == 2;
            if (raised) {
                set(level, ground, Blocks.STONE.defaultBlockState());
            }
            BlockPos pos = raised ? ground.above() : ground;
            if (small) {
                QaSpaces.build(level, pos, List.of(QaSpaces.dust(quarter(2 * pos.getX(), 2 * pos.getZ())),
                        QaSpaces.dust(quarter(2 * pos.getX(), 2 * pos.getZ() + 1))));
            } else {
                set(level, pos, DUST);
            }
        }
    }

    /** A hundred and fifty observers that all see their block change, each with dust and a lamp behind it. */
    private void observers() {
        Drive changing = (level, tick) -> {
            if (tick % 6 == 0) {
                BlockState seen = (tick / 6 % 2 == 0 ? Blocks.DIRT : Blocks.STONE).defaultBlockState();
                grid(150, 6, 3, (x, z) -> set(level, at(x, z), seen));
            }
        };
        pair("observers", new Circuit(level -> grid(150, 6, 3, (x, z) -> {
            set(level, at(x + 1, z), facing(Blocks.OBSERVER, Direction.EAST));
            set(level, at(x + 2, z), DUST);
            set(level, at(x + 3, z), LAMP);
        }), changing, at(-38, -40)), "small", new Circuit(level -> grid(150, 6, 3, (x, z) -> {
            QaSpaces.build(level, at(x + 1, z), List.of(QaSpaces.small(facing(Blocks.OBSERVER, Direction.EAST), quarter(2 * x + 2, 2 * z)),
                    QaSpaces.dust(quarter(2 * x + 3, 2 * z))));
            set(level, at(x + 2, z), LAMP);
        }), changing, at(-39, -40)));
    }

    /** Two hundred buttons pressed at once. */
    private void buttons() {
        Drive pressing = (level, tick) -> {
            if (tick % 30 == 0) {
                grid(200, 4, 4, (x, z) -> use(level, at(x, z)));
            }
        };
        pair("buttons", new Circuit(level -> grid(200, 4, 4, (x, z) -> {
            set(level, at(x, z), BUTTON);
            set(level, at(x + 1, z), DUST);
        }), pressing, at(-39, -40)), "beside a lantern", new Circuit(level -> grid(200, 4, 4, (x, z) -> {
            QaSpaces.build(level, at(x, z), List.of(new Piece(Blocks.LANTERN.defaultBlockState(), 4, 0, 4), QaSpaces.button(-4, -4)));
            set(level, at(x + 1, z), DUST);
        }), pressing, at(-39, -40)));
    }

    /** Four thousand spaces in which nothing happens: a lever and dust, small dust and a repeater, a torch and dust, a button and a lantern. */
    private void idle() {
        circuits.put("idle plain", new Circuit(level -> grid(4000, 1, 1, (x, z) -> set(level, at(x, z), switch (Math.floorMod(x + 2 * z, 4)) {
            case 0 -> DUST;
            case 1 -> facing(Blocks.REPEATER, Direction.EAST);
            case 2 -> Blocks.REDSTONE_TORCH.defaultBlockState();
            default -> BUTTON;
        })), TimingRun::nothing, null));
        circuits.put("idle 4000 shared spaces", new Circuit(level -> grid(4000, 1, 1, (x, z) -> QaSpaces.build(level, at(x, z), switch (Math.floorMod(x + 2 * z, 4)) {
            case 0 -> List.of(new Piece(DUST, 0, 0, 0), QaSpaces.lever(-4, -4));
            case 1 -> List.of(QaSpaces.dust(quarter(2 * x, 2 * z)), QaSpaces.small(facing(Blocks.REPEATER, Direction.EAST), quarter(2 * x + 1, 2 * z)));
            case 2 -> List.of(new Piece(DUST, 0, 0, 0), new Piece(Blocks.REDSTONE_TORCH.defaultBlockState(), 4, 0, 4));
            default -> List.of(new Piece(Blocks.LANTERN.defaultBlockState(), 4, 0, 4), QaSpaces.button(-4, -4));
        })), TimingRun::nothing, null));
    }

    /** The probe on the lines above, against a lever that is on for as long. */
    private void probe() {
        List<BlockPos> beside = Arrays.stream(ROWS).mapToObj(z -> at(-41, z)).toList();
        BlockPos end = at(-40 + ROW_LENGTH - 1, 10);
        Drive shortly = (level, tick) -> {
            if (tick % 8 == 0 || tick % 8 == 2) {
                beside.forEach(pos -> use(level, pos));
            }
        };
        Drive probing = (level, tick) -> {
            if (tick % 8 == 0) {
                for (int z : ROWS) {
                    Pulses.start(level, new BlockHitResult(new Vec3(-39.75, GROUND + 0.05, z + 0.25), Direction.UP, at(-40, z), false));
                }
            }
        };
        circuits.put("probe plain, a lever for two ticks", new Circuit(level -> {
            beside.forEach(pos -> set(level, pos, LEVER));
            fullLines(level, 0);
        }, shortly, end));
        circuits.put("probe on full-size lines", new Circuit(level -> fullLines(level, 0), probing, end));
        circuits.put("probe on small lines", new Circuit(TimingRun::smallLines, probing, end));
    }
}

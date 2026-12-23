package com.thenathe.joinery.cells;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What is remembered of the connections of small redstone always is what working them out anew would give. */
class MiniNetTest {
    private static final BlockPos POS = new BlockPos(15, 64, 0);
    private static BlockState dust;
    private static BlockState repeater;

    @BeforeAll
    static void startGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        dust = Blocks.REDSTONE_WIRE.defaultBlockState();
        repeater = Blocks.REPEATER.defaultBlockState();
    }

    /** A small world, asked either through what is remembered or without it. */
    private static final class World {
        final CellStore store = new CellStore();
        final Map<BlockPos, BlockState> blocks = new HashMap<>();
        boolean flows;
        final MiniLinks.View remembering = new Look(store.net());
        final MiniLinks.View working = new Look(null);

        private final class Look implements MiniLinks.View {
            private final MiniNet net;

            Look(MiniNet net) {
                this.net = net;
            }

            @Override
            public Cell cell(BlockPos pos) {
                return store.get(pos);
            }

            @Override
            public BlockState block(BlockPos pos) {
                return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
            }

            @Override
            public boolean flows() {
                return flows;
            }

            @Override
            public MiniNet net() {
                return net;
            }
        }

        void put(BlockPos pos, Piece... parts) {
            store.put(pos.asLong(), new Cell(0, 0, 0, List.of(parts)));
        }

        List<Spot> beside(Spot spot, Direction side) {
            List<Joint> joints = MiniLinks.joints(remembering, spot, side);
            assertEquals(MiniLinks.joints(working, spot, side), joints);
            return joints.stream().map(Joint::spot).toList();
        }

        void assertRemembersRightly(Iterable<BlockPos> positions) {
            for (BlockPos pos : positions) {
                Cell cell = store.get(pos);
                if (cell == null) {
                    continue;
                }
                List<Piece> pieces = cell.pieces(remembering.block(pos));
                for (Piece piece : pieces) {
                    if (Mini.isWire(piece) || Mini.isDiode(piece)) {
                        assertRemembersRightly(Spot.of(pos, piece), piece);
                    }
                }
            }
        }

        private void assertRemembersRightly(Spot spot, Piece piece) {
            List<Spot> lines = new ArrayList<>();
            for (Direction side : spot.sides()) {
                for (Spot other : beside(spot, side)) {
                    if (Mini.isWire(MiniLinks.at(working, other))) {
                        lines.add(other);
                    }
                }
            }
            MiniNet.Node node = store.net().at(spot);
            assertEquals(piece, node.piece(remembering));
            List<MiniNet.Node> remembered = store.net().linesBeside(remembering, node);
            assertEquals(lines, remembered.stream().map(line -> line.spot).toList());
            for (MiniNet.Node line : remembered) {
                assertEquals(MiniLinks.at(working, line.spot), line.piece(remembering));
            }
        }
    }

    private static Piece dust(int dx, int dy, int dz) {
        return new Piece(dust, dx, dy, dz);
    }

    @Test
    void piecesThatComeAndGoAreNoticedAround() {
        World world = new World();
        world.put(POS, dust(4, 0, 4));
        Spot line = Spot.of(POS, dust(4, 0, 4));
        assertTrue(world.beside(line, Direction.EAST).isEmpty());

        BlockPos east = POS.east();
        Spot next = Spot.of(east, dust(-4, 0, 4));
        world.put(east, dust(-4, 0, 4));
        assertEquals(List.of(next), world.beside(line, Direction.EAST));

        // Raised onto a slab, moved to the other quarter, and turned into a repeater in the same place.
        world.put(east, new Piece(Blocks.SMOOTH_STONE_SLAB.defaultBlockState(), 0, 0, 0), dust(-4, 8, 4));
        assertEquals(List.of(Spot.of(east, dust(-4, 8, 4))), world.beside(line, Direction.EAST));
        world.put(east, dust(-4, 0, -4));
        assertTrue(world.beside(line, Direction.EAST).isEmpty());
        world.put(east, new Piece(repeater, -4, 0, 4));
        assertEquals(List.of(next), world.beside(line, Direction.EAST));
        assertTrue(world.store.net().linesBeside(world.remembering, world.store.net().at(line)).isEmpty());

        world.store.put(east.asLong(), null);
        assertTrue(world.beside(line, Direction.EAST).isEmpty());
    }

    @Test
    void aChunkThatIsPutAwayAndComesBackIsNoticedBesideIt() {
        World world = new World();
        BlockPos east = POS.east();
        world.put(POS, dust(4, 0, 4));
        world.put(east, dust(-4, 0, 4));
        Spot line = Spot.of(POS, dust(4, 0, 4));
        assertEquals(1, world.beside(line, Direction.EAST).size());
        world.store.removeChunk(ChunkPos.containing(east));
        assertNull(world.store.get(east));
        assertTrue(world.beside(line, Direction.EAST).isEmpty());
        world.put(east, dust(-4, 0, 4));
        assertEquals(1, world.beside(line, Direction.EAST).size());
    }

    @Test
    void aStrengthIsSeenThroughTheSameNode() {
        World world = new World();
        world.put(POS, dust(4, 0, 4), dust(-4, 0, 4));
        MiniNet.Node node = world.store.net().at(Spot.of(POS, dust(4, 0, 4)));
        world.put(POS, Mini.wire(dust(4, 0, 4), 17), dust(-4, 0, 4));
        assertEquals(17, node.piece(world.remembering).data());
        assertEquals(17, world.store.net().at(node.spot).piece(world.remembering).data());
    }

    @Test
    void blocksAndRulesAreLookedAtEachTime() {
        World world = new World();
        BlockPos up = POS.east().above();
        world.put(POS, dust(4, 0, 4));
        world.put(up, dust(-4, 0, 4));
        Spot low = Spot.of(POS, dust(4, 0, 4));
        assertTrue(world.beside(low, Direction.EAST).isEmpty());
        world.flows = true;
        assertEquals(1, world.beside(low, Direction.EAST).size());
        // Nobody tells of this block, as when a mod writes it straight into the chunk.
        world.blocks.put(POS.above(), Blocks.STONE.defaultBlockState());
        assertTrue(world.beside(low, Direction.EAST).isEmpty());
        world.blocks.remove(POS.above());
        assertEquals(1, world.beside(low, Direction.EAST).size());
        world.flows = false;
        assertTrue(world.beside(low, Direction.EAST).isEmpty());
    }

    @Test
    void aPieceThatIsTheBlockInTheWorldForAMomentStaysJoined() {
        World world = new World();
        world.put(POS, dust(4, 0, 4), dust(-4, 0, 4));
        Spot west = Spot.of(POS, dust(-4, 0, 4));
        assertEquals(1, world.beside(west, Direction.EAST).size());
        world.store.put(POS.asLong(), new Cell(4, 0, 4, List.of(dust(-4, 0, 4))));
        assertTrue(world.beside(west, Direction.EAST).isEmpty());
        world.blocks.put(POS, dust);
        assertEquals(1, world.beside(west, Direction.EAST).size());
        world.blocks.remove(POS);
        assertTrue(world.beside(west, Direction.EAST).isEmpty());
    }

    /** Thousands of changes of every kind in a cube of a few blocks, with all connections compared after each. */
    @Test
    void anyChangeLeavesOnlyWhatIsTrue() {
        Random random = new Random(26);
        World world = new World();
        List<BlockPos> cube = new ArrayList<>();
        // Over the corner of four chunks.
        BlockPos.betweenClosed(14, 64, 14, 17, 66, 17).forEach(pos -> cube.add(pos.immutable()));
        for (int change = 0; change < 6000; change++) {
            BlockPos pos = cube.get(random.nextInt(cube.size()));
            switch (random.nextInt(12)) {
                case 0 -> world.store.put(pos.asLong(), null);
                case 1 -> world.blocks.put(pos, Blocks.STONE.defaultBlockState());
                case 2, 3 -> world.blocks.remove(pos);
                case 4 -> world.flows = !world.flows;
                case 5 -> {
                    if (random.nextInt(8) == 0) {
                        world.store.removeChunk(ChunkPos.containing(pos));
                    }
                }
                case 6 -> {
                    Piece mined = dust(4 - 8 * random.nextInt(2), 0, 4 - 8 * random.nextInt(2));
                    List<Piece> others = somePieces(random);
                    others.removeIf(Spot.of(pos, mined)::holds);
                    world.store.put(pos.asLong(), new Cell(mined.dx(), 0, mined.dz(), others));
                    world.blocks.put(pos, random.nextBoolean() ? dust : repeater);
                }
                case 7, 8 -> switchSomething(world.store, pos, random);
                default -> world.store.put(pos.asLong(), new Cell(0, 0, 0, somePieces(random)));
            }
            world.assertRemembersRightly(cube);
        }
    }

    private static List<Piece> somePieces(Random random) {
        List<Piece> pieces = new ArrayList<>();
        for (int tries = 1 + random.nextInt(6); tries > 0; tries--) {
            Direction on = random.nextBoolean() ? null : Direction.from3DDataValue(random.nextInt(6));
            Direction.Axis off = on == null ? Direction.Axis.Y : on.getAxis();
            boolean whole = on != null && random.nextInt(4) == 0;
            int height = on == null && random.nextInt(3) == 0 ? 8 : 0;
            int dx = off == Direction.Axis.X || whole ? 0 : 4 - 8 * random.nextInt(2);
            int dy = off == Direction.Axis.Y || whole ? height : 4 - 8 * random.nextInt(2);
            int dz = off == Direction.Axis.Z || whole ? 0 : 4 - 8 * random.nextInt(2);
            BlockState state = !whole && random.nextInt(4) == 0 ? repeater : dust;
            Piece piece = new Piece(state, dx, dy, dz, random.nextInt(31), on);
            if (pieces.stream().noneMatch(other -> Spot.of(BlockPos.ZERO, other).equals(Spot.of(BlockPos.ZERO, piece)))) {
                pieces.add(piece);
            }
        }
        return pieces;
    }

    private static void switchSomething(CellStore store, BlockPos pos, Random random) {
        Cell cell = store.get(pos);
        if (cell != null) {
            List<Piece> parts = cell.parts().stream().map(part -> part.withData(random.nextInt(31))).toList();
            Piece host = cell.host(dust);
            store.put(pos.asLong(), new Cell(host.dx(), host.dy(), host.dz(), parts));
        }
    }

    /** A chunk is drawn on another thread, which never goes through what the server remembers. */
    @Test
    void anotherThreadCanReadWhileThePiecesChange() throws InterruptedException {
        World world = new World();
        BlockPos east = POS.east();
        Spot line = Spot.of(POS, dust(4, 0, 4));
        world.put(POS, dust(4, 0, 4));
        AtomicBoolean over = new AtomicBoolean();
        AtomicReference<Throwable> problem = new AtomicReference<>();
        Thread drawing = new Thread(() -> {
            try {
                while (!over.get()) {
                    MiniLinks.View view = MiniLinks.View.steady(world.working);
                    assertNull(view.net());
                    int joined = MiniLinks.joints(view, line, Direction.EAST).size();
                    assertEquals(joined > 0, MiniLinks.links(view, line).contains(Direction.EAST));
                }
            } catch (Throwable failure) {
                problem.set(failure);
            }
        });
        drawing.start();
        for (int change = 0; change < 20_000; change++) {
            if (change % 2 == 0) {
                world.put(east, dust(-4, 0, 4));
            } else {
                world.store.put(east.asLong(), null);
            }
            assertEquals(change % 2 == 0, !world.store.net().joints(world.remembering, line, Direction.EAST).isEmpty());
        }
        over.set(true);
        drawing.join();
        assertNull(problem.get());
    }
}

package com.thenathe.joinery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.MiniDiodes;
import com.thenathe.joinery.cells.MiniDiodes.RepeaterStep;
import com.thenathe.joinery.cells.MiniLinks;
import com.thenathe.joinery.cells.MiniTicks;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.Spot;
import com.thenathe.joinery.cells.WirePass;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SmallRedstoneTest {
    @BeforeAll
    static void startGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** Lines in a row, numbered from zero, with outside power on some of them. Counts how often each is asked. */
    private static final class Row implements WirePass.Net<Integer> {
        final int[] strength;
        final Map<Integer, Integer> outside = new HashMap<>();
        final int[] askedOutside;

        Row(int length) {
            strength = new int[length];
            askedOutside = new int[length];
        }

        @Override
        public List<Integer> neighbours(Integer line) {
            List<Integer> joined = new ArrayList<>();
            if (line > 0) {
                joined.add(line - 1);
            }
            if (line < strength.length - 1) {
                joined.add(line + 1);
            }
            return joined;
        }

        @Override
        public int strength(Integer line) {
            return strength[line];
        }

        @Override
        public int outside(Integer line) {
            askedOutside[line]++;
            return outside.getOrDefault(line, 0);
        }

        Map<Integer, Integer> settle(Integer... starts) {
            Map<Integer, Integer> changes = WirePass.settle(this, List.of(starts), Mini.MOST);
            changes.forEach((line, value) -> strength[line] = value);
            return changes;
        }
    }

    @Test
    void aSmallLineReachesFifteenBlocks() {
        Row row = new Row(40);
        row.outside.put(0, 2 * 15);
        row.settle(0);
        assertEquals(30, row.strength[0]);
        // Two quarters to the block: thirty quarters on, the line still carries the weakest signal.
        assertEquals(1, row.strength[29]);
        assertEquals(1, Mini.power(new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), 4, 0, 4, row.strength[29])));
        assertEquals(0, row.strength[30]);
        assertEquals(15, Mini.power(new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), 4, 0, 4, row.strength[1])));
        assertEquals(14, Mini.power(new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), 4, 0, 4, row.strength[2])));
    }

    @Test
    void aNetworkIsSettledInOnePass() {
        Row row = new Row(20);
        row.outside.put(0, 30);
        row.outside.put(19, 20);
        Map<Integer, Integer> changes = row.settle(0);
        assertEquals(30, row.strength[0]);
        assertEquals(25, row.strength[5]);
        // The two sources meet where they are equally strong.
        assertEquals(16, row.strength[14]);
        assertEquals(16, row.strength[15]);
        assertEquals(20, row.strength[19]);
        for (int asked : row.askedOutside) {
            assertEquals(1, asked);
        }
        // The strongest line is first, so what hangs on the network is told in the order the power flows.
        assertEquals(0, changes.keySet().iterator().next());

        // The source goes: every line falls dark in the same single pass.
        row.outside.remove(0);
        row.outside.remove(19);
        row.settle(0, 19);
        for (int strength : row.strength) {
            assertEquals(0, strength);
        }
    }

    @Test
    void aSettledLineEndsThePassAtOnce() {
        Row row = new Row(20);
        row.outside.put(0, 30);
        row.settle(0);
        java.util.Arrays.fill(row.askedOutside, 0);
        assertTrue(row.settle(7).isEmpty());
        assertEquals(1, row.askedOutside[7]);
        assertEquals(0, row.askedOutside[8]);
    }

    @Test
    void aRepeaterWaitsItsDelayAndCanBeLocked() {
        assertEquals(2, MiniDiodes.repeaterDelay(1));
        assertEquals(8, MiniDiodes.repeaterDelay(4));
        MiniTicks<String> ticks = new MiniTicks<>();
        assertTrue(MiniDiodes.repeaterShouldWait(false, false, true));
        ticks.schedule("repeater", 100 + MiniDiodes.repeaterDelay(3));
        ticks.schedule("repeater", 101);
        assertTrue(ticks.isWaiting("repeater"));
        assertTrue(ticks.takeDue(105).isEmpty());
        assertEquals(List.of("repeater"), ticks.takeDue(106));
        assertFalse(ticks.isWaiting("repeater"));

        assertEquals(RepeaterStep.TURN_ON, MiniDiodes.repeaterStep(false, false, true));
        assertEquals(RepeaterStep.TURN_OFF, MiniDiodes.repeaterStep(true, false, false));
        assertEquals(RepeaterStep.STAY, MiniDiodes.repeaterStep(true, false, true));
        // A pulse that ended during the wait still comes out.
        assertEquals(RepeaterStep.PULSE, MiniDiodes.repeaterStep(false, false, false));

        // Locked, it keeps what it has whatever comes in.
        assertFalse(MiniDiodes.repeaterShouldWait(true, true, false));
        assertFalse(MiniDiodes.repeaterShouldWait(false, true, true));
        assertEquals(RepeaterStep.STAY, MiniDiodes.repeaterStep(true, true, false));
        assertEquals(RepeaterStep.STAY, MiniDiodes.repeaterStep(false, true, true));
    }

    @Test
    void waitsAreListedForSavingAndCanBeTakenBack() {
        MiniTicks<String> ticks = new MiniTicks<>();
        assertTrue(ticks.schedule("repeater", 108));
        assertTrue(ticks.schedule("comparator", 102));
        // A second wait for the same piece changes nothing.
        assertFalse(ticks.schedule("repeater", 101));
        assertEquals(Map.of("repeater", 108L, "comparator", 102L), ticks.waiting());
        // They are saved in the order they started, which decides who comes first when two end together.
        assertEquals(List.of("repeater", "comparator"), List.copyOf(ticks.waiting().keySet()));

        // A chunk that is put away takes its waits with it, and brings them back with the time they had.
        ticks.cancel("repeater");
        assertFalse(ticks.isWaiting("repeater"));
        assertEquals(List.of("comparator"), ticks.takeDue(110));
        assertTrue(ticks.schedule("repeater", 108));
        assertEquals(List.of("repeater"), ticks.takeDue(110));
        assertTrue(ticks.waiting().isEmpty());
    }

    @Test
    void aComparatorComparesAndSubtracts() {
        assertEquals(9, MiniDiodes.comparatorOutput(false, 9, 4));
        assertEquals(9, MiniDiodes.comparatorOutput(false, 9, 9));
        assertEquals(0, MiniDiodes.comparatorOutput(false, 9, 10));
        assertEquals(5, MiniDiodes.comparatorOutput(true, 9, 4));
        assertEquals(0, MiniDiodes.comparatorOutput(true, 9, 9));
        assertEquals(0, MiniDiodes.comparatorOutput(true, 9, 12));
        assertEquals(0, MiniDiodes.comparatorOutput(false, 0, 0));
        assertTrue(MiniDiodes.comparatorLit(false, 9, 9));
        assertFalse(MiniDiodes.comparatorLit(true, 9, 9));
        assertTrue(MiniDiodes.comparatorLit(true, 9, 4));
        assertFalse(MiniDiodes.comparatorLit(false, 0, 0));
    }

    @Test
    void quartersStepWithinTheirSpaceAndIntoTheNext() {
        BlockPos pos = new BlockPos(3, 64, -2);
        Spot northWest = new Spot(pos, -4, 0, -4);
        assertEquals(new Spot(pos, 4, 0, -4), northWest.step(Direction.EAST));
        assertEquals(new Spot(pos.west(), 4, 0, -4), northWest.step(Direction.WEST));
        assertEquals(new Spot(pos.north(), -4, 0, 4), northWest.step(Direction.NORTH));
        assertEquals(new Spot(pos, -4, 0, 4), northWest.step(Direction.SOUTH));
    }

    @Test
    void aLinePointsWhereItRuns() {
        assertTrue(MiniLinks.pointsAt(EnumSet.noneOf(Direction.class), Direction.EAST));
        assertTrue(MiniLinks.pointsAt(EnumSet.of(Direction.WEST), Direction.EAST));
        assertFalse(MiniLinks.pointsAt(EnumSet.of(Direction.WEST), Direction.NORTH));
        assertFalse(MiniLinks.pointsAt(EnumSet.of(Direction.WEST, Direction.NORTH), Direction.EAST));
        assertTrue(MiniLinks.pointsAt(EnumSet.of(Direction.WEST, Direction.NORTH), Direction.NORTH));
    }

    @Test
    void smallLinesJoinInsideASpaceAndAreDrawnThatWay() {
        BlockState dust = Blocks.REDSTONE_WIRE.defaultBlockState();
        Piece west = new Piece(dust, -4, 0, -4, 30);
        Piece east = new Piece(dust, 4, 0, -4, 29);
        Cell cell = new Cell(0, 0, 0, List.of(west, east));
        BlockState host = Blocks.OAK_SLAB.defaultBlockState();
        MiniLinks.View view = new MiniLinks.View() {
            @Override
            public Cell cell(BlockPos pos) {
                return pos.equals(BlockPos.ZERO) ? cell : null;
            }

            @Override
            public BlockState block(BlockPos pos) {
                return pos.equals(BlockPos.ZERO) ? host : Blocks.AIR.defaultBlockState();
            }
        };
        assertEquals(EnumSet.of(Direction.EAST), MiniLinks.links(view, Spot.of(BlockPos.ZERO, west)));
        BlockState drawn = MiniLinks.drawn(view, BlockPos.ZERO, west);
        assertEquals(RedstoneSide.SIDE, drawn.getValue(RedstoneWireBlock.EAST));
        assertEquals(RedstoneSide.SIDE, drawn.getValue(RedstoneWireBlock.WEST));
        assertEquals(RedstoneSide.NONE, drawn.getValue(RedstoneWireBlock.NORTH));
        // The line runs east to west, so it powers what lies beyond either end and nothing to the north.
        assertEquals(15, MiniLinks.emitted(view, BlockPos.ZERO, Direction.WEST, true));
        assertEquals(15, MiniLinks.emitted(view, BlockPos.ZERO, Direction.EAST, true));
        assertEquals(0, MiniLinks.emitted(view, BlockPos.ZERO, Direction.NORTH, true));
        assertEquals(15, MiniLinks.emitted(view, BlockPos.ZERO, Direction.DOWN, true));
        assertEquals(0, MiniLinks.emitted(view, BlockPos.ZERO, Direction.EAST, false));

        // A repeater in the east quarter, facing out of the space, powers what is in front of it.
        Piece repeater = new Piece(Blocks.REPEATER.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST).setValue(BlockStateProperties.POWERED, true), 4, 0, 4);
        Cell withRepeater = new Cell(0, 0, 0, List.of(repeater));
        MiniLinks.View other = new MiniLinks.View() {
            @Override
            public Cell cell(BlockPos pos) {
                return pos.equals(BlockPos.ZERO) ? withRepeater : null;
            }

            @Override
            public BlockState block(BlockPos pos) {
                return host;
            }
        };
        assertEquals(15, MiniLinks.emitted(other, BlockPos.ZERO, Direction.EAST, false));
        assertEquals(0, MiniLinks.emitted(other, BlockPos.ZERO, Direction.SOUTH, true));
    }

    /** Spaces that hold nothing but the given small pieces, in a world that is otherwise empty. */
    private static MiniLinks.View spaces(Map<BlockPos, List<Piece>> pieces) {
        return new MiniLinks.View() {
            @Override
            public Cell cell(BlockPos pos) {
                return pieces.containsKey(pos) ? new Cell(0, 0, 0, pieces.get(pos)) : null;
            }

            @Override
            public BlockState block(BlockPos pos) {
                return Blocks.AIR.defaultBlockState();
            }
        };
    }

    @Test
    void aLineClimbsHalfABlockAndNoMore() {
        BlockState dust = Blocks.REDSTONE_WIRE.defaultBlockState();
        BlockPos pos = new BlockPos(0, 64, 0);
        Piece onFloor = new Piece(dust, -4, 0, -4);
        Piece onSlab = new Piece(dust, 4, 8, -4);
        Piece onTopSlab = new Piece(dust, 4, 16, 4);
        // The floor of the space above the next one is half a block higher than the slab.
        Piece onBlockBeside = new Piece(dust, -4, 0, -4);
        MiniLinks.View view = spaces(Map.of(pos, List.of(onFloor, onSlab, onTopSlab), pos.east().above(), List.of(onBlockBeside)));

        Spot floor = Spot.of(pos, onFloor);
        Spot slab = Spot.of(pos, onSlab);
        Spot high = Spot.of(pos.east().above(), onBlockBeside);
        assertEquals(List.of(slab), MiniLinks.beside(view, floor, Direction.EAST));
        assertEquals(List.of(floor), MiniLinks.beside(view, slab, Direction.WEST));
        assertEquals(List.of(high), MiniLinks.beside(view, slab, Direction.EAST));
        assertEquals(List.of(slab), MiniLinks.beside(view, high, Direction.WEST));
        assertEquals(8, high.heightAbove(slab));
        // From the floor to the top of a whole block is too far.
        assertTrue(MiniLinks.beside(view, floor, Direction.SOUTH).isEmpty());
        assertEquals(List.of(Spot.of(pos, onTopSlab)), MiniLinks.beside(view, slab, Direction.SOUTH));

        assertEquals(EnumSet.of(Direction.EAST), MiniLinks.links(view, floor));
        assertEquals(EnumSet.of(Direction.WEST, Direction.EAST, Direction.SOUTH), MiniLinks.links(view, slab));
        // The lower piece draws the riser, as high as the step.
        assertEquals(Map.of(Direction.EAST, 8), MiniLinks.climbs(view, floor));
        assertEquals(Map.of(Direction.EAST, 8, Direction.SOUTH, 8), MiniLinks.climbs(view, slab));
        assertTrue(MiniLinks.climbs(view, high).isEmpty());
    }

    @Test
    void aTorchBesideSmallRedstoneIsKeptAndLightsThePort() {
        Piece line = new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), -4, 0, -4, 30);
        Piece torch = new Piece(Blocks.REDSTONE_TORCH.defaultBlockState(), 4, 0, 4);
        Cell cell = new Cell(0, 0, 0, List.of(line, torch));
        Cell read = Cell.CODEC.parse(JsonOps.INSTANCE, Cell.CODEC.encodeStart(JsonOps.INSTANCE, cell).getOrThrow()).getOrThrow();
        assertEquals(cell.parts(), read.parts());
        assertEquals(7, read.partsLight());
        assertFalse(Mini.is(torch));
    }

    @Test
    void smallPiecesKeepToTheirQuarterAndSurviveSaving() {
        BlockState dust = Blocks.REDSTONE_WIRE.defaultBlockState();
        Piece small = new Piece(dust, 4, 8, -4, 17);
        assertTrue(Mini.isWire(small));
        assertFalse(Mini.is(new Piece(dust, 0, 8, 0)));
        var box = small.outline().bounds();
        assertEquals(0.5, box.minX, 1.0E-6);
        assertEquals(1.0, box.maxX, 1.0E-6);
        assertEquals(0.5, box.maxZ, 1.0E-6);
        assertEquals(0.5, box.minY, 1.0E-6);
        assertTrue(small.collision().isEmpty());

        var saved = Piece.CODEC.encodeStart(JsonOps.INSTANCE, small).getOrThrow();
        assertEquals(small, Piece.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow());
        // A piece without data is written exactly as it was before pieces had any, so older saves read the same.
        Piece lantern = new Piece(Blocks.LANTERN.defaultBlockState(), 4, 0, 4);
        var plain = Piece.CODEC.encodeStart(JsonOps.INSTANCE, lantern).getOrThrow();
        assertFalse(plain.getAsJsonObject().has("data"));
        assertEquals(lantern, Piece.CODEC.parse(JsonOps.INSTANCE, plain).getOrThrow());
    }

    @Test
    void onlyTheSmallObserverBlocksTheWay() {
        for (Direction surface : Direction.values()) {
            for (var block : List.of(Blocks.REDSTONE_WIRE, Blocks.REPEATER, Blocks.COMPARATOR)) {
                boolean wall = surface.getAxis().isHorizontal();
                Piece small = new Piece(block.defaultBlockState(), surface.getAxis() == Direction.Axis.X ? 0 : 4, wall ? 4 : 0,
                        surface.getAxis() == Direction.Axis.Z ? 0 : 4, 0, surface);
                assertTrue(small.collision().isEmpty(), () -> small + " is in the way");
                assertFalse(small.outline().isEmpty(), () -> small + " can't be aimed at");
            }
        }
        Piece repeater = new Piece(Blocks.REPEATER.defaultBlockState(), -4, 0, -4);
        Piece observer = new Piece(Blocks.OBSERVER.defaultBlockState(), 4, 0, 4);
        assertEquals(observer.outline().bounds(), observer.collision().bounds());
        // Together in one space the observer is all there is to bump into.
        assertEquals(observer.collision().bounds(), new Cell(-4, 0, -4, List.of(observer)).collision(repeater.state()).bounds());
        // Full-size dust that lies in a shared space is walked through as well.
        assertTrue(new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), 0, 0, 0, 0, Direction.DOWN).collision().isEmpty());
        assertTrue(new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), 0, 0, 0).collision().isEmpty());
    }
}

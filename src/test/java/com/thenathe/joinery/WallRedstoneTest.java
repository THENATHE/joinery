package com.thenathe.joinery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.Faces;
import com.thenathe.joinery.cells.Joint;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.MiniLinks;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.Spot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class WallRedstoneTest {
    private static final BlockPos POS = new BlockPos(0, 64, 0);

    @BeforeAll
    static void startGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** A few spaces with redstone in them and a few solid blocks, in a world that is otherwise empty. */
    private static final class Place implements MiniLinks.View {
        final Map<BlockPos, List<Piece>> pieces = new HashMap<>();
        final Map<BlockPos, BlockState> blocks = new HashMap<>();
        boolean flows;

        Spot put(BlockPos pos, Piece piece) {
            pieces.computeIfAbsent(pos, at -> new ArrayList<>()).add(piece);
            return Spot.of(pos, piece);
        }

        Place stone(BlockPos... positions) {
            for (BlockPos pos : positions) {
                blocks.put(pos, Blocks.STONE.defaultBlockState());
            }
            return this;
        }

        @Override
        public Cell cell(BlockPos pos) {
            return pieces.containsKey(pos) ? new Cell(0, 0, 0, pieces.get(pos)) : null;
        }

        @Override
        public BlockState block(BlockPos pos) {
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        @Override
        public boolean flows() {
            return flows;
        }
    }

    private static Piece line(int dx, int dy, int dz, Direction on) {
        return new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), dx, dy, dz, 0, on);
    }

    private static void assertJoined(MiniLinks.View view, Spot one, Direction side, Spot other, Direction back) {
        assertEquals(List.of(new Joint(other, back)), MiniLinks.joints(view, one, side));
        assertEquals(List.of(new Joint(one, side)), MiniLinks.joints(view, other, back));
    }

    @Test
    void everySurfaceIsTheFloorTurned() {
        for (Direction surface : Direction.values()) {
            assertEquals(surface, Faces.toWorld(surface, Direction.DOWN));
            for (Direction direction : Direction.values()) {
                assertEquals(direction, Faces.toFloor(surface, Faces.toWorld(surface, direction)));
            }
            // Turned, not mirrored: east, up and south keep their order.
            var east = Faces.toWorld(surface, Direction.EAST).getUnitVec3i();
            var up = Faces.toWorld(surface, Direction.UP).getUnitVec3i();
            assertEquals(Faces.toWorld(surface, Direction.SOUTH).getUnitVec3i(), east.cross(up));
        }
        for (Direction wall : Direction.Plane.HORIZONTAL) {
            assertEquals(Direction.UP, Faces.toWorld(wall, Direction.NORTH));
        }
    }

    @Test
    void aSmallLineRunsUpAWallFromTheFloorToTheTop() {
        Place place = new Place().stone(POS.south());
        Spot floor = place.put(POS, new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), -4, 0, 4));
        Spot low = place.put(POS, line(-4, -4, 0, Direction.SOUTH));
        Spot high = place.put(POS, line(-4, 4, 0, Direction.SOUTH));
        Spot top = place.put(POS.south().above(), new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), -4, 0, -4));
        assertJoined(place, floor, Direction.SOUTH, low, Direction.DOWN);
        assertJoined(place, low, Direction.UP, high, Direction.DOWN);
        assertJoined(place, high, Direction.UP, top, Direction.NORTH);

        // A block over the space covers the edge.
        place.stone(POS.above());
        assertTrue(MiniLinks.joints(place, high, Direction.UP).isEmpty());
        assertTrue(MiniLinks.joints(place, top, Direction.NORTH).isEmpty());
    }

    @Test
    void linesTurnFromWallToWall() {
        Place place = new Place().stone(POS.south(), POS.east());
        Spot south = place.put(POS, line(4, -4, 0, Direction.SOUTH));
        Spot east = place.put(POS, line(0, -4, 4, Direction.EAST));
        assertJoined(place, south, Direction.EAST, east, Direction.SOUTH);

        // Around the outer corner of the block they both lie on.
        Place corner = new Place().stone(POS.south());
        Spot front = corner.put(POS, line(4, -4, 0, Direction.SOUTH));
        Spot side = corner.put(POS.south().east(), line(0, -4, -4, Direction.WEST));
        assertJoined(corner, front, Direction.EAST, side, Direction.NORTH);
        corner.stone(POS.east());
        assertTrue(MiniLinks.joints(corner, front, Direction.EAST).isEmpty());
    }

    @Test
    void fullSizeLinesJoinEachOtherAndSmallOnes() {
        Place place = new Place().stone(POS.south(), POS.south().above());
        Spot low = place.put(POS, line(0, 0, 0, Direction.SOUTH));
        Spot high = place.put(POS.above(), line(0, 0, 0, Direction.SOUTH));
        Spot small = place.put(POS.east(), line(-4, -4, 0, Direction.SOUTH));
        assertTrue(low.isWhole());
        assertJoined(place, low, Direction.UP, high, Direction.DOWN);
        assertJoined(place, low, Direction.EAST, small, Direction.WEST);
        // One on the opposite wall has nothing to do with it.
        place.put(POS, line(0, 0, 0, Direction.NORTH));
        assertEquals(Set.of(Direction.UP, Direction.EAST), MiniLinks.links(place, low));
    }

    @Test
    void theGamesDustOnTopOfTheWallIsJoined() {
        Place place = new Place().stone(POS.south());
        Spot line = place.put(POS, line(0, 0, 0, Direction.SOUTH));
        BlockPos top = POS.south().above();
        place.blocks.put(top, Blocks.REDSTONE_WIRE.defaultBlockState());
        assertTrue(MiniLinks.links(place, line).contains(Direction.UP));
        assertEquals(RedstoneSide.SIDE,
                MiniLinks.sideOfDust(place, top, Direction.NORTH));
        assertEquals(RedstoneSide.NONE,
                MiniLinks.sideOfDust(place, top, Direction.SOUTH));
    }

    @Test
    void aLineReachesASlabOnTopOfItsWall() {
        Place place = new Place().stone(POS.south());
        Spot line = place.put(POS, line(-4, 4, 0, Direction.SOUTH));
        Spot onSlab = place.put(POS.south().above(), new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), -4, 8, -4));
        assertJoined(place, line, Direction.UP, onSlab, Direction.NORTH);
        assertEquals(8, MiniLinks.gapAbove(place, line));
    }

    @Test
    void smallLinesOnlyCrossAWholeBlockWhereRedstoneRunsOverEdges() {
        Place place = new Place().stone(POS.south());
        Spot low = place.put(POS, new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), -4, 0, 4));
        Spot high = place.put(POS.south().above(), new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), -4, 0, -4));
        assertTrue(MiniLinks.joints(place, low, Direction.SOUTH).isEmpty());
        place.flows = true;
        assertJoined(place, low, Direction.SOUTH, high, Direction.NORTH);
        assertEquals(Map.of(Direction.SOUTH, 16), MiniLinks.climbs(place, low));
        place.stone(POS.above());
        assertTrue(MiniLinks.joints(place, low, Direction.SOUTH).isEmpty());
    }

    @Test
    void aSmallObserverGivesItsPulseOutOfItsBack() {
        BlockState observer = Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST)
                .setValue(BlockStateProperties.POWERED, true);
        Piece piece = new Piece(observer, 4, 8, 4);
        assertTrue(Mini.isObserver(piece));
        assertEquals(Direction.EAST, Mini.output(piece));
        assertEquals(0.5, piece.outline().bounds().minY, 1.0E-6);
        Place place = new Place();
        place.put(POS, piece);
        assertEquals(15, MiniLinks.emitted(place, POS, Direction.EAST, false));
        assertEquals(0, MiniLinks.emitted(place, POS, Direction.WEST, false));
        assertEquals(0, MiniLinks.emitted(place, POS, Direction.UP, false));

        // A line in the eighth behind it turns to it; one under that doesn't.
        BlockPos beside = POS.east();
        Spot behind = place.put(beside, new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), -4, 8, 4));
        Spot below = place.put(beside, new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), -4, 0, 4));
        assertEquals(Set.of(Direction.WEST), MiniLinks.links(place, behind));
        assertTrue(MiniLinks.links(place, below).isEmpty());
    }

    @Test
    void aSmallLineKnowsWhereItMeetsTheMiddle() {
        Place place = new Place();
        Spot small = place.put(POS, new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), 4, 0, -4));
        place.blocks.put(POS.east(), Blocks.REDSTONE_WIRE.defaultBlockState());
        assertEquals(Set.of(Direction.EAST), MiniLinks.meetsMiddle(place, small));
    }

    @Test
    void aRepeaterOnAWallPointsAlongIt() {
        BlockState repeater = Blocks.REPEATER.defaultBlockState().setValue(BlockStateProperties.POWERED, true)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Faces.toFloor(Direction.SOUTH, Direction.DOWN));
        Piece piece = new Piece(repeater, -4, 4, 0, 0, Direction.SOUTH);
        assertEquals(Direction.UP, Mini.output(piece));
        Place place = new Place();
        place.put(POS, piece);
        assertEquals(15, MiniLinks.emitted(place, POS, Direction.UP, false));
        assertEquals(0, MiniLinks.emitted(place, POS, Direction.EAST, false));
    }

    @Test
    void wallPiecesAreSavedAndOldOnesReadAsBefore() {
        Piece piece = line(4, -4, 0, Direction.SOUTH).withData(17);
        var json = Piece.CODEC.encodeStart(JsonOps.INSTANCE, piece).getOrThrow();
        assertEquals(piece, Piece.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());

        Piece old = Piece.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"state": {"id": "minecraft:redstone_wire"}, "dx": 4, "dz": -4, "data": 12}""")).getOrThrow();
        assertNull(old.on());
        assertTrue(Mini.isWire(old));
        assertEquals(Direction.DOWN, old.heldFrom());
        assertFalse(Piece.CODEC.encodeStart(JsonOps.INSTANCE, old).getOrThrow().getAsJsonObject().has("on"));
    }

    @Test
    void aWallPieceLiesFlatAgainstItsWall() {
        var box = line(4, -4, 0, Direction.SOUTH).outline().bounds();
        assertEquals(15 / 16.0, box.minZ, 1.0E-6);
        assertEquals(0.5, box.minX, 1.0E-6);
        assertEquals(0.5, box.maxY, 1.0E-6);
        // Half way in, on a vertical slab.
        assertEquals(0.5, line(4, -4, -8, Direction.SOUTH).outline().bounds().maxZ, 1.0E-6);
    }

    @Test
    void aLineTakenAwayWhileItIsDrawnStaysForThatDrawing() {
        Place place = new Place();
        Spot line = place.put(POS, new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), -4, 0, -4));
        place.put(POS.north(), new Piece(Blocks.REDSTONE_WIRE.defaultBlockState(), -4, 0, 4));
        // The space to the north is empty from the second look on.
        MiniLinks.View changing = new MiniLinks.View() {
            private boolean gone;

            @Override
            public Cell cell(BlockPos pos) {
                if (!pos.equals(POS.north())) {
                    return place.cell(pos);
                }
                Cell cell = gone ? null : place.cell(pos);
                gone = true;
                return cell;
            }

            @Override
            public BlockState block(BlockPos pos) {
                return place.block(pos);
            }
        };
        assertEquals(Set.of(Direction.NORTH), MiniLinks.links(MiniLinks.View.steady(changing), line));
    }
}

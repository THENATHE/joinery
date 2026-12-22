package com.thenathe.joinery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParseException;
import com.mojang.serialization.JsonOps;
import com.thenathe.joinery.cells.Attachment;
import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.CellStore;
import com.thenathe.joinery.cells.MiniLinks;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.Posts;
import com.thenathe.joinery.cells.Sharing;
import com.thenathe.joinery.config.ServerSettings;
import com.thenathe.joinery.mounts.Mount;
import com.thenathe.joinery.mounts.Mounts;
import com.thenathe.joinery.mounts.PaintingSize;
import com.thenathe.joinery.shapes.BuildRights;
import com.thenathe.joinery.shapes.ShapeBoxes;
import com.thenathe.joinery.shapes.ShapeData;
import com.thenathe.joinery.shapes.ShapeKind;
import com.thenathe.joinery.shapes.ShapeNames;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class JoineryTest {
    @BeforeAll
    static void startGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static double volume(ShapeKind kind, Direction facing) {
        return ShapeBoxes.boxes(kind, facing, false).stream().mapToDouble(ShapeBoxes.Box::volume).sum();
    }

    @Test
    void shapesHaveTheirVolumeWhicheverWayTheyFace() {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            assertEquals(0.5, volume(ShapeKind.VERTICAL_SLAB, facing), 1.0E-6);
            assertEquals(0.25, volume(ShapeKind.STEP, facing), 1.0E-6);
            assertEquals(0.25, volume(ShapeKind.VERTICAL_STEP, facing), 1.0E-6);
            assertEquals(0.75, volume(ShapeKind.VERTICAL_STAIRS, facing), 1.0E-6);
        }
    }

    @Test
    void verticalStairsLeaveOnlyTheOppositeCornerOpen() {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            ShapeBoxes.Box open = ShapeBoxes.boxes(ShapeKind.VERTICAL_STEP, facing.getOpposite(), false).getFirst();
            float x = (open.minX() + open.maxX()) / 2;
            float z = (open.minZ() + open.maxZ()) / 2;
            assertTrue(ShapeBoxes.boxes(ShapeKind.VERTICAL_STAIRS, facing, false).stream()
                    .noneMatch(box -> x > box.minX() && x < box.maxX() && z > box.minZ() && z < box.maxZ()), facing.toString());
        }
    }

    @Test
    void namesLeadToTheBaseBlock() {
        assertEquals("oak", ShapeNames.stem("oak_slab", "_slab"));
        assertNull(ShapeNames.stem("_slab", "_slab"));
        assertNull(ShapeNames.stem("oak_stairs", "_slab"));
        assertTrue(ShapeNames.baseCandidates("brick").contains("bricks"));
        assertTrue(ShapeNames.baseCandidates("oak").contains("oak_planks"));
    }

    @Test
    void cellsSurviveSaving() {
        Cell cell = new Cell(4, 0, -4, List.of(new Piece(Blocks.LANTERN.defaultBlockState(), -4, 8, 4)));
        var saved = Cell.CODEC.encodeStart(JsonOps.INSTANCE, cell).getOrThrow();
        Cell loaded = Cell.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
        BlockState host = Blocks.FLOWER_POT.defaultBlockState();
        assertEquals(cell.pieces(host), loaded.pieces(host));
    }

    @Test
    void waterThatHasNoRoomIsSavedAndOldSpacesLoadWithoutIt() {
        List<Piece> parts = List.of(new Piece(Blocks.OAK_SLAB.defaultBlockState(), 0, 0, 0));
        var wet = Cell.CODEC.encodeStart(JsonOps.INSTANCE, new Cell(0, 0, 0, parts, true)).getOrThrow().getAsJsonObject();
        assertTrue(wet.get("wet").getAsBoolean());
        var dry = Cell.CODEC.encodeStart(JsonOps.INSTANCE, new Cell(0, 0, 0, parts)).getOrThrow().getAsJsonObject();
        assertFalse(dry.has("wet"));
        BlockState host = Blocks.LEVER.defaultBlockState();
        assertEquals(new Cell(0, 0, 0, parts).pieces(host), Cell.CODEC.parse(JsonOps.INSTANCE, dry).getOrThrow().pieces(host));
    }

    @Test
    void piecesHoldWhatStandsOnThemWhicheverIsTheHost() {
        BlockState top = Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP);
        BlockState dust = Blocks.REDSTONE_WIRE.defaultBlockState();
        Cell underTop = new Cell(0, 0, 0, List.of(new Piece(top, 0, 0, 0)));
        assertTrue(Block.isFaceFull(underTop.support(dust), Direction.UP));
        assertFalse(Block.isFaceFull(underTop.support(dust), Direction.DOWN));
        Cell twoSlabs = new Cell(0, 0, 0, List.of(new Piece(top, 0, 0, 0)));
        assertTrue(Block.isFaceFull(twoSlabs.support(Blocks.STONE_SLAB.defaultBlockState()), Direction.NORTH));
        assertTrue(new Cell(0, 0, 0, List.of(new Piece(Blocks.LANTERN.defaultBlockState(), 4, 0, 4))).support(dust).max(Direction.Axis.Y) < 1);
    }

    @Test
    void aCarpetRunsThroughWhatStandsInIt() {
        BlockState carpet = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("red_carpet")).defaultBlockState();
        Piece lying = new Piece(carpet, 0, 0, 0);
        BlockState fence = Blocks.LANTERN.defaultBlockState();
        Cell cell = new Cell(0, 0, 0, List.of(lying));
        assertTrue(cell.runsThroughAnotherPiece(fence, lying));
        assertFalse(cell.runsThroughAnotherPiece(fence, cell.host(fence)));
        assertFalse(cell.runsThroughAnotherPiece(Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP), lying));
    }

    @Test
    void stringDoesSomethingAndCountsAsRedstone() {
        assertFalse(Sharing.canShare(Blocks.TRIPWIRE.defaultBlockState()));
        assertFalse(Sharing.canShare(Blocks.TRIPWIRE_HOOK.defaultBlockState()));
        assertTrue(Sharing.isRedstone(Blocks.TRIPWIRE.defaultBlockState()));
        assertTrue(Sharing.canShare(Blocks.POTTED_POPPY.defaultBlockState()));
    }

    @Test
    void aClickHasToLandOnItsBlock() {
        BlockPos pos = new BlockPos(5, -60, 5);
        assertTrue(BuildRights.landsOnBlock(clickAt(pos, 5.5, -59, 5.5)));
        assertTrue(BuildRights.landsOnBlock(clickAt(pos, 5, -59.5, 6)));
        assertFalse(BuildRights.landsOnBlock(clickAt(pos, 4005.5, -59, 5.5)));
        assertFalse(BuildRights.landsOnBlock(clickAt(pos, 5.5, Double.NaN, 5.5)));
        assertFalse(BuildRights.landsOnBlock(clickAt(pos, 5.5, -59, Double.POSITIVE_INFINITY)));
    }

    private static BlockHitResult clickAt(BlockPos pos, double x, double y, double z) {
        return new BlockHitResult(new Vec3(x, y, z), Direction.UP, pos, false);
    }

    @Test
    void theStoreFindsTheCellsOfOneChunk() {
        CellStore store = new CellStore();
        Cell cell = new Cell(4, 0, 4, List.of());
        for (BlockPos pos : List.of(new BlockPos(0, -60, 0), new BlockPos(15, 200, 15), new BlockPos(16, -60, 0), new BlockPos(-1, -60, -1))) {
            store.put(pos.asLong(), cell);
        }
        List<BlockPos> found = new ArrayList<>();
        store.forEachIn(new ChunkPos(0, 0), (pos, same) -> found.add(pos));
        assertEquals(Set.of(new BlockPos(0, -60, 0), new BlockPos(15, 200, 15)), Set.copyOf(found));
        store.forEachIn(new ChunkPos(-1, -1), (pos, same) -> found.add(pos));
        assertEquals(3, found.size());
    }

    @Test
    void aHitFindsThePieceItLandedOn() {
        BlockState host = Blocks.OAK_SLAB.defaultBlockState();
        Piece lantern = new Piece(Blocks.LANTERN.defaultBlockState(), 4, 8, 4);
        Cell cell = new Cell(0, 0, 0, List.of(lantern));
        assertEquals(lantern, cell.pieceAt(host, new Vec3(0.75, 0.7, 0.57)));
        assertEquals(host, cell.pieceAt(host, new Vec3(0.2, 0.5, 0.2)).state());
        assertEquals(15, cell.partsLight());
        assertFalse(cell.collision(host).isEmpty());
    }

    @Test
    void theStoreForgetsChunksAndPlainCells() {
        CellStore store = new CellStore();
        Cell cell = new Cell(4, 0, 4, List.of());
        BlockPos inside = new BlockPos(5, -60, 5);
        BlockPos outside = new BlockPos(-1, 70, 5);
        store.put(inside.asLong(), cell);
        store.put(outside.asLong(), cell);
        store.removeChunk(new ChunkPos(0, 0));
        assertNull(store.get(inside));
        assertEquals(cell, store.get(outside));
        store.put(outside.asLong(), new Cell(0, 0, 0, List.of()));
        assertNull(store.get(outside));
    }

    @Test
    void mountsTurnWithTheStructureTheyAreIn() {
        Mount mount = new Mount(new Vec3(0.25, 0.5, 0.96875), Optional.empty());
        assertEquals(new Vec3(0.03125, 0.5, 0.25), mount.rotated(Rotation.CLOCKWISE_90).centre());
        assertEquals(mount, mount.rotated(Rotation.CLOCKWISE_90).rotated(Rotation.COUNTERCLOCKWISE_90));
        assertEquals(mount, mount.mirrored(Mirror.LEFT_RIGHT).mirrored(Mirror.LEFT_RIGHT));
        // The middle of two blocks belongs to the block on its far side, whichever way round that is.
        assertEquals(0, new Mount(new Vec3(0, 0.5, 0.5), Optional.empty()).rotated(Rotation.CLOCKWISE_180).centre().x);
    }

    @Test
    void aFlatMountLiesDownAndKeepsItsSize() {
        AABB wide = AABB.ofSize(Vec3.ZERO, 2, 1, Mounts.DEPTH);
        Mount flat = new Mount(new Vec3(0.5, 0.03125, 0.5), Optional.of(Direction.UP));
        assertEquals(AABB.ofSize(new Vec3(3.5, 4.03125, 5.5), 2, Mounts.DEPTH, 1), flat.box(new BlockPos(3, 4, 5), Direction.SOUTH, wide));
        AABB sideways = AABB.ofSize(Vec3.ZERO, Mounts.DEPTH, 1, 2);
        assertEquals(AABB.ofSize(new Vec3(0.5, 0.03125, 0.5), 1, Mounts.DEPTH, 2), flat.box(BlockPos.ZERO, Direction.EAST, sideways));
    }

    @Test
    void mountsSurviveSaving() {
        Mount mount = new Mount(new Vec3(0.25, 0.5, 0.03125), Optional.of(Direction.DOWN));
        assertEquals(mount, Mount.CODEC.parse(JsonOps.INSTANCE, Mount.CODEC.encodeStart(JsonOps.INSTANCE, mount).getOrThrow()).getOrThrow());
    }

    @Test
    void settingsFillInWhatIsMissingAndStayInRange() {
        ServerSettings settings = ServerSettings.fromJson("{\"piecesPerSpace\": 400}");
        assertEquals(ServerSettings.MOST_PIECES, settings.piecesPerSpace);
        assertTrue(settings.sharedSpaces && settings.offGridMounts && settings.redstoneProbe);
        assertEquals(2, ServerSettings.fromJson("{\"piecesPerSpace\": 0}").piecesPerSpace);
        assertThrows(JsonParseException.class, () -> ServerSettings.fromJson(""));
    }

    @Test
    void recipeIngredientsAreReadWithoutOpeningTags() {
        // A tag that has not been filled in yet throws when its items are asked for.
        HolderSet<Item> unbound = HolderSet.emptyNamed(BuiltInRegistries.ITEM, ItemTags.ACACIA_LOGS);
        assertThrows(RuntimeException.class, unbound::size);
        assertNull(ShapeData.singleItem(unbound));

        assertEquals(Items.STONE, ShapeData.singleItem(HolderSet.direct(Items.STONE.builtInRegistryHolder())));
        assertNull(ShapeData.singleItem(HolderSet.direct(Items.STONE.builtInRegistryHolder(), Items.GRANITE.builtInRegistryHolder())));
    }

    @Test
    void paintingSizesAreTriedLargestFirst() {
        List<PaintingSize> sizes = new java.util.ArrayList<>(List.of(new PaintingSize(1, 2), new PaintingSize(4, 4), new PaintingSize(2, 1),
                new PaintingSize(1, 1)));
        sizes.sort(PaintingSize.LARGEST_FIRST);
        assertEquals(List.of(new PaintingSize(4, 4), new PaintingSize(2, 1), new PaintingSize(1, 2), new PaintingSize(1, 1)), sizes);
    }

    @Test
    void railsBetweenPostsCanBeAimedAtAndBlockTheWay() {
        BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
        Piece west = new Piece(fence, -4, 0, -4);
        Piece east = new Piece(fence, 4, 0, -4);
        Cell cell = new Cell(-4, 0, -4, List.of(east));
        BlockPos pos = new BlockPos(0, 64, 0);
        // The next space to the east has a post on its near side in the same row, and nothing else is around.
        Cell next = new Cell(-4, 0, -4, List.of());
        MiniLinks.View view = new MiniLinks.View() {
            @Override
            public Cell cell(BlockPos at) {
                return at.equals(pos) ? cell : at.equals(pos.east()) ? next : null;
            }

            @Override
            public BlockState block(BlockPos at) {
                return at.equals(pos) || at.equals(pos.east()) ? fence : Blocks.AIR.defaultBlockState();
            }
        };
        assertEquals(List.of(west, east), Posts.in(cell, fence));

        var outline = Posts.rails(view, pos, cell, fence, false);
        var collision = Posts.rails(view, pos, cell, fence, true);
        // Between the two posts of the space, and from the east post on to the edge of the space.
        assertTrue(contains(outline, 0.5, 0.8, 0.25));
        assertTrue(contains(outline, 0.95, 0.8, 0.25));
        // No rail to the west, where no post follows, and none in the other row.
        assertFalse(contains(outline, 0.05, 0.8, 0.25));
        assertFalse(contains(outline, 0.5, 0.8, 0.75));
        // A fence can't be jumped: its rails block the way a block and a half up, and never reach out of the space.
        assertTrue(contains(collision, 0.5, 1.4, 0.25));
        assertEquals(1.0, collision.bounds().maxX, 1.0E-6);
        assertEquals(1.5, collision.bounds().maxY, 1.0E-6);
    }

    /** Spaces side by side to the east, each with the same block as its host; stone lies on the first of them if asked. */
    private record Row(BlockPos start, BlockState host, List<Cell> cells, boolean covered) implements MiniLinks.View {
        @Override
        public Cell cell(BlockPos at) {
            int index = at.getX() - start.getX();
            return at.equals(start.east(index)) && index >= 0 && index < cells.size() ? cells.get(index) : null;
        }

        @Override
        public BlockState block(BlockPos at) {
            if (covered && at.getY() == start.getY() + 1) {
                return Blocks.STONE.defaultBlockState();
            }
            return cell(at) != null ? host : Blocks.AIR.defaultBlockState();
        }
    }

    @Test
    void wallsInQuartersRunOnAndKeepTheirPostsAtTheEnds() {
        BlockState wall = Blocks.COBBLESTONE_WALL.defaultBlockState();
        BlockPos pos = new BlockPos(0, 64, 0);
        Piece first = new Piece(wall, -4, 0, -4);
        Piece second = new Piece(Blocks.BRICK_WALL.defaultBlockState(), 4, 0, -4);
        Cell cell = new Cell(-4, 0, -4, List.of(second));
        Cell next = new Cell(-4, 0, -4, List.of());
        MiniLinks.View open = new Row(pos, wall, List.of(cell, next), false);
        List<Piece> posts = Posts.in(cell, wall);
        assertEquals(List.of(first, second), posts);

        // Any wall joins any wall, also in the next space. The one in the middle of the row is all rail.
        assertTrue(Posts.hasPartner(open, pos, first, Direction.EAST, posts));
        assertTrue(Posts.hasPartner(open, pos, second, Direction.EAST, posts));
        assertFalse(Posts.hidesPost(open, pos, first, posts));
        assertTrue(Posts.hidesPost(open, pos, second, posts));
        assertFalse(Posts.hidesPost(open, pos.east(), first, Posts.in(next, wall)));

        var outline = Posts.rails(open, pos, cell, wall, false);
        assertTrue(contains(outline, 0.75, 0.8, 0.25));
        assertTrue(contains(outline, 0.95, 0.8, 0.25));
        assertFalse(contains(outline, 0.75, 0.8, 0.03));
        assertEquals(14.0 / 16, outline.bounds().maxY, 1.0E-6);
        assertEquals(1.5, Posts.rails(open, pos, cell, wall, true).bounds().maxY, 1.0E-6);

        // Under a block the rails reach up to it.
        MiniLinks.View covered = new Row(pos, wall, List.of(cell, next), true);
        assertEquals(1.0, Posts.rails(covered, pos, cell, wall, false).bounds().maxY, 1.0E-6);
        assertTrue(Posts.hidesPost(covered, pos, second, posts));

        // A corner keeps its post, and a fence doesn't join a wall.
        Cell corner = new Cell(-4, 0, -4, List.of(second, new Piece(wall, -4, 0, 4)));
        assertFalse(Posts.hidesPost(new Row(pos, wall, List.of(corner), false), pos, first, Posts.in(corner, wall)));
        assertFalse(Posts.joins(wall, Blocks.OAK_FENCE.defaultBlockState()));
    }

    private static boolean contains(net.minecraft.world.phys.shapes.VoxelShape shape, double x, double y, double z) {
        return shape.toAabbs().stream().anyMatch(box -> box.contains(x, y, z));
    }

    @Test
    void redstoneThatNeedsTheWorldStaysTheBlockInTheWorld() {
        assertTrue(Sharing.mustBeHost(Blocks.REDSTONE_WIRE.defaultBlockState()));
        // A torch leaves that place to dust, and is told apart from an ordinary torch.
        assertFalse(Sharing.mustBeHost(Blocks.REDSTONE_TORCH.defaultBlockState()));
        assertTrue(Sharing.isTorch(Blocks.REDSTONE_TORCH.defaultBlockState()));
        assertTrue(Sharing.isTorch(Blocks.REDSTONE_WALL_TORCH.defaultBlockState()));
        assertFalse(Sharing.isTorch(Blocks.TORCH.defaultBlockState()));
        assertFalse(Sharing.mustBeHost(Blocks.LEVER.defaultBlockState()));
        assertFalse(Sharing.mustBeHost(Blocks.TORCH.defaultBlockState()));
    }

    @Test
    void aPieceOnAWallHangsOnTheBlockBesideItsSpace() {
        BlockState lever = Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        assertEquals(Direction.DOWN, Attachment.of(lever.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR)));
        assertEquals(Direction.WEST, Attachment.of(lever.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)));
        assertEquals(Direction.UP, Attachment.of(Blocks.STONE_BUTTON.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.CEILING)));
        assertEquals(Direction.SOUTH, Attachment.of(Blocks.WALL_TORCH.defaultBlockState()));
        assertEquals(Direction.SOUTH, Attachment.of(Blocks.REDSTONE_WALL_TORCH.defaultBlockState()));
        assertEquals(Direction.DOWN, Attachment.of(Blocks.TORCH.defaultBlockState()));
        assertEquals(Direction.DOWN, Attachment.of(Blocks.LANTERN.defaultBlockState()));
        assertEquals(Direction.UP, Attachment.of(Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true)));

        // Moved along its wall a piece still hangs on that wall; moved off it, it hangs on something in the space.
        BlockState onWall = lever.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL);
        assertTrue(new Piece(onWall, 0, 4, -4).isHeldByNeighbour());
        assertEquals(8, new Piece(onWall, 8, 4, -4).depth());
        assertFalse(new Piece(Blocks.TORCH.defaultBlockState(), 4, 8, 4).isHeldByNeighbour());
    }

    @Test
    void torchesHangAboveEachOtherInTheQuartersOfAWall() {
        BlockState torch = Blocks.WALL_TORCH.defaultBlockState();
        var lower = new Piece(torch, 4, -3, 0).outline();
        var upper = new Piece(torch, 4, 3, 0).outline();
        assertFalse(net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(lower, upper, net.minecraft.world.phys.shapes.BooleanOp.AND));
        assertEquals(0, lower.min(Direction.Axis.Y), 1.0E-6);
        assertEquals(1, upper.max(Direction.Axis.Y), 1.0E-6);
    }
}

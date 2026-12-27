package com.thenathe.joinery.cells;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.joinery.cells.Posts.Post;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Which fences, panes and walls join, and what their rails block. Places are in sixteenths: 8 is the middle of a block. */
class FencingTest {
    @BeforeAll
    static void startGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** Posts on open ground, each at its place seen from above. */
    private static final class Ground implements MiniLinks.View {
        private final Map<BlockPos, BlockState> blocks = new HashMap<>();
        private final Map<BlockPos, List<Piece>> spaces = new HashMap<>();
        private final Map<List<Piece>, Cell> cells = new HashMap<>();

        Ground with(Block block, int x, int z) {
            BlockPos pos = new BlockPos(Math.floorDiv(x, 16), 64, Math.floorDiv(z, 16));
            int dx = Math.floorMod(x, 16) - 8;
            int dz = Math.floorMod(z, 16) - 8;
            if (dx == 0 && dz == 0) {
                blocks.put(pos, reachingAllRound(block));
            } else {
                spaces.computeIfAbsent(pos, key -> new ArrayList<>()).add(new Piece(block.defaultBlockState(), dx, 0, dz));
                blocks.put(pos, block(pos).isAir() ? block.defaultBlockState() : block(pos));
            }
            return this;
        }

        @Override
        public Cell cell(BlockPos pos) {
            List<Piece> pieces = spaces.get(pos);
            if (pieces == null) {
                return null;
            }
            Piece host = pieces.getFirst();
            return cells.computeIfAbsent(List.copyOf(pieces), key -> new Cell(host.dx(), host.dy(), host.dz(), key.subList(1, key.size())));
        }

        @Override
        public BlockState block(BlockPos pos) {
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        /** Every rail as "x,z-x,z", its lesser end first, as the spaces at both ends have it. */
        TreeSet<String> rails() {
            TreeSet<String> found = new TreeSet<>();
            for (BlockPos pos : blocks.keySet()) {
                for (Rail rail : Fencing.of(this, pos).rails()) {
                    int x = 16 * pos.getX() + 8 + rail.from().dx();
                    int z = 16 * pos.getZ() + 8 + rail.from().dz();
                    boolean first = rail.dx() > 0 || rail.dx() == 0 && rail.dz() > 0;
                    String here = x + "," + z;
                    String there = (x + rail.dx()) + "," + (z + rail.dz());
                    found.add(first ? here + "-" + there : there + "-" + here);
                }
            }
            return found;
        }
    }

    /** An ordinary fence holds out arms where the game or this mod gave it some. Here that is everywhere. */
    private static BlockState reachingAllRound(Block block) {
        BlockState state = block.defaultBlockState();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            state = block instanceof WallBlock ? state.setValue(WallBlock.PROPERTY_BY_DIRECTION.get(side), WallSide.LOW)
                    : state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), true);
        }
        return state;
    }

    private static Ground fences(int... places) {
        Ground ground = new Ground();
        for (int index = 0; index < places.length; index += 2) {
            ground.with(Blocks.OAK_FENCE, places[index], places[index + 1]);
        }
        return ground;
    }

    private static TreeSet<String> rails(String... rails) {
        return new TreeSet<>(List.of(rails));
    }

    private static boolean contains(VoxelShape shape, double x, double y, double z) {
        return shape.toAabbs().stream().anyMatch(box -> box.inflate(1.0E-6).contains(x, y, z));
    }

    @Test
    void postsThatAreNearJoinStraightOrDiagonally() {
        assertEquals(rails("4,4-12,4"), fences(4, 4, 12, 4).rails());
        assertEquals(rails("4,4-12,12"), fences(4, 4, 12, 12).rails());
        assertEquals(rails("12,4-20,4"), fences(12, 4, 20, 4).rails());
        assertEquals(rails("12,4-20,12"), fences(12, 4, 20, 12).rails());
        assertEquals(rails("12,12-20,20"), fences(12, 12, 20, 20).rails());
        assertEquals(rails("12,20-20,12"), fences(20, 12, 12, 20).rails());
        assertEquals(rails("4,4-20,4"), fences(4, 4, 20, 4).rails());
        assertEquals(rails("4,4-20,12"), fences(4, 4, 20, 12).rails());
        assertEquals(rails("4,4-28,4"), fences(4, 4, 28, 4).rails());
    }

    @Test
    void theCornersFurthestApartInTwoSpacesSideBySideJoin() {
        assertEquals(rails("4,4-28,12"), fences(4, 4, 28, 12).rails());
        assertEquals(rails("4,12-28,4"), fences(4, 12, 28, 4).rails());
        assertEquals(rails("4,4-12,28"), fences(4, 4, 12, 28).rails());
        assertEquals(rails("12,12-28,28"), fences(12, 12, 28, 28).rails());
    }

    @Test
    void ofTwoRailsAsLongThatWouldCrossNeitherIsThere() {
        assertFalse(fences(12, 12, 28, 28, 12, 36, 28, 20).rails().contains("12,12-28,28"));
        assertFalse(fences(12, 12, 28, 28, 12, 36, 28, 20).rails().contains("12,36-28,20"));
    }

    @Test
    void postsThatAreFarOrWouldCutThroughAnotherSpaceDoNot() {
        assertEquals(rails(), fences(12, 4, 36, 4).rails());
        assertEquals(rails(), fences(4, 4, 36, 4).rails());
        assertEquals(rails(), fences(4, 4, 28, 20).rails());
        assertEquals(rails(), fences(4, 4, 28, 28).rails());
        assertEquals(rails(), fences(12, 12, 28, 20).rails());
        assertEquals(rails(), fences(4, 4, 24, 8).rails());
    }

    @Test
    void anOrdinaryFenceJoinsOnEachSideAndOverCorners() {
        assertEquals(rails("12,4-24,8"), fences(12, 4, 24, 8).rails());
        assertEquals(rails("24,8-36,12"), fences(36, 12, 24, 8).rails());
        assertEquals(rails("4,12-8,24"), fences(4, 12, 8, 24).rails());
        assertEquals(rails("8,24-12,36"), fences(12, 36, 8, 24).rails());
        assertEquals(rails("12,12-24,24"), fences(12, 12, 24, 24).rails());
        // A fence beside the diagonal has both of them already.
        assertEquals(rails("8,24-12,12"), fences(12, 12, 24, 24, 8, 24).rails());
    }

    @Test
    void anOrdinaryFenceMeetsTheMiddleOfARow() {
        Ground ground = fences(12, 4, 12, 12, 24, 8);
        assertEquals(rails("12,4-12,12", "8,8-24,8"), ground.rails());
        BlockPos fence = new BlockPos(1, 64, 0);
        // It keeps its own arm, which the space with the row carries on.
        assertEquals(List.of(), Fencing.of(ground, fence).rails());
        assertTrue(contains(Fencing.of(ground, new BlockPos(0, 64, 0)).shape(true), 0.95, 1.4, 0.5));
    }

    @Test
    void nothingRunsAcrossASquareOrACorner() {
        assertEquals(rails("4,4-12,4", "4,4-4,12", "12,4-12,12", "4,12-12,12"), fences(4, 4, 12, 4, 4, 12, 12, 12).rails());
        assertEquals(rails("4,4-12,4", "12,4-12,12"), fences(4, 4, 12, 4, 12, 12).rails());
        // Also where the square lies over the corner of four blocks, and where a long rail would close a zigzag.
        assertEquals(4, fences(12, 12, 20, 12, 12, 20, 20, 20).rails().size());
        assertEquals(rails("4,4-12,12", "12,12-20,4", "20,4-28,12"), fences(4, 4, 12, 12, 20, 4, 28, 12).rails());
    }

    @Test
    void aRunTurnsACornerWithOneDiagonal() {
        assertEquals(rails("4,4-12,4", "12,4-20,4", "20,4-28,12", "28,12-28,20", "28,20-28,28"),
                fences(4, 4, 12, 4, 20, 4, 28, 12, 28, 20, 28, 28).rails());
    }

    @Test
    void kindsJoinAsInTheGameAndDoNotStandInEachOthersWay() {
        Ground ground = new Ground().with(Blocks.OAK_FENCE, 4, 4).with(Blocks.OAK_FENCE, 12, 12)
                .with(Blocks.NETHER_BRICK_FENCE, 20, 20).with(Blocks.COBBLESTONE_WALL, 12, 4);
        assertEquals(rails("4,4-12,12"), ground.rails());
        assertEquals(rails("4,4-12,12"), new Ground().with(Blocks.GLASS_PANE, 4, 4).with(Blocks.IRON_BARS, 12, 12).rails());
        assertEquals(rails("4,4-12,12"), new Ground().with(Blocks.BRICK_WALL, 4, 4).with(Blocks.COBBLESTONE_WALL, 12, 12).rails());
    }

    @Test
    void postsAtDifferentHeightsDoNotJoin() {
        Ground ground = fences(4, 4);
        ground.spaces.get(new BlockPos(0, 64, 0)).add(new Piece(Blocks.OAK_FENCE.defaultBlockState(), 4, 8, 4));
        assertEquals(rails(), ground.rails());
    }

    /** However posts are strewn about, both ends agree, no order matters, no rails cross, and nothing near is left out for no reason. */
    @Test
    void theRuleIsTheSameFromBothEndsAndLeavesNothingLoose() {
        Random random = new Random(26);
        for (int round = 0; round < 400; round++) {
            Ground ground = new Ground();
            for (int blockX = 0; blockX < 4; blockX++) {
                for (int blockZ = 0; blockZ < 4; blockZ++) {
                    int what = random.nextInt(6);
                    if (what == 0) {
                        ground.with(Blocks.OAK_FENCE, 16 * blockX + 8, 16 * blockZ + 8);
                    } else if (what < 5) {
                        for (int quarter = 0; quarter < 4; quarter++) {
                            if (random.nextInt(3) == 0) {
                                ground.with(Blocks.OAK_FENCE, 16 * blockX + 4 + 8 * (quarter & 1), 16 * blockZ + 4 + 8 * (quarter >> 1));
                            }
                        }
                    }
                }
            }
            List<Post> all = ground.blocks.keySet().stream().flatMap(pos -> Posts.standingIn(ground, pos).stream()).toList();
            List<int[]> joined = new ArrayList<>();
            for (int one = 0; one < all.size(); one++) {
                for (int other = one + 1; other < all.size(); other++) {
                    Post first = all.get(one);
                    Post second = all.get(other);
                    List<Post> shuffled = new ArrayList<>(Posts.near(ground, second.pos()));
                    Collections.shuffle(shuffled, random);
                    boolean join = Posts.areJoined(first, second, Posts.near(ground, first.pos()));
                    assertEquals(join, Posts.areJoined(second, first, shuffled), () -> first + " and " + second);
                    if (join) {
                        joined.add(new int[] {one, other});
                    }
                }
            }
            for (int[] rail : joined) {
                for (int[] other : joined) {
                    assertFalse(cross(all.get(rail[0]), all.get(rail[1]), all.get(other[0]), all.get(other[1])), () -> ground.rails().toString());
                }
            }
            int[] group = new int[all.size()];
            java.util.Arrays.setAll(group, index -> index);
            for (int[] rail : joined) {
                int from = group[rail[0]];
                int to = group[rail[1]];
                java.util.Arrays.setAll(group, index -> group[index] == from ? to : group[index]);
            }
            for (int one = 0; one < all.size(); one++) {
                for (int other = 0; other < all.size(); other++) {
                    Post first = all.get(one);
                    Post second = all.get(other);
                    // Two posts that would join on their own only stay apart where a rail between others would cross theirs.
                    boolean barred = all.stream().anyMatch(from -> all.stream().anyMatch(
                            to -> Posts.cross(first, second, from, to) && Posts.areJoined(from, to, List.of(from, to))));
                    if (Posts.areJoined(first, second, List.of(first, second)) && !barred) {
                        assertEquals(group[one], group[other], () -> first + " and " + second + " hang loose in " + ground.rails());
                    }
                }
            }
        }
    }

    /** Whether two rails cross anywhere but at a post. */
    private static boolean cross(Post a, Post b, Post c, Post d) {
        return turn(a, b, c) * turn(a, b, d) < 0 && turn(c, d, a) * turn(c, d, b) < 0;
    }

    private static int turn(Post a, Post b, Post c) {
        return Integer.signum((b.x() - a.x()) * (c.z() - a.z()) - (b.z() - a.z()) * (c.x() - a.x()));
    }

    @Test
    void aDiagonalBlocksTheWayAndStaysInItsSpace() {
        for (Block block : List.of(Blocks.OAK_FENCE, Blocks.GLASS_PANE, Blocks.COBBLESTONE_WALL)) {
            double high = block == Blocks.GLASS_PANE ? 0.9 : 1.4;
            for (int[] posts : new int[][] {{4, 4, 12, 12}, {12, 4, 4, 12}, {12, 4, 20, 12}, {12, 12, 20, 20}, {20, 12, 12, 20}, {4, 4, 20, 12},
                    {4, 12, 12, 28}, {24, 8, 12, 12}, {24, 24, 12, 12}, {4, 4, 20, 4}}) {
                Ground ground = new Ground().with(block, posts[0], posts[1]).with(block, posts[2], posts[3]);
                for (int step = 0; step <= 40; step++) {
                    double x = (posts[0] + step / 40.0 * (posts[2] - posts[0])) / 16;
                    double z = (posts[1] + step / 40.0 * (posts[3] - posts[1])) / 16;
                    if (x == 1 && z == 1) {
                        // The point where four spaces touch counts as part of only one of them.
                        continue;
                    }
                    BlockPos pos = BlockPos.containing(x, 64, z);
                    VoxelShape shape = Fencing.of(ground, pos).shape(true);
                    assertTrue(contains(shape, x - pos.getX(), high, z - pos.getZ()), () -> block + " open between " + List.of(posts[0], posts[1], posts[2], posts[3]));
                    assertTrue(shape.toAabbs().size() <= 24, () -> "too many boxes: " + shape.toAabbs().size());
                    var bounds = shape.bounds();
                    assertTrue(bounds.minX >= 0 && bounds.maxX <= 1 && bounds.minZ >= 0 && bounds.maxZ <= 1, bounds::toString);
                }
            }
        }
    }

    @Test
    void anOrdinaryFenceSwapsTheArmThatWouldMissForTheRail() {
        Ground ground = fences(24, 8, 12, 12);
        Fencing fencing = Fencing.of(ground, new BlockPos(1, 64, 0));
        assertFalse(fencing.middle().getValue(PipeBlock.WEST));
        assertTrue(fencing.middle().getValue(PipeBlock.EAST));
        assertEquals(1, fencing.rails().size());
    }

    @Test
    void aWallWithADiagonalKeepsItsPostAndOneThatRunsStraightOnDoesNot() {
        Block wall = Blocks.COBBLESTONE_WALL;
        BlockPos pos = new BlockPos(0, 64, 0);
        Piece turning = new Piece(wall.defaultBlockState(), 4, 0, -4);
        assertEquals(java.util.Set.of(turning), Fencing.of(new Ground().with(wall, 4, 4).with(wall, 12, 4).with(wall, 20, 4), pos).hidden());
        Fencing diagonal = Fencing.of(new Ground().with(wall, 4, 4).with(wall, 12, 4).with(wall, 20, 12), pos);
        assertEquals(java.util.Set.of(), diagonal.hidden());
        assertEquals(turning, diagonal.shown(turning));
        // An ordinary wall that ran straight on needs its post once one of its arms is at an angle.
        BlockState straight = reachingAllRound(wall).setValue(WallBlock.UP, false);
        Ground ground = new Ground().with(wall, 12, 12);
        ground.blocks.put(pos.east(), straight);
        BlockState look = Fencing.of(ground, pos.east()).middle();
        assertTrue(look.getValue(WallBlock.UP));
        assertEquals(WallSide.NONE, look.getValue(WallBlock.WEST));
        assertEquals(WallSide.LOW, look.getValue(WallBlock.EAST));
    }

    @Test
    void ordinaryFencesAmongThemselvesAreLeftToTheGame() {
        Ground ground = fences(8, 8, 24, 8, 24, 24);
        assertEquals(rails(), ground.rails());
        assertNull(Fencing.of(ground, new BlockPos(1, 64, 0)).middle());
    }

    @Test
    void whatWasWorkedOutIsForgottenWhenANeighbourOverTheCornerChanges() {
        Ground ground = fences(12, 12);
        BlockPos pos = new BlockPos(0, 64, 0);
        BlockState host = ground.block(pos);
        Railed railed = Railed.of(ground, pos, host, ground.cell(pos).pieces(host));
        assertTrue(railed.isCurrent(ground, pos, host, Railed.UNCOUNTED));
        ground.with(Blocks.OAK_FENCE, 24, 24);
        assertFalse(railed.isCurrent(ground, pos, host, Railed.UNCOUNTED));
    }
}

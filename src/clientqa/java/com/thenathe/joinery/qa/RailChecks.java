package com.thenathe.joinery.qa;

import com.mojang.blaze3d.platform.InputConstants;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.QaSpaces;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Fences, panes and walls in the quarters of spaces and in the middle of their own, in every way they can stand to each
 * other: which of them join, and whether the rails block the way. The scenario "rails" runs only these.
 */
final class RailChecks {
    /** How far apart the arrangements are built, in blocks. Each takes three by three. */
    private static final int PITCH = 7;
    private static final BlockPos START = new BlockPos(600, -60, 40);
    /** The arrangements in one row; the next ones start another. */
    private static final int PER_ROW = 5;
    private static final int ROWS_PER_KIND = 4;

    /**
     * Posts around the north-west corner of an area, and which of them join.
     *
     * @param posts places in sixteenths from that corner: 8 is the middle of a block, 4 and 12 are quarters
     * @param rails pairs of posts by their number; every other pair has to stay apart
     */
    private record Arrangement(String name, List<int[]> posts, List<int[]> rails) {}

    private static final List<Arrangement> ARRANGEMENTS = List.of(
            arrangement("straight-in-one-space", "4,4 12,4", "0-1"),
            arrangement("diagonal-in-one-space", "4,4 12,12", "0-1"),
            arrangement("over-a-border-in-one-row", "12,4 20,4", "0-1"),
            arrangement("over-a-border-to-another-row", "12,4 20,12", "0-1"),
            arrangement("over-the-corner-of-four-blocks", "12,12 20,20", "0-1"),
            arrangement("a-block-apart", "4,4 20,4", "0-1"),
            arrangement("a-block-apart-in-another-row", "4,4 20,12", "0-1"),
            arrangement("middle-with-one-on-each-side", "24,24 12,20 28,12 36,28 20,36", "0-1 0-2 0-3 0-4"),
            arrangement("middle-in-the-next-block-but-one-corner", "12,12 24,24", "0-1"),
            arrangement("middle-between-two", "24,24 12,28 36,28", "0-1 0-2"),
            arrangement("middle-beside-a-row", "24,24 12,20 12,28", "1-2"),
            arrangement("four-in-a-square", "4,4 12,4 4,12 12,12", "0-1 0-2 1-3 2-3"),
            arrangement("a-run-that-turns", "4,4 12,4 20,4 28,12 28,20 28,28", "0-1 1-2 2-3 3-4 4-5"),
            arrangement("zigzag", "4,4 12,12 20,4 28,12", "0-1 1-2 2-3"),
            arrangement("a-row-in-one-direction", "4,4 12,4 20,4 28,4", "0-1 1-2 2-3"),
            arrangement("a-block-and-a-half-apart", "4,4 28,4", "0-1"),
            arrangement("opposite-corners-of-two-blocks", "4,4 28,12", "0-1"),
            arrangement("the-far-corners-over-a-corner", "12,12 28,28", "0-1"),
            arrangement("too-far-apart", "4,4 36,4 8,40", ""));

    private static final Map<String, Block> KINDS = new LinkedHashMap<>();

    static {
        KINDS.put("fence", Blocks.OAK_FENCE);
        KINDS.put("pane", Blocks.GLASS_PANE);
        KINDS.put("bars", Blocks.IRON_BARS);
        KINDS.put("wall", Blocks.COBBLESTONE_WALL);
    }

    private final JoineryQa qa;

    RailChecks(JoineryQa qa) {
        this.qa = qa;
    }

    private static Arrangement arrangement(String name, String posts, String rails) {
        return new Arrangement(name, numbers(posts, ","), numbers(rails, "-"));
    }

    private static List<int[]> numbers(String pairs, String between) {
        List<int[]> read = new ArrayList<>();
        for (String pair : pairs.split(" ")) {
            if (!pair.isEmpty()) {
                String[] parts = pair.split(between);
                read.add(new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1])});
            }
        }
        return read;
    }

    void run() {
        qa.give("minecraft:air", 1);
        qa.context.getInput().pressKey(InputConstants.KEY_F1);
        int kindRow = 0;
        for (var kind : KINDS.entrySet()) {
            for (int index = 0; index < ARRANGEMENTS.size(); index++) {
                Arrangement arrangement = ARRANGEMENTS.get(index);
                BlockPos corner = START.offset(PITCH * (index % PER_ROW), 0, PITCH * (index / PER_ROW + ROWS_PER_KIND * kindRow));
                lookAt(corner, () -> build(corner, arrangement.posts(), post -> kind.getValue()));
                check(kind.getKey(), arrangement, corner);
                qa.picture("rails-" + kind.getKey() + "-" + arrangement.name());
            }
            kindRow++;
        }
        kindsThatMeet();
        panesTwoHigh();
        fromBelowTheTop();
        nobodyGetsThrough();
        wallsUnderABlock();
        onlyObserversAreBumpedInto();
        qa.context.getInput().pressKey(InputConstants.KEY_F1);
    }

    /** A player who walks and jumps against a diagonal stays on his side of it. */
    private void nobodyGetsThrough() {
        BlockPos corner = START.offset(-2 * PITCH, 0, 0);
        List<int[]> across = numbers("-4,-4 4,4 12,12 20,20 28,28 36,36 44,44 52,52", ",");
        List<int[]> alongMiddles = numbers("-8,24 4,28 20,20 36,28 52,20 60,28", ",");
        qa.stand(corner.getX() + 1.5, -60, corner.getZ() - 1.5, 0, 0);
        build(corner, across, post -> Blocks.OAK_FENCE);
        qa.context.waitTicks(6);
        for (double x : new double[] {1.2, 1.5, 1.75}) {
            double reached = walkSouth(corner.getX() + x, corner.getZ() - 1.5, true) - corner.getZ();
            qa.check("nobody gets through a diagonal fence at " + x, reached > -1 && reached < x + 0.3, reached);
        }
        BlockPos second = corner.offset(0, 0, PITCH);
        qa.stand(second.getX() + 1.5, -60, second.getZ() - 1.5, 0, 0);
        build(second, alongMiddles, post -> Blocks.OAK_FENCE);
        qa.context.waitTicks(6);
        for (double x : new double[] {0.8, 1.3, 1.8, 2.7}) {
            double reached = walkSouth(second.getX() + x, second.getZ() - 1.5, true) - second.getZ();
            qa.check("nor through a fence that sways at " + x, reached > -1 && reached < 1.6, reached);
        }
        qa.stand(second.getX() + 1.5, -59, second.getZ() + 4.2, 180, 30);
        qa.picture("rails-fence-that-sways");
    }

    /** Walks south for two seconds, jumping all the way if asked, and tells how far that led. */
    private double walkSouth(double x, double z, boolean jumping) {
        qa.stand(x, -60, z, 0, 0);
        qa.context.getInput().holdKey(options -> options.keyUp);
        if (jumping) {
            qa.context.getInput().holdKey(options -> options.keyJump);
        }
        qa.context.waitTicks(40);
        if (jumping) {
            qa.context.getInput().releaseKey(options -> options.keyJump);
        }
        qa.context.getInput().releaseKey(options -> options.keyUp);
        qa.context.waitTicks(10);
        return qa.context.computeOnClient(client -> client.player.getZ());
    }

    /** The rail between two walls under blocks reaches up to them, at an angle as well. */
    private void wallsUnderABlock() {
        BlockPos corner = START.offset(-PITCH, 0, 2 * PITCH);
        lookAt(corner, () -> build(corner, numbers("12,4 20,12 24,24", ","), post -> Blocks.COBBLESTONE_WALL));
        check("wall", new Arrangement("a turn into an ordinary wall", numbers("12,4 20,12 24,24", ","), numbers("0-1 1-2", "-")), corner);
        qa.command("fill %d -59 %d %d -59 %d glass".formatted(corner.getX(), corner.getZ(), corner.getX() + 1, corner.getZ() + 1));
        qa.context.waitTicks(12);
        boolean raised = qa.context.computeOnClient(client -> isSolid(client.level, corner, new int[] {12, 4}, new int[] {20, 12}, 0.45, 0.97, false)
                && isSolid(client.level, corner, new int[] {20, 12}, new int[] {24, 24}, 0.55, 0.97, false));
        qa.check("diagonal walls under a block reach up to it", raised, "");
        qa.stand(corner.getX() + 2.8, -60, corner.getZ() - 1, 0, 0);
        qa.look(corner.getX() + 1.2, -59.4, corner.getZ() + 0.7);
        qa.picture("rails-wall-under-glass");
    }

    /** Small repeaters, comparators and dust are walked through; the small observer stands in the way. */
    private void onlyObserversAreBumpedInto() {
        BlockPos space = START.offset(-3 * PITCH, 0, 0);
        QaSpaces.Quarter west = new QaSpaces.Quarter(2 * space.getX(), 2 * space.getZ());
        QaSpaces.Quarter east = new QaSpaces.Quarter(2 * space.getX() + 1, 2 * space.getZ());
        qa.stand(space.getX() + 0.5, -60, space.getZ() - 1.5, 0, 0);
        qa.command("fill %d -60 %d %d -60 %d stone".formatted(space.getX(), space.getZ() + 1, space.getX(), space.getZ() + 1));
        qa.game.getServer().runOnServer(server -> QaSpaces.build(server.overworld(), space, List.of(
                QaSpaces.small(Blocks.REPEATER.defaultBlockState(), west), QaSpaces.small(Blocks.COMPARATOR.defaultBlockState(), east),
                QaSpaces.wallDust(false, true), QaSpaces.on(new Piece(Blocks.REPEATER.defaultBlockState(), 4, 4, 0), Direction.SOUTH))));
        double wall = walkSouth(space.getX() + 0.5, space.getZ() - 1.5, false) - space.getZ();
        qa.check("small redstone on a wall is walked into up to the wall itself", Math.abs(wall - 0.7) < 0.01, wall);
        qa.stand(space.getX() + 0.5, -60, space.getZ() + 0.5, 0, 0);
        double height = qa.context.computeOnClient(client -> client.player.getY());
        qa.check("and small redstone on the floor isn't stood on", height == -60, height);
        boolean inTheWay = qa.game.getServer().computeOnServer(server ->
                !server.overworld().getBlockState(space).getCollisionShape(server.overworld(), space).isEmpty());
        boolean aimedAt = qa.context.computeOnClient(client -> !client.level.getBlockState(space).getShape(client.level, space).isEmpty());
        qa.check("it has no collision on the server but can be aimed at", !inTheWay && aimedAt, inTheWay + " " + aimedAt);
        qa.game.getServer().runOnServer(server -> QaSpaces.build(server.overworld(), space, List.of(
                QaSpaces.small(Blocks.REPEATER.defaultBlockState(), west), QaSpaces.small(Blocks.OBSERVER.defaultBlockState(), east))));
        // Half a block high, it is stepped onto from the side as a slab is. Beside it the player drops through the repeater.
        double onObserver = heightAfterFalling(space.getX() + 0.9, space.getZ() + 0.2);
        double onRepeater = heightAfterFalling(space.getX() + 0.15, space.getZ() + 0.2);
        qa.check("a small observer is stood on and the small repeater beside it isn't", onObserver == -59.5 && onRepeater == -60, onObserver + " " + onRepeater);
    }

    private double heightAfterFalling(double x, double z) {
        qa.command("tp @a %s -58.9 %s 0 0".formatted(x, z));
        qa.context.waitTicks(15);
        return qa.context.computeOnClient(client -> client.player.getY());
    }

    /** Any wood joins any wood, and nether brick joins neither wood nor stands in its way. */
    private void kindsThatMeet() {
        BlockPos corner = START.offset(-PITCH, 0, 0);
        List<int[]> posts = numbers("4,4 12,12 20,20 28,12", ",");
        List<Block> blocks = List.of(Blocks.OAK_FENCE, Blocks.CHERRY_FENCE, Blocks.NETHER_BRICK_FENCE, Blocks.BIRCH_FENCE);
        lookAt(corner, () -> build(corner, posts, blocks::get));
        check("mixed", new Arrangement("kinds", posts, numbers("0-1 1-3", "-")), corner);
        qa.picture("rails-mixed-kinds");
    }

    /** Panes in quarters with the same above them, for packs that join the textures of panes that touch. */
    private void panesTwoHigh() {
        BlockPos corner = START.offset(-PITCH, 0, PITCH);
        List<int[]> posts = numbers("4,4 12,4 20,4 28,12 28,20 24,40", ",");
        lookAt(corner, () -> {
            build(corner, posts, post -> Blocks.GLASS_PANE);
            build(corner.above(), posts, post -> Blocks.GLASS_PANE);
        });
        qa.stand(corner.getX() + 0.2, -60, corner.getZ() + 2.6, 0, 0);
        qa.look(corner.getX() + 1.2, -59.2, corner.getZ() + 0.5);
        qa.picture("close-pane-two-high");
        qa.stand(corner.getX() + 3.4, -60, corner.getZ() - 1.2, 0, 0);
        qa.look(corner.getX() + 1.4, -59.2, corner.getZ() + 1);
        qa.picture("close-pane-two-high-from-behind");
    }

    /** The same rails close up and from the side, where an open end or a missing corner would show. */
    private void fromBelowTheTop() {
        int kindRow = 0;
        for (String kind : KINDS.keySet()) {
            closeUp(kind, kindRow, "diagonal-in-one-space", 0.5, 0.5);
            closeUp(kind, kindRow, "middle-between-two", 1.5, 1.6);
            closeUp(kind, kindRow, "middle-in-the-next-block-but-one-corner", 1.1, 1.1);
            closeUp(kind, kindRow, "a-run-that-turns", 1.5, 0.6);
            kindRow++;
        }
    }

    private void closeUp(String kind, int kindRow, String name, double x, double z) {
        int index = ARRANGEMENTS.stream().map(Arrangement::name).toList().indexOf(name);
        double left = START.getX() + PITCH * (index % PER_ROW) + x;
        double top = START.getZ() + PITCH * (index / PER_ROW + ROWS_PER_KIND * kindRow) + z;
        qa.stand(left + 0.9, -60, top + 1.3, 0, 0);
        qa.look(left, -59.3, top);
        qa.picture("close-" + kind + "-" + name);
        qa.stand(left - 1, -60, top - 1.4, 0, 0);
        qa.look(left, -59.3, top);
        qa.picture("close-" + kind + "-" + name + "-from-behind");
    }

    private void lookAt(BlockPos corner, Runnable build) {
        qa.stand(corner.getX() + 1.5, -59, corner.getZ() + 3.6, 180, 40);
        build.run();
        qa.look(corner.getX() + 1.2, -59.6, corner.getZ() + 1.2);
        qa.context.waitTicks(12);
    }

    private void build(BlockPos corner, List<int[]> posts, Function<Integer, Block> kinds) {
        Map<BlockPos, List<Piece>> spaces = new LinkedHashMap<>();
        List<Runnable> middles = new ArrayList<>();
        for (int index = 0; index < posts.size(); index++) {
            int[] post = posts.get(index);
            Block block = kinds.apply(index);
            BlockPos space = corner.offset(post[0] >> 4, 0, post[1] >> 4);
            int dx = (post[0] & 15) - 8;
            int dz = (post[1] & 15) - 8;
            if (dx == 0 && dz == 0) {
                String name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString();
                middles.add(() -> qa.command("setblock " + space.getX() + " " + space.getY() + " " + space.getZ() + " " + name));
            } else {
                spaces.computeIfAbsent(space, key -> new ArrayList<>()).add(new Piece(block.defaultBlockState(), dx, 0, dz));
            }
        }
        middles.forEach(Runnable::run);
        qa.game.getServer().runOnServer(server -> spaces.forEach((space, pieces) -> QaSpaces.build(server.overworld(), space, pieces)));
    }

    private void check(String kind, Arrangement arrangement, BlockPos corner) {
        List<String> onServer = qa.game.getServer().computeOnServer(server -> faults(kind, server.overworld(), arrangement, corner));
        qa.check(kind + ": " + arrangement.name(), onServer.isEmpty(), onServer);
        List<String> onClient = qa.context.computeOnClient(client -> faults(kind, client.level, arrangement, corner));
        qa.check(kind + ": " + arrangement.name() + ", as the player's own game has it", onClient.isEmpty(), onClient);
    }

    private static List<String> faults(String kind, BlockGetter level, Arrangement arrangement, BlockPos corner) {
        List<String> faults = new ArrayList<>();
        for (int from = 0; from < arrangement.posts().size(); from++) {
            for (int to = from + 1; to < arrangement.posts().size(); to++) {
                int first = from;
                int second = to;
                boolean wanted = arrangement.rails().stream().anyMatch(rail -> rail[0] == first && rail[1] == second);
                int[] one = arrangement.posts().get(from);
                int[] other = arrangement.posts().get(to);
                if (wanted) {
                    // Fences and walls can't be jumped; panes and bars are only as high as a block.
                    double high = kind.equals("pane") || kind.equals("bars") ? 0.9 : 1.4;
                    for (int step = 0; step <= 20; step++) {
                        if (!isSolid(level, corner, one, other, step / 20.0, high, true) || !isSolid(level, corner, one, other, step / 20.0, 0.8, false)) {
                            faults.add(from + "-" + to + " is open at " + step + "/20");
                            break;
                        }
                    }
                } else if (isInTheOpen(kind, arrangement, one, other) && isSolid(level, corner, one, other, 0.499, 0.8, true)) {
                    faults.add(from + "-" + to + " is closed");
                }
            }
        }
        return faults;
    }

    /** Whether no other post or rail is half way between two posts. The posts of walls fill their quarters, so there is no telling. */
    private static boolean isInTheOpen(String kind, Arrangement arrangement, int[] one, int[] other) {
        // The straight arm of an ordinary fence to a row passes close by the way to either post of the row.
        boolean fromMiddle = (one[0] & 15) == 8 && (one[1] & 15) == 8;
        return !fromMiddle && !kind.equals("wall") && arrangement.posts().stream().noneMatch(post -> isHalfWay(post[0], post[1], one, other))
                && arrangement.rails().stream().map(rail -> List.of(arrangement.posts().get(rail[0]), arrangement.posts().get(rail[1])))
                .noneMatch(rail -> isHalfWay((rail.get(0)[0] + rail.get(1)[0]) / 2, (rail.get(0)[1] + rail.get(1)[1]) / 2, one, other));
    }

    private static boolean isHalfWay(int x, int z, int[] one, int[] other) {
        return Math.abs(2 * x - one[0] - other[0]) < 6 && Math.abs(2 * z - one[1] - other[1]) < 6;
    }

    /** Whether there is something on the straight line between two posts, a part of the way along it. */
    private static boolean isSolid(BlockGetter level, BlockPos corner, int[] one, int[] other, double part, double y, boolean collision) {
        Vec3 point = new Vec3(corner.getX() + (one[0] + part * (other[0] - one[0])) / 16, corner.getY(),
                corner.getZ() + (one[1] + part * (other[1] - one[1])) / 16);
        BlockPos space = BlockPos.containing(point.x, point.y, point.z);
        var state = level.getBlockState(space);
        var shape = collision ? state.getCollisionShape(level, space) : state.getShape(level, space);
        Vec3 within = new Vec3(point.x - space.getX(), y, point.z - space.getZ());
        return shape.toAabbs().stream().anyMatch(box -> box.contains(within));
    }
}

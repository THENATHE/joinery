package com.thenathe.joinery.cells;

import com.thenathe.joinery.shapes.Shapes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Redstone of Joinery's own: dust, repeaters and comparators in one quarter of the floor, a wall or the ceiling of a
 * block space, observers in an eighth of one, and full-size dust that lies on a wall or shares its space with such dust. They are the game's own
 * blocks, kept as pieces and drawn at their size and turned with their surface; what they do is worked out by
 * {@link MiniRedstone}.
 */
public final class Mini {
    /** Half steps of strength: a line loses one for every quarter of a block, so it reaches fifteen blocks. */
    public static final int MOST = 30;

    /** The shapes of small pieces by where they lie. There are only so many, and a line asks for its own each time it switches. */
    private static final Map<Form, VoxelShape> SHAPES = new ConcurrentHashMap<>();

    private record Form(boolean observer, int dx, int dy, int dz, Direction heldFrom) {}

    private static Block port;

    private Mini() {}

    static void register() {
        Identifier id = Shapes.id("redstone_port");
        port = Registry.register(BuiltInRegistries.BLOCK, id, new PortBlock(BlockBehaviour.Properties.of()
                .noCollision().forceSolidOff().noOcclusion().instabreak().noLootTable().pushReaction(PushReaction.IMMOVEABLE)
                .lightLevel(state -> state.getValue(PortBlock.LIGHT))
                .setId(ResourceKey.create(Registries.BLOCK, id))));
    }

    /** The block the world holds where a space has quarter-size redstone in it. */
    public static Block port() {
        return port;
    }

    public static boolean isPort(BlockState state) {
        return state.getBlock() instanceof PortBlock;
    }

    /** True for a block that goes into a quarter at half size when the player asks for small redstone. */
    public static boolean canBeMini(BlockState state) {
        Block block = state.getBlock();
        return block instanceof RedstoneWireBlock || block instanceof RepeaterBlock || block instanceof ComparatorBlock
                || block instanceof ObserverBlock;
    }

    public static boolean is(Piece piece) {
        return (piece.on() != null || piece.dx() != 0 && piece.dz() != 0) && canBeMini(piece.state());
    }

    public static boolean isWire(Piece piece) {
        return is(piece) && piece.state().getBlock() instanceof RedstoneWireBlock;
    }

    public static boolean isRepeater(Piece piece) {
        return is(piece) && piece.state().getBlock() instanceof RepeaterBlock;
    }

    public static boolean isComparator(Piece piece) {
        return is(piece) && piece.state().getBlock() instanceof ComparatorBlock;
    }

    /** An observer at half size. It is a small block in one eighth of the space and lies on nothing. */
    public static boolean isObserver(Piece piece) {
        return is(piece) && piece.state().getBlock() instanceof ObserverBlock;
    }

    public static boolean isDiode(Piece piece) {
        return isRepeater(piece) || isComparator(piece);
    }

    public static boolean hasAny(List<Piece> pieces) {
        return pieces.stream().anyMatch(Mini::is);
    }

    /** True for full-size dust that takes the whole of its surface. */
    public static boolean isWhole(Piece piece) {
        return is(piece) && Spot.of(BlockPos.ZERO, piece).isWhole();
    }

    /** A quarter of its surface, or most of it for full-size dust, one sixteenth high. */
    static VoxelShape shape(Piece piece) {
        return SHAPES.computeIfAbsent(new Form(isObserver(piece), piece.dx(), piece.dy(), piece.dz(), piece.heldFrom()), form -> measure(piece));
    }

    private static VoxelShape measure(Piece piece) {
        if (isObserver(piece)) {
            return Block.box(4 + piece.dx(), piece.dy(), 4 + piece.dz(), 12 + piece.dx(), 8 + piece.dy(), 12 + piece.dz());
        }
        return shape(piece, isWhole(piece) ? 6 : 4);
    }

    /** What a piece takes up when others are fitted in beside it: on a wall the rim is left to what lies along it. */
    static VoxelShape core(Piece piece) {
        return piece.on() == null || isObserver(piece) ? shape(piece) : shape(piece, isWhole(piece) ? 5 : 3);
    }

    private static VoxelShape shape(Piece piece, int half) {
        Spot spot = Spot.of(BlockPos.ZERO, piece);
        int[] least = new int[3];
        int[] most = new int[3];
        for (Direction.Axis axis : Direction.Axis.VALUES) {
            int middle = spot.middle(axis, BlockPos.ZERO);
            boolean across = axis == spot.on().getAxis();
            boolean fromTop = across && spot.on().getAxisDirection() == Direction.AxisDirection.POSITIVE;
            least[axis.ordinal()] = across ? middle - (fromTop ? 1 : 0) : middle - half;
            most[axis.ordinal()] = across ? middle + (fromTop ? 0 : 1) : middle + half;
        }
        return Block.box(least[0], least[1], least[2], most[0], most[1], most[2]);
    }

    /** The redstone power of a line, as the rest of the game counts it. */
    public static int power(Piece wire) {
        return (wire.data() + 1) / 2;
    }

    /** The same line at another strength, in half steps. */
    static Piece wire(Piece wire, int strength) {
        return wire.withData(strength).withState(wire.state().setValue(RedstoneWireBlock.POWER, (strength + 1) / 2));
    }

    /** What a piece looks like while redstone in shared spaces rests: dark, whatever it goes on with afterwards. */
    public static Piece atRest(Piece piece) {
        if (!is(piece)) {
            return piece;
        }
        return isWire(piece) ? wire(piece, 0) : piece.withData(0).withState(piece.state().setValue(BlockStateProperties.POWERED, false));
    }

    /** The side a repeater, comparator or observer gives its signal to. */
    public static Direction output(Piece diode) {
        if (isObserver(diode)) {
            return diode.state().getValue(BlockStateProperties.FACING).getOpposite();
        }
        return Faces.toWorld(diode.heldFrom(), diode.state().getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());
    }

    public static int outputPower(Piece diode) {
        if (isComparator(diode)) {
            return diode.data();
        }
        return diode.state().getValue(BlockStateProperties.POWERED) ? 15 : 0;
    }

    /**
     * The pieces of a space with the port among them exactly when there is quarter-size redstone: it is added with
     * the first such piece and goes with the last. The port is as bright as the brightest piece beside it. Mods that
     * work out light themselves only ask the block in the world, which is the port, so a lantern in the space gives
     * its light through it.
     */
    static List<Piece> withPort(List<Piece> given) {
        List<Piece> pieces = withDustThatFits(given);
        Piece present = pieces.stream().filter(piece -> isPort(piece.state())).findFirst().orElse(null);
        if (!hasAny(pieces)) {
            return present == null ? pieces : pieces.stream().filter(piece -> piece != present).toList();
        }
        int light = pieces.stream().filter(piece -> piece != present).mapToInt(piece -> piece.state().getLightEmission()).max().orElse(0);
        Piece wanted = new Piece(port.defaultBlockState().setValue(PortBlock.LIGHT, light), 0, 0, 0);
        if (wanted.equals(present)) {
            return pieces;
        }
        List<Piece> changed = new ArrayList<>(pieces);
        if (present == null) {
            changed.add(wanted);
        } else {
            changed.set(changed.indexOf(present), wanted);
        }
        return changed;
    }

    /**
     * Full-size dust on the floor belongs to the game, which only knows it as the block in the world. Where a space
     * needs that place for the port, the dust goes over to Joinery's wiring, and back once it is alone again.
     */
    private static List<Piece> withDustThatFits(List<Piece> pieces) {
        if (pieces.stream().noneMatch(piece -> isDustOnFloor(piece))) {
            return pieces;
        }
        boolean alone = pieces.stream().allMatch(piece -> !is(piece) || isDustOnFloor(piece));
        return pieces.stream().map(piece -> !isDustOnFloor(piece) || (piece.on() == null) == alone ? piece
                : new Piece(piece.state().getBlock().defaultBlockState(), 0, piece.dy(), 0, 0, alone ? null : Direction.DOWN)).toList();
    }

    private static boolean isDustOnFloor(Piece piece) {
        return piece.state().getBlock() instanceof RedstoneWireBlock && piece.dx() == 0 && piece.dz() == 0
                && piece.heldFrom() == Direction.DOWN;
    }
}

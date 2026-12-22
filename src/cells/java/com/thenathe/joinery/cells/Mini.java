package com.thenathe.joinery.cells;

import com.thenathe.joinery.shapes.Shapes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Quarter-size redstone: dust, repeaters and comparators standing in one quarter of a block space. They are the
 * game's own blocks, kept as pieces and drawn at half size; what they do is worked out by {@link MiniRedstone}.
 */
public final class Mini {
    /** Half steps of strength: a line loses one for every quarter of a block, so it reaches fifteen blocks. */
    public static final int MOST = 30;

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
        return block instanceof RedstoneWireBlock || block instanceof RepeaterBlock || block instanceof ComparatorBlock;
    }

    public static boolean is(Piece piece) {
        return piece.dx() != 0 && piece.dz() != 0 && canBeMini(piece.state());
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

    public static boolean isDiode(Piece piece) {
        return isRepeater(piece) || isComparator(piece);
    }

    public static boolean hasAny(List<Piece> pieces) {
        return pieces.stream().anyMatch(Mini::is);
    }

    /** A quarter of the floor, one sixteenth high. */
    static VoxelShape shape(Piece piece) {
        return Block.box(4 + piece.dx(), piece.dy(), 4 + piece.dz(), 12 + piece.dx(), piece.dy() + 1, 12 + piece.dz());
    }

    /** The redstone power of a line, as the rest of the game counts it. */
    public static int power(Piece wire) {
        return (wire.data() + 1) / 2;
    }

    /** The same line at another strength, in half steps. */
    static Piece wire(Piece wire, int strength) {
        return wire.withData(strength).withState(wire.state().setValue(RedstoneWireBlock.POWER, (strength + 1) / 2));
    }

    /** The side a repeater or comparator gives its signal to. */
    public static Direction output(Piece diode) {
        return diode.state().getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
    }

    public static int outputPower(Piece diode) {
        if (isComparator(diode)) {
            return diode.data();
        }
        return diode.state().getValue(BlockStateProperties.POWERED) ? 15 : 0;
    }

    /** True when the piece's quarter lies against that side of its space. */
    public static boolean onFace(Piece piece, Direction side) {
        return side.getStepX() != 0 ? Integer.signum(piece.dx()) == side.getStepX()
                : side.getStepZ() != 0 && Integer.signum(piece.dz()) == side.getStepZ();
    }

    /**
     * The pieces of a space with the port among them exactly when there is quarter-size redstone: it is added with
     * the first such piece and goes with the last. The port is as bright as the brightest piece beside it. Mods that
     * work out light themselves only ask the block in the world, which is the port, so a lantern in the space gives
     * its light through it.
     */
    static List<Piece> withPort(List<Piece> pieces) {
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
}

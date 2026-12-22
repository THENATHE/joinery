package com.thenathe.joinery.cells;

import com.thenathe.joinery.shapes.ShapeBlock;
import com.thenathe.joinery.shapes.Shapes;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.TripWireHookBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Which blocks may share a space. Parts are decoration: a block that does something when used, powered or ticked
 * would stop doing it, so those stay out. The tags overrule the measuring either way.
 */
public final class Sharing {
    public static final TagKey<Block> ALWAYS = TagKey.create(Registries.BLOCK, Shapes.id("can_share"));
    public static final TagKey<Block> NEVER = TagKey.create(Registries.BLOCK, Shapes.id("cannot_share"));

    /**
     * ScalableLux and Starlight work out light themselves and only ask the block in the world how bright it is. They
     * are told about the other pieces where they ask. In case a later version of them asks elsewhere, the brightest
     * piece of a space is made that block as well.
     */
    static final boolean LIGHT_FROM_HOST_ONLY = FabricLoader.getInstance().isModLoaded("scalablelux")
            || FabricLoader.getInstance().isModLoaded("starlight");

    private Sharing() {}

    public static boolean canShare(BlockState state) {
        if (state.is(NEVER) || state.isAir() || state.hasBlockEntity() 
                // A pot with a plant in it has no item of its own.
                || state.getBlock().asItem() == Items.AIR && !(state.getBlock() instanceof FlowerPotBlock)) {
            return false;
        }
        VoxelShape shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
        if (shape.isEmpty() || Block.isShapeFullBlock(shape)) {
            return false;
        }
        return state.is(ALWAYS) || isStructural(state) || worksAsPiece(state) || !doesSomething(state);
    }

    /** Redstone parts that go on working beside other pieces: they are switched by hand and only give a signal. */
    public static boolean worksAsPiece(BlockState state) {
        return state.getBlock() instanceof LeverBlock || state.getBlock() instanceof ButtonBlock;
    }

    /** Whether a click on a piece does something to it: switches it, takes a plant out of a pot, or puts out a candle. */
    public static boolean reactsTo(BlockState state, ItemStack held, Player player) {
        if (state.getBlock() instanceof AbstractCandleBlock) {
            return held.isEmpty() && player.getAbilities().mayBuild && state.getValue(AbstractCandleBlock.LIT);
        }
        return worksAsPiece(state) || state.getBlock() instanceof FlowerPotBlock;
    }

    /**
     * Redstone dust shares a space, but only as the block in the world: the game's wiring, and mods that replace it,
     * find dust by looking at the world.
     */
    public static boolean mustBeHost(BlockState state) {
        return state.getBlock() instanceof RedstoneWireBlock;
    }

    /**
     * A redstone torch is the block in the world where it can be, and the game runs it. Where dust or small redstone
     * needs that place, it is a piece beside them.
     */
    public static boolean isTorch(BlockState state) {
        return state.getBlock() instanceof RedstoneTorchBlock;
    }

    /**
     * True for a piece that is held by the block beside or above its space, whatever it stands over: a lever or
     * button on a wall or ceiling, a torch on a wall.
     */
    public static boolean hangsOnNeighbour(BlockState state) {
        return state.getValueOrElse(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR) != AttachFace.FLOOR
                || state.getBlock() instanceof WallTorchBlock || state.getBlock() instanceof RedstoneWallTorchBlock;
    }

    /** Anything that gives or carries a redstone signal. One world rule keeps all of it out of shared spaces. */
    public static boolean isRedstone(BlockState state) {
        return state.isSignalSource() || state.getBlock() instanceof DiodeBlock || state.getBlock() instanceof RedstoneWireBlock
                || state.getBlock() instanceof TripWireBlock;
    }

    /**
     * A block that can't share because it does something, such as a bed or scaffolding, can still have a carpet under
     * it. It stays the block in the world, so it goes on working. One that keeps things inside is left alone: it is
     * taken out of the world for a moment while the carpet is mined.
     */
    public static boolean canBeCovered(BlockState state) {
        if (state.is(NEVER) || state.isAir() || state.hasBlockEntity() && !(state.getBlock() instanceof BedBlock)) {
            return false;
        }
        VoxelShape shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
        return !shape.isEmpty() && !Block.isShapeFullBlock(shape);
    }

    /** Like {@link #canShare}, without the tags, which aren't known yet while models load. May say yes too often. */
    public static boolean couldShare(BlockState state) {
        return !state.isAir() && !state.hasBlockEntity()
                && !Block.isShapeFullBlock(state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty()));
    }

    /** Pieces you build with: they keep to their exact halves and quarters and never move to a slot. */
    public static boolean isStructural(BlockState state) {
        Block block = state.getBlock();
        return block instanceof SlabBlock || block instanceof StairBlock || block instanceof ShapeBlock;
    }

    private static boolean doesSomething(BlockState state) {
        Block block = state.getBlock();
        return state.isSignalSource()
                || state.isRandomlyTicking() && !(block instanceof WeatheringCopper)
                || block instanceof EntityBlock
                || block instanceof Fallable
                || block instanceof DoorBlock
                || block instanceof TrapDoorBlock
                || block instanceof FenceGateBlock
                || block instanceof BedBlock
                || block instanceof CakeBlock
                || block instanceof DiodeBlock
                || block instanceof RedstoneWireBlock
                || block instanceof TripWireBlock
                || block instanceof TripWireHookBlock
                || block instanceof BaseRailBlock
                || block instanceof BasePressurePlateBlock
                || block instanceof FaceAttachedHorizontalDirectionalBlock
                || block instanceof LadderBlock
                || block instanceof VineBlock
                || block instanceof DoublePlantBlock;
    }
}

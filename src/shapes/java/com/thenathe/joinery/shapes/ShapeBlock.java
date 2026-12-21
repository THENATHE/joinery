package com.thenathe.joinery.shapes;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A generated upright shape: vertical slab, corner piece (upright stairs) or vertical step. {@link StepBlock} adds the half.
 *
 * <p>For a vertical slab, FACING is the side the slab stands against. For the two corner shapes it names the corner
 * clockwise from its left end: north is north-west, east is north-east, south is south-east, west is south-west.
 */
public class ShapeBlock extends Block implements SimpleWaterloggedBlock {
    public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private final ShapeKind kind;
    private final Block source;
    private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

    public ShapeBlock(ShapeKind kind, Block source, Properties properties) {
        super(properties);
        this.kind = kind;
        this.source = source;
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            shapes.put(facing, ShapeBoxes.toShape(ShapeBoxes.boxes(kind, facing, false)));
        }
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(WATERLOGGED, false));
    }

    public ShapeKind kind() {
        return kind;
    }

    /** The slab or stairs this shape was generated from. */
    public Block source() {
        return source;
    }

    public List<ShapeBoxes.Box> boxes(BlockState state) {
        return ShapeBoxes.boxes(kind, state.getValue(FACING), false);
    }

    @Override
    public MutableComponent getName() {
        if (kind == ShapeKind.VERTICAL_SLAB) {
            return Component.translatable("joinery.name.vertical", source.getName());
        }
        // Upright stairs are called corner pieces. Their ids still say vertical_stairs, so saved worlds keep them.
        String key = switch (kind) {
            case STEP -> "joinery.name.step";
            case VERTICAL_STAIRS -> "joinery.name.corner_piece";
            default -> "joinery.name.vertical_step";
        };
        return Component.translatable(key, Shapes.baseOfStairs(source).getBlock().getName());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WATERLOGGED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.get(state.getValue(FACING));
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Vec3 hit = context.getClickLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        Direction face = context.getClickedFace();
        boolean water = context.getLevel().getFluidState(pos).isSourceOfType(Fluids.WATER);
        Direction facing = kind == ShapeKind.VERTICAL_SLAB || kind == ShapeKind.STEP
                ? ShapeBoxes.nearestSide(hit.x, hit.z, face)
                : ShapeBoxes.nearestCorner(hit.x, hit.z, face);
        return defaultBlockState().setValue(FACING, facing).setValue(WATERLOGGED, water);
    }

    /** Generated shapes have no loot table file: they always drop themselves. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return List.of(new ItemStack(this));
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource() : super.getFluidState(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighbourPos, BlockState neighbourState, RandomSource random) {
        if (state.getValue(WATERLOGGED)) {
            ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbourState, random);
    }
}

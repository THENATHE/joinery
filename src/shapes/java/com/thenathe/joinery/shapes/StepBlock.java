package com.thenathe.joinery.shapes;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A quarter block: half of a slab, lying along one side. */
public class StepBlock extends ShapeBlock {
    public static final EnumProperty<Half> HALF = BlockStateProperties.HALF;

    public StepBlock(Block source, Properties properties) {
        super(ShapeKind.STEP, source, properties);
        registerDefaultState(defaultBlockState().setValue(HALF, Half.BOTTOM));
    }

    @Override
    public List<ShapeBoxes.Box> boxes(BlockState state) {
        return ShapeBoxes.boxes(ShapeKind.STEP, state.getValue(FACING), state.getValue(HALF) == Half.TOP);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HALF);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape bottom = super.getShape(state, level, pos, context);
        return state.getValue(HALF) == Half.TOP ? bottom.move(0, 0.5, 0) : bottom;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        double height = context.getClickLocation().y - context.getClickedPos().getY();
        boolean top = face == Direction.DOWN || face != Direction.UP && height > 0.5;
        return super.getStateForPlacement(context).setValue(HALF, top ? Half.TOP : Half.BOTTOM);
    }
}

package com.thenathe.joinery.cells;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The block the world holds where a space has quarter-size redstone in it. It has no shape and draws nothing; the
 * pieces of the space do that. It is there because the game, and mods that speed up redstone, only ask the block in
 * the world about power: this one answers for the small pieces, and hears when something beside the space changes.
 * It is deliberately not redstone dust, which those mods would take into their own wiring.
 */
public final class PortBlock extends Block {
    PortBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return MiniLinks.emitted(MiniLinks.View.of(level), pos, direction.getOpposite(), true);
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state, level, pos, direction);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation,
            boolean movedByPiston) {
        if (level instanceof ServerLevel serverLevel) {
            MiniRedstone.touched(serverLevel, pos);
        }
    }
}

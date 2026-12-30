package com.thenathe.joinery.frame;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A building frame that was put down: a shulker box, with the game's own block entity. */
final class BuildingFrameBlock extends ShulkerBoxBlock {
    BuildingFrameBlock(Properties properties) {
        super(null, properties);
    }

    /** Picked up again, it goes back to building in the shape it had, instead of being put down with the next click. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity != null) {
            blockEntity.setComponents(blockEntity.components().filter(type -> type != BuildingFrame.PUT_DOWN));
        }
    }
}

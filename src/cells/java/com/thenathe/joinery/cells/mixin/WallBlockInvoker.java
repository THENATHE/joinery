package com.thenathe.joinery.cells.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(WallBlock.class)
public interface WallBlockInvoker {
    /** The wall with arms to the given sides, and its post and the height of its arms to suit. */
    @Invoker("updateShape")
    BlockState joinery$connect(LevelReader level, BlockState wall, BlockPos above, BlockState blockAbove,
            boolean north, boolean east, boolean south, boolean west);
}

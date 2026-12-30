package com.thenathe.joinery.shapes.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thenathe.joinery.frame.BuildingFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ShulkerBoxBlockEntity.class)
abstract class ShulkerBoxBlockEntityMixin extends BlockEntity {
    private ShulkerBoxBlockEntityMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** An open building frame says so above its slots. */
    @ModifyReturnValue(method = "getDefaultName", at = @At("RETURN"))
    private Component joinery$nameFrame(Component name) {
        return getBlockState().is(BuildingFrame.BLOCK) ? BuildingFrame.BLOCK.getName() : name;
    }
}

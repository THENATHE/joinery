package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thenathe.joinery.cells.ButtonWaits;
import com.thenathe.joinery.cells.RedstoneRule;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ButtonBlock.class)
abstract class ButtonBlockMixin {
    /** An arrow doesn't press a button that rests with the other redstone in shared spaces. */
    @Inject(method = "entityInside", at = @At("HEAD"), cancellable = true)
    private void joinery$leaveRestingButton(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects,
            boolean precise, CallbackInfo callback) {
        if (RedstoneRule.restsAt(level, pos, state)) {
            callback.cancel();
        }
    }

    /** In a shared space the game may drop this tick, because another button there is waiting for one already. */
    @WrapOperation(method = {"press", "checkPressed"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;scheduleTick(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Block;I)V"))
    private void joinery$noteWait(Level level, BlockPos pos, Block button, int ticks, Operation<Void> original) {
        if (level instanceof ServerLevel serverLevel) {
            ButtonWaits.pressed(serverLevel, pos, ticks);
        }
        original.call(level, pos, button, ticks);
    }
}

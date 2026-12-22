package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thenathe.joinery.cells.CellSignals;
import com.thenathe.joinery.cells.PortBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.redstone.RedstoneWireEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The same as {@link DefaultRedstoneWireEvaluatorMixin}, for the experimental wiring, which asks here directly. */
@Mixin(RedstoneWireEvaluator.class)
abstract class RedstoneWireEvaluatorMixin {
    @WrapOperation(method = "getBlockSignal", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/RedstoneWireBlock;getBlockSignal(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)I"))
    private int joinery$dustAsks(RedstoneWireBlock wire, Level level, BlockPos pos, Operation<Integer> original) {
        return PortBlock.whileDustAsks(() -> original.call(wire, level, pos));
    }

    @ModifyReturnValue(method = "getBlockSignal", at = @At("RETURN"))
    private int joinery$fromOwnSpace(int signal, Level level, BlockPos pos) {
        return Math.max(signal, CellSignals.intoOwnSpace(level, pos));
    }
}

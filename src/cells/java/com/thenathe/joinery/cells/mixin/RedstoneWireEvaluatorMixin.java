package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thenathe.joinery.cells.CellSignals;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.redstone.RedstoneWireEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The same as {@link DefaultRedstoneWireEvaluatorMixin}, for the experimental wiring, which asks here directly. */
@Mixin(RedstoneWireEvaluator.class)
abstract class RedstoneWireEvaluatorMixin {
    @ModifyReturnValue(method = "getBlockSignal", at = @At("RETURN"))
    private int joinery$fromOwnSpace(int signal, Level level, BlockPos pos) {
        return Math.max(signal, CellSignals.intoOwnSpace(level, pos));
    }
}

package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thenathe.joinery.cells.CellSignals;
import com.thenathe.joinery.cells.PortBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.redstone.DefaultRedstoneWireEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A lever, button or torch powers the dust that lies in its own space. The power is added where the result is used and not
 * where it is worked out, because mods that speed redstone up replace the working out. For the same reason the
 * working out is marked from outside as dust asking, so a small line doesn't power the dust through a solid block.
 */
@Mixin(DefaultRedstoneWireEvaluator.class)
abstract class DefaultRedstoneWireEvaluatorMixin {
    @WrapOperation(method = "updatePowerStrength", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/redstone/DefaultRedstoneWireEvaluator;calculateTargetStrength(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)I"))
    private int joinery$fromOwnSpace(DefaultRedstoneWireEvaluator evaluator, Level level, BlockPos pos, Operation<Integer> original) {
        int strength = PortBlock.whileDustAsks(() -> original.call(evaluator, level, pos));
        return Math.max(strength, CellSignals.intoDust(level, pos));
    }
}

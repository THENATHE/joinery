package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.joinery.cells.CellSignals;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.redstone.DefaultRedstoneWireEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A lever or button powers the dust that lies in its own space. The power is added where the result is used and not
 * where it is worked out, because mods that speed redstone up replace the working out.
 */
@Mixin(DefaultRedstoneWireEvaluator.class)
abstract class DefaultRedstoneWireEvaluatorMixin {
    @ModifyExpressionValue(method = "updatePowerStrength", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/redstone/DefaultRedstoneWireEvaluator;calculateTargetStrength(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)I"))
    private int joinery$fromOwnSpace(int strength, @Local(argsOnly = true) Level level, @Local(argsOnly = true) BlockPos pos) {
        return Math.max(strength, CellSignals.intoOwnSpace(level, pos));
    }
}

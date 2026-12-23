package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.MiniLinks;
import com.thenathe.joinery.cells.RedstoneRule;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.SignalGetter;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A full-size repeater is locked by a repeater or comparator pointing into its side. The game only looks for those
 * as blocks in the world; a quarter-size one in the space beside it counts just the same.
 */
@Mixin(DiodeBlock.class)
abstract class DiodeBlockMixin {
    @Shadow protected abstract boolean sideInputDiodesOnly();

    @ModifyReturnValue(method = "getAlternateSignal", at = @At("RETURN"))
    private int joinery$fromSmallDiodes(int signal, SignalGetter level, BlockPos pos, BlockState state) {
        if (!sideInputDiodesOnly() || RedstoneRule.rests(level)) {
            // A comparator takes any signal at its side, and gets the small pieces' through the block of their space.
            return signal;
        }
        Direction facing = state.getValue(DiodeBlock.FACING);
        for (Direction side : List.of(facing.getClockWise(), facing.getCounterClockWise())) {
            BlockPos beside = pos.relative(side);
            if (Mini.isPort(level.getBlockState(beside))) {
                signal = Math.max(signal, MiniLinks.emitted(MiniLinks.View.of(level), beside, side.getOpposite(), false));
            }
        }
        return signal;
    }
}

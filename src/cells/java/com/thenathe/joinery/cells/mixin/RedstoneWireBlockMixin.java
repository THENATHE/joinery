package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.MiniLinks;
import com.thenathe.joinery.cells.RedstoneRule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The game's dust turns to a line of Joinery's own that it meets over the edge of a block, as it turns to other dust there. */
@Mixin(RedstoneWireBlock.class)
abstract class RedstoneWireBlockMixin {
    @ModifyReturnValue(method = "getConnectingSide(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Z)Lnet/minecraft/world/level/block/state/properties/RedstoneSide;",
            at = @At("RETURN"))
    private RedstoneSide joinery$joinLines(RedstoneSide side, BlockGetter level, BlockPos pos, Direction direction, boolean canConnectUp) {
        if (side == RedstoneSide.UP || !(level instanceof CellLevel cells) || !cells.joinery$cells().mayHaveLinesNear(pos)
                || RedstoneRule.rests(level)) {
            return side;
        }
        RedstoneSide joined = MiniLinks.sideOfDust(MiniLinks.View.of(level), pos, direction);
        return joined == RedstoneSide.NONE ? side : joined;
    }
}

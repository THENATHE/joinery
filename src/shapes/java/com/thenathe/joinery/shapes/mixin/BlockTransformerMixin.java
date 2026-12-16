package com.thenathe.joinery.shapes.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.joinery.shapes.CopperShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.BlockTransformer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Axes and honeycomb work on copper shapes too. */
@Mixin(BlockTransformer.class)
abstract class BlockTransformerMixin {
    @ModifyExpressionValue(method = "transformBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;getOptionalState(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState joinery$copperShape(BlockState found, @Local BlockTransformer.BlockTransformData transform,
            @Local Level level, @Local BlockPos pos) {
        return found != null ? found : CopperShapes.transformed(level.getBlockState(pos), transform.particle()).orElse(null);
    }
}

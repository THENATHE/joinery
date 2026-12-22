package com.thenathe.joinery.cells.compat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thenathe.joinery.cells.CellLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Light that fades is lit again by the sources it passes over; see {@link ScalableLuxBlockEngineMixin}. The engine
 * keeps the place it is looking at in {@code mutablePos1}. The same code fades sky light, which discards the answer.
 */
@Pseudo
@Mixin(targets = "ca.spottedleaf.starlight.common.light.StarLightEngine", remap = false)
abstract class ScalableLuxEngineMixin {
    @Shadow @Final protected Level world;
    @Shadow @Final protected BlockPos.MutableBlockPos mutablePos1;

    @ModifyExpressionValue(method = "performLightDecrease", remap = false,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getLightEmission()I"))
    private int joinery$sharedLight(int light) {
        return CellLevel.lightAt(world, mutablePos1.asLong(), light);
    }
}

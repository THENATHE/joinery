package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.joinery.cells.CellLevel;
import net.minecraft.world.level.lighting.BlockLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A lantern lights its surroundings whether or not it is the host of its space. */
@Mixin(BlockLightEngine.class)
abstract class BlockLightEngineMixin {
    @ModifyExpressionValue(method = "getEmission",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getLightEmission()I"))
    private int joinery$sharedLight(int light, @Local(argsOnly = true) long pos) {
        return CellLevel.lightAt(((LightEngineAccessor) this).joinery$chunkSource().getLevel(), pos, light);
    }
}

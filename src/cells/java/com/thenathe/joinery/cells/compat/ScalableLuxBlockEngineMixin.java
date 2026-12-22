package com.thenathe.joinery.cells.compat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.joinery.cells.CellLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LightChunkGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * ScalableLux, and Starlight which it continues, work out light themselves and only ask the block in the world how
 * bright it is. Here they are told how bright the whole space is. That is needed on each side for itself: a client with
 * such a mod works the light out again for every block that changes, whatever the server sent.
 *
 * <p>Like the other mixins in this file this one may fail to apply. Then the server's choice of the brightest piece as
 * the block in the world is what is left, see {@code Sharing.LIGHT_FROM_HOST_ONLY}.
 */
@Pseudo
@Mixin(targets = "ca.spottedleaf.starlight.common.light.BlockStarLightEngine", remap = false)
abstract class ScalableLuxBlockEngineMixin {
    @ModifyExpressionValue(method = {"checkBlock", "calculateLightValue"}, remap = false,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getLightEmission()I"))
    private int joinery$sharedLight(int light, @Local(argsOnly = true) LightChunkGetter chunks, @Local(argsOnly = true, ordinal = 0) int x,
            @Local(argsOnly = true, ordinal = 1) int y, @Local(argsOnly = true, ordinal = 2) int z) {
        return CellLevel.lightAt(chunks.getLevel(), BlockPos.asLong(x, y, z), light);
    }
}

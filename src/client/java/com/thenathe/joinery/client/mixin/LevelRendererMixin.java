package com.thenathe.joinery.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.joinery.client.PieceLooks;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.BlockBreakingRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    /** Draws the cracks on the piece being mined, where it stands. */
    @ModifyExpressionValue(method = "submitBlockDestroyAnimation", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getOffset(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 joinery$moveCracks(Vec3 offset, @Local BlockBreakingRenderState breaking) {
        return PieceLooks.hostOffset(breaking.blockPos(), breaking.blockState(), offset);
    }
}

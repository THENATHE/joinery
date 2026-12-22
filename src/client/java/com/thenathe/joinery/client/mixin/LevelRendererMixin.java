package com.thenathe.joinery.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.thenathe.joinery.client.MiningLook;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.BlockBreakingRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    /** Draws the cracks on the piece being mined, where it stands. */
    @ModifyExpressionValue(method = "submitBlockDestroyAnimation", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getOffset(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 joinery$moveCracks(Vec3 offset, @Local BlockBreakingRenderState breaking) {
        return breaking.getDataOrDefault(MiningLook.OFFSET, offset);
    }

    @Inject(method = "submitBlockDestroyAnimation", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(Lnet/minecraft/world/phys/Vec3;)V", shift = At.Shift.AFTER))
    private void joinery$shrinkCracks(CallbackInfo info, @Local(argsOnly = true) PoseStack pose, @Local BlockBreakingRenderState breaking) {
        MiningLook.shrink(pose, breaking);
    }
}

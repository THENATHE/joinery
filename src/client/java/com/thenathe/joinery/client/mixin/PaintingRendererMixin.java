package com.thenathe.joinery.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.thenathe.joinery.mounts.Mount;
import com.thenathe.joinery.mounts.Mounts;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.PaintingRenderer;
import net.minecraft.client.renderer.entity.state.PaintingRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lays paintings on floors and ceilings flat. */
@Mixin(PaintingRenderer.class)
abstract class PaintingRendererMixin {
    @Unique
    private static final RenderStateDataKey<Direction> joinery$SURFACE = RenderStateDataKey.create(() -> "joinery:surface");

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/decoration/painting/Painting;Lnet/minecraft/client/renderer/entity/state/PaintingRenderState;F)V",
            at = @At("TAIL"))
    private void joinery$lightFlatPainting(Painting painting, PaintingRenderState state, float partialTicks, CallbackInfo callback) {
        Mount mount = Mounts.of(painting);
        Direction surface = mount == null ? null : mount.surface().orElse(null);
        state.setData(joinery$SURFACE, surface);
        if (surface == null) {
            return;
        }
        // Vanilla lit it as if it stood upright.
        int width = state.variant.width();
        int height = state.variant.height();
        Direction right = state.direction.getClockWise();
        Direction top = surface == Direction.UP ? state.direction.getOpposite() : state.direction;
        for (int row = 0; row < height; row++) {
            for (int column = 0; column < width; column++) {
                Vec3 at = painting.position().relative(right, column + 0.5 - width / 2.0).relative(top, row + 0.5 - height / 2.0);
                state.lightCoordsPerBlock[column + row * width] = LightCoordsUtil.getLightCoords(painting.level(), BlockPos.containing(at));
            }
        }
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/PaintingRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", shift = At.Shift.AFTER,
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotateDegrees(Lcom/mojang/math/Axis;F)V"))
    private void joinery$layFlat(PaintingRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo callback) {
        Direction surface = state.getData(joinery$SURFACE);
        if (surface != null) {
            pose.rotateDegrees(Axis.XP, 90 * surface.getStepY());
        }
    }
}

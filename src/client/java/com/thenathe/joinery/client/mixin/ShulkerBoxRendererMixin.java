package com.thenathe.joinery.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.joinery.client.FrameLook;
import com.thenathe.joinery.frame.BuildingFrame;
import net.minecraft.client.renderer.blockentity.ShulkerBoxRenderer;
import net.minecraft.client.renderer.blockentity.state.ShulkerBoxRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Building frames are drawn as the shulker boxes they are, with a texture of their own. */
@Mixin(ShulkerBoxRenderer.class)
abstract class ShulkerBoxRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/level/block/entity/ShulkerBoxBlockEntity;Lnet/minecraft/client/renderer/blockentity/state/ShulkerBoxRenderState;FLnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V",
            at = @At("RETURN"))
    private void joinery$markFrame(ShulkerBoxBlockEntity box, ShulkerBoxRenderState state, float partialTicks, Vec3 camera,
            ModelFeatureRenderer.CrumblingOverlay breakProgress, CallbackInfo callback) {
        state.setData(FrameLook.IS_FRAME, box.getBlockState().is(BuildingFrame.BLOCK));
    }

    @ModifyExpressionValue(method = "submit(Lnet/minecraft/client/renderer/blockentity/state/ShulkerBoxRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
                    target = "Lnet/minecraft/client/renderer/Sheets;DEFAULT_SHULKER_TEXTURE_LOCATION:Lnet/minecraft/client/resources/model/sprite/SpriteId;"))
    private SpriteId joinery$frameTexture(SpriteId shulker, @Local(argsOnly = true) ShulkerBoxRenderState state) {
        return state.getDataOrDefault(FrameLook.IS_FRAME, false) ? FrameLook.TEXTURE : shulker;
    }
}

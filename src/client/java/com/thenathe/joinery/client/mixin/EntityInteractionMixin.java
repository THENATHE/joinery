package com.thenathe.joinery.client.mixin;

import com.thenathe.joinery.client.FrameOutlines;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
abstract class EntityInteractionMixin {
    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void joinery$toggleFrame(Player player, Entity entity, EntityHitResult hit, InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> callback) {
        if (player instanceof LocalPlayer local && FrameOutlines.toggle(local, entity, hand)) {
            callback.setReturnValue(InteractionResult.SUCCESS);
        }
    }
}

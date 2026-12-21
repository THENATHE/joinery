package com.thenathe.joinery.mounts.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thenathe.joinery.mounts.Mounts;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockAttachedEntity.class)
abstract class BlockAttachedEntityMixin {
    /**
     * Vanilla asks every few seconds whether a frame or painting could still be hung where it is, and drops it when
     * anything near it has changed enough to say no. Once hung, it only needs what it hangs on.
     */
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/decoration/BlockAttachedEntity;survives()Z"))
    private boolean joinery$stayWhileSupported(BlockAttachedEntity entity, Operation<Boolean> original) {
        return original.call(entity) || entity instanceof HangingEntity hanging && Mounts.staysUp(hanging);
    }
}

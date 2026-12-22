package com.thenathe.joinery.mounts.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thenathe.joinery.mounts.Mount;
import com.thenathe.joinery.mounts.Mounts;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HangingEntity.class)
abstract class HangingEntityMixin extends BlockAttachedEntity {
    private HangingEntityMixin(EntityType<? extends BlockAttachedEntity> type, Level level) {
        super(type, level);
    }

    @Shadow
    protected abstract void recalculateBoundingBox();

    /** A client hears where the entity hangs only after the entity itself. */
    @Inject(method = "<init>(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/Level;)V", at = @At("RETURN"))
    private void joinery$moveWhenMounted(EntityType<? extends HangingEntity> type, Level level, CallbackInfo callback) {
        onAttachedSet(Mounts.MOUNT).register((before, after) -> {
            if (pos != null) {
                recalculateBoundingBox();
                setOldPosAndRot();
            }
        });
    }

    @Inject(method = "survives", at = @At("HEAD"), cancellable = true)
    private void joinery$surviveOffGrid(CallbackInfoReturnable<Boolean> callback) {
        Mount mount = Mounts.of(this);
        if (mount != null) {
            callback.setReturnValue(Mounts.holds((HangingEntity) (Object) this, mount));
        }
    }

    /** The game only looks at the block in the world, which may be the dust beside a slab that the painting hangs on. */
    @ModifyExpressionValue(method = "survives", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/blockscan/BlockMatcher;allMatched()Z"))
    private boolean joinery$hangOnPiece(boolean supported) {
        return supported || Mounts.isSupported(level(), (HangingEntity) (Object) this, false);
    }

    // Structures turn the entities they place.

    @WrapMethod(method = "rotate")
    private float joinery$rotateMount(Rotation rotation, Operation<Float> original) {
        Mount mount = Mounts.of(this);
        float angle = original.call(rotation);
        if (mount != null) {
            setAttached(Mounts.MOUNT, mount.rotated(rotation));
        }
        return angle;
    }

    @WrapMethod(method = "mirror")
    private float joinery$mirrorMount(Mirror mirror, Operation<Float> original) {
        Mount mount = Mounts.of(this);
        float angle = original.call(mirror);
        if (mount != null) {
            setAttached(Mounts.MOUNT, mount.mirrored(mirror));
        }
        return angle;
    }
}

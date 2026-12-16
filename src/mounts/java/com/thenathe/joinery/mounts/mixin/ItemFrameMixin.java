package com.thenathe.joinery.mounts.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thenathe.joinery.mounts.Mount;
import com.thenathe.joinery.mounts.Mounts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemFrame.class)
abstract class ItemFrameMixin {
    @Shadow private boolean fixed;

    @ModifyReturnValue(method = "createBoundingBox", at = @At("RETURN"))
    private AABB joinery$moveBox(AABB onGrid, BlockPos pos, Direction direction, boolean hasFramedMap) {
        Mount mount = Mounts.of((ItemFrame) (Object) this);
        return mount == null ? onGrid : mount.box(pos, direction, onGrid);
    }

    @Inject(method = "survives", at = @At("HEAD"), cancellable = true)
    private void joinery$surviveOffGrid(CallbackInfoReturnable<Boolean> callback) {
        ItemFrame frame = (ItemFrame) (Object) this;
        Mount mount = Mounts.of(frame);
        if (mount != null && !fixed) {
            callback.setReturnValue(Mounts.holds(frame, mount));
        }
    }
}

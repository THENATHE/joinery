package com.thenathe.joinery.mounts.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thenathe.joinery.mounts.Mount;
import com.thenathe.joinery.mounts.Mounts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Painting.class)
abstract class PaintingMixin {
    @ModifyReturnValue(method = "calculateBoundingBox", at = @At("RETURN"))
    private AABB joinery$moveBox(AABB onGrid, BlockPos pos, Direction direction) {
        Mount mount = Mounts.of((Painting) (Object) this);
        return mount == null ? onGrid : mount.box(pos, direction, onGrid);
    }
}

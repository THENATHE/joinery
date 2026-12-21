package com.thenathe.joinery.mounts.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.joinery.mounts.PaintingSize;
import com.thenathe.joinery.mounts.PaintingSizes;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.item.HangingEntityItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Hangs a painting of the size the player picked when one is hung the vanilla way, on the grid. */
@Mixin(HangingEntityItem.class)
abstract class HangingEntityItemMixin {
    @WrapOperation(method = "useOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/decoration/painting/Painting;create(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Ljava/util/Optional;"))
    private Optional<Painting> joinery$ofChosenSize(Level level, BlockPos pos, Direction direction, Operation<Optional<Painting>> original,
            @Local(argsOnly = true) UseOnContext context) {
        // A painting item that names its picture gets that picture from vanilla afterwards, whatever is made here.
        PaintingSize size = context.getItemInHand().has(DataComponents.PAINTING_VARIANT) ? null : PaintingSizes.chosen(context.getPlayer());
        return size == null ? original.call(level, pos, direction) : PaintingSizes.create(level, pos, direction, size);
    }
}

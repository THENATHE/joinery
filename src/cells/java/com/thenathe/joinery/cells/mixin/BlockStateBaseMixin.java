package com.thenathe.joinery.cells.mixin;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.CellLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A shared space is as big and as solid as everything in it. Pieces measure themselves outside any level. */
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class BlockStateBaseMixin {
    @Shadow protected abstract BlockState asState();

    @Inject(method = "getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void joinery$sharedOutline(BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> callback) {
        Cell cell = CellLevel.find(level, pos);
        if (cell != null) {
            callback.setReturnValue(cell.outline(asState()));
        }
    }

    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void joinery$sharedCollision(BlockGetter level, BlockPos pos, CallbackInfoReturnable<VoxelShape> callback) {
        Cell cell = CellLevel.find(level, pos);
        if (cell != null) {
            callback.setReturnValue(cell.collision(asState()));
        }
    }

    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void joinery$sharedCollisionFor(BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> callback) {
        Cell cell = CellLevel.find(level, pos);
        if (cell != null) {
            callback.setReturnValue(cell.collision(asState()));
        }
    }

    /** A second slab would fill the half that another piece already holds. */
    @Inject(method = "canBeReplaced(Lnet/minecraft/world/item/context/BlockPlaceContext;)Z", at = @At("HEAD"), cancellable = true)
    private void joinery$keepSharedSpace(BlockPlaceContext context, CallbackInfoReturnable<Boolean> callback) {
        if (CellLevel.find(context.getLevel(), context.getClickedPos()) != null) {
            callback.setReturnValue(false);
        }
    }
}

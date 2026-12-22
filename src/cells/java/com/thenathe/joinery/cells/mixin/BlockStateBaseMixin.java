package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.CellChanges;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.CellSignals;
import com.thenathe.joinery.cells.Cells;
import com.thenathe.joinery.cells.CopperParts;
import com.thenathe.joinery.cells.Posts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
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
            callback.setReturnValue(cell.outline(asState(), level, pos));
        }
    }

    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void joinery$sharedCollision(BlockGetter level, BlockPos pos, CallbackInfoReturnable<VoxelShape> callback) {
        Cell cell = CellLevel.find(level, pos);
        if (cell != null) {
            callback.setReturnValue(cell.collision(asState(), level, pos));
        }
    }

    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void joinery$sharedCollisionFor(BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> callback) {
        Cell cell = CellLevel.find(level, pos);
        if (cell != null) {
            callback.setReturnValue(cell.collision(asState(), level, pos));
        }
    }

    /** A second slab would fill the half that another piece already holds. */
    @Inject(method = "canBeReplaced(Lnet/minecraft/world/item/context/BlockPlaceContext;)Z", at = @At("HEAD"), cancellable = true)
    private void joinery$keepSharedSpace(BlockPlaceContext context, CallbackInfoReturnable<Boolean> callback) {
        if (CellLevel.find(context.getLevel(), context.getClickedPos()) != null) {
            callback.setReturnValue(false);
        }
    }

    /** A fence standing in a quarter of a shared space is a post: it doesn't reach for the neighbours of the space. */
    @Inject(method = "updateShape", at = @At("HEAD"), cancellable = true)
    private void joinery$keepPost(LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighbourPos,
            BlockState neighbourState, RandomSource random, CallbackInfoReturnable<BlockState> callback) {
        if (joinery$isPost(level, pos, asState())) {
            callback.setReturnValue(asState());
        }
    }

    /** And a fence beside the space reaches for the posts on its side of it, and for no others. A raised block isn't dropped for what is under the space. */
    @ModifyReturnValue(method = "updateShape", at = @At("RETURN"))
    private BlockState joinery$noArmTowardsPost(BlockState updated, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighbourPos, BlockState neighbourState, RandomSource random) {
        if (updated.isAir() && !asState().isAir()) {
            // A lantern on a slab in the same space stands on that slab, whatever is under the space.
            Cell cell = CellLevel.find(level, pos);
            return cell != null && cell.host(asState()).dy() != 0 ? asState() : updated;
        }
        if (updated.getBlock() instanceof CrossCollisionBlock && direction.getAxis().isHorizontal()) {
            Cell cell = CellLevel.find(level, neighbourPos);
            if (cell != null && !Posts.in(cell, neighbourState).isEmpty()) {
                // An arm only towards posts that stand on this side of their space.
                return updated.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(direction),
                        Posts.reaches(cell, neighbourState, direction.getOpposite(), updated));
            }
        }
        return updated;
    }

    @Unique
    private static boolean joinery$isPost(LevelReader level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof CrossCollisionBlock) && !(state.getBlock() instanceof WallBlock)) {
            return false;
        }
        Cell cell = CellLevel.find(level, pos);
        return cell != null && cell.host(state).isMoved();
    }

    @ModifyReturnValue(method = "getSignal", at = @At("RETURN"))
    private int joinery$signalOfPieces(int signal, BlockGetter level, BlockPos pos, Direction direction) {
        return Math.max(signal, CellSignals.ofParts(level, pos, direction, false));
    }

    @ModifyReturnValue(method = "getDirectSignal", at = @At("RETURN"))
    private int joinery$directSignalOfPieces(int signal, BlockGetter level, BlockPos pos, Direction direction) {
        return Math.max(signal, CellSignals.ofParts(level, pos, direction, true));
    }

    /** A block raised onto another piece of its space stands on that piece, whatever is under the space. */
    @ModifyReturnValue(method = "canSurvive", at = @At("RETURN"))
    private boolean joinery$standsOnPiece(boolean survives, LevelReader level, BlockPos pos) {
        if (survives || CellChanges.isAskingPiece()) {
            return survives;
        }
        Cell cell = CellLevel.find(level, pos);
        return cell != null && cell.host(asState()).dy() != 0;
    }

    @Inject(method = "handleNeighborChanged", at = @At("HEAD"))
    private void joinery$piecesMayHaveLostFooting(Level level, BlockPos pos, Block block, Orientation orientation, boolean movedByPiston,
            CallbackInfo callback) {
        Cells.onNeighbourChanged(level, pos);
    }

    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void joinery$ageWithCopperPieces(ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo callback) {
        if (CopperParts.tickBlock(level, pos, asState())) {
            callback.cancel();
        }
    }
}

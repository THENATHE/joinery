package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.CellChanges;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.CellSignals;
import com.thenathe.joinery.cells.Cells;
import com.thenathe.joinery.cells.CopperParts;
import com.thenathe.joinery.cells.Fencing;
import com.thenathe.joinery.cells.Posts;
import com.thenathe.joinery.cells.RedstoneRule;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A shared space is as big and as solid as everything in it, and an ordinary fence beside one has its rails to it. Pieces measure themselves outside any level. */
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class BlockStateBaseMixin {
    @Shadow protected abstract BlockState asState();

    @Inject(method = "getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void joinery$sharedOutline(BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> callback) {
        Cell cell = CellLevel.find(level, pos);
        VoxelShape shape = cell != null ? cell.outline(asState(), level, pos) : Fencing.beside(level, pos, asState(), false);
        if (shape != null) {
            callback.setReturnValue(shape);
        }
    }

    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void joinery$sharedCollision(BlockGetter level, BlockPos pos, CallbackInfoReturnable<VoxelShape> callback) {
        Cell cell = CellLevel.find(level, pos);
        VoxelShape shape = cell != null ? cell.collision(asState(), level, pos) : Fencing.beside(level, pos, asState(), true);
        if (shape != null) {
            callback.setReturnValue(shape);
        }
    }

    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void joinery$sharedCollisionFor(BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> callback) {
        Cell cell = CellLevel.find(level, pos);
        VoxelShape shape = cell != null ? cell.collision(asState(), level, pos) : Fencing.beside(level, pos, asState(), true);
        if (shape != null) {
            callback.setReturnValue(shape);
        }
    }

    @Inject(method = "getBlockSupportShape", at = @At("HEAD"), cancellable = true)
    private void joinery$sharedSupport(BlockGetter level, BlockPos pos, CallbackInfoReturnable<VoxelShape> callback) {
        Cell cell = CellLevel.find(level, pos);
        if (cell != null) {
            callback.setReturnValue(cell.support(asState()));
        }
    }

    /** The game remembers this for each block, so it would only ever answer for the block in the world. */
    @Inject(method = "isFaceSturdy(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Lnet/minecraft/world/level/block/SupportType;)Z",
            at = @At("HEAD"), cancellable = true)
    private void joinery$sharedSturdiness(BlockGetter level, BlockPos pos, Direction direction, SupportType type,
            CallbackInfoReturnable<Boolean> callback) {
        Cell cell = CellLevel.find(level, pos);
        if (cell != null) {
            callback.setReturnValue(cell.isSturdy(asState(), level, pos, direction, type));
        }
    }

    /** A second slab would fill the half that another piece already holds. */
    @Inject(method = "canBeReplaced(Lnet/minecraft/world/item/context/BlockPlaceContext;)Z", at = @At("HEAD"), cancellable = true)
    private void joinery$keepSharedSpace(BlockPlaceContext context, CallbackInfoReturnable<Boolean> callback) {
        if (CellLevel.find(context.getLevel(), context.getClickedPos()) != null) {
            callback.setReturnValue(false);
        }
    }

    /** A fence or wall standing in a quarter of a shared space is a post: it doesn't reach for the neighbours of the space. */
    @Inject(method = "updateShape", at = @At("HEAD"), cancellable = true)
    private void joinery$keepPost(LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighbourPos,
            BlockState neighbourState, RandomSource random, CallbackInfoReturnable<BlockState> callback) {
        if (joinery$isPost(level, pos, asState())) {
            callback.setReturnValue(asState());
        }
    }

    /** And a fence or wall beside the space reaches for the posts on its side of it, and for no others. A raised block isn't dropped for what is under the space. */
    @ModifyReturnValue(method = "updateShape", at = @At("RETURN"))
    private BlockState joinery$noArmTowardsPost(BlockState updated, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighbourPos, BlockState neighbourState, RandomSource random) {
        if (updated.isAir() && !asState().isAir()) {
            // A lantern on a slab in the same space stands on that slab, whatever is under the space.
            Cell cell = CellLevel.find(level, pos);
            return cell != null && !cell.host(asState()).isHeldByNeighbour() ? asState() : updated;
        }
        return direction.getAxis().isHorizontal() ? Posts.towardsPosts(updated, level, pos, direction) : updated;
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
        return CellSignals.ofSpace(signal, asState(), level, pos, direction, false);
    }

    @ModifyReturnValue(method = "getDirectSignal", at = @At("RETURN"))
    private int joinery$directSignalOfPieces(int signal, BlockGetter level, BlockPos pos, Direction direction) {
        return CellSignals.ofSpace(signal, asState(), level, pos, direction, true);
    }

    /** While redstone in shared spaces rests, a lever or button there can't be switched, whichever piece is the block in the world. */
    @Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true)
    private void joinery$leaveRestingSwitch(Level level, Player player, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> callback) {
        if (RedstoneRule.restsAt(level, hit.getBlockPos(), asState())) {
            callback.setReturnValue(InteractionResult.PASS);
        }
    }

    /** A block raised onto another piece of its space stands on that piece, whatever is under the space. */
    @ModifyReturnValue(method = "canSurvive", at = @At("RETURN"))
    private boolean joinery$standsOnPiece(boolean survives, LevelReader level, BlockPos pos) {
        if (survives || CellChanges.isAskingPiece()) {
            return survives;
        }
        Cell cell = CellLevel.find(level, pos);
        return cell != null && !cell.host(asState()).isHeldByNeighbour();
    }

    /** An explosion that takes the block in the world takes everything in its space, each piece with its own drops. */
    @WrapMethod(method = "onExplosionHit")
    private void joinery$blowUpSpace(ServerLevel level, BlockPos pos, Explosion explosion, BiConsumer<ItemStack, BlockPos> drops,
            Operation<Void> original) {
        CellChanges.explode(level, pos, explosion, drops, () -> original.call(level, pos, explosion, drops));
    }

    @Inject(method = "handleNeighborChanged", at = @At("HEAD"))
    private void joinery$piecesMayHaveLostFooting(Level level, BlockPos pos, Block block, Orientation orientation, boolean movedByPiston,
            CallbackInfo callback) {
        Cells.onNeighbourChanged(level, pos, block);
    }

    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void joinery$ageWithCopperPieces(ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo callback) {
        if (CopperParts.tickBlock(level, pos, asState())) {
            callback.cancel();
        }
    }
}

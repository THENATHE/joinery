package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.joinery.cells.CellChanges;
import com.thenathe.joinery.cells.Posts;
import com.thenathe.joinery.cells.SharePlan;
import com.thenathe.joinery.cells.SharedPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
abstract class BlockItemMixin {
    /**
     * A fence or wall placed beside a space of posts holds out an arm to the posts on its side of that space, and none
     * to a space whose posts all stand on the far side. The game would go by the block the world holds there.
     */
    @ModifyReturnValue(method = "getPlacementState", at = @At("RETURN"))
    private BlockState joinery$armsTowardsPosts(BlockState state, BlockPlaceContext context) {
        return state == null ? null : Posts.besidePosts(state, context.getLevel(), context.getClickedPos());
    }

    // A block going into a shared space takes the game's own way through "place", which is where other mods look on. The
    // hooks below put the piece where that would otherwise find or set the block in the world.

    @ModifyExpressionValue(method = "place", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/BlockItem;getPlacementState(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState joinery$plannedState(BlockState state, BlockPlaceContext context) {
        SharePlan plan = SharedPlacement.planOf(context);
        return plan == null ? state : plan.piece().state();
    }

    @Inject(method = "placeBlock", at = @At("HEAD"), cancellable = true)
    private void joinery$placePiece(BlockPlaceContext context, BlockState state, CallbackInfoReturnable<Boolean> callback) {
        SharePlan plan = SharedPlacement.planOf(context);
        if (plan != null && context.getLevel() instanceof ServerLevel level) {
            CellChanges.place(level, plan);
            callback.setReturnValue(true);
        }
    }

    @ModifyExpressionValue(method = "place", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState joinery$placedState(BlockState host, BlockPlaceContext context) {
        SharePlan plan = SharedPlacement.planOf(context);
        return plan == null ? host : plan.piece().state();
    }

    /** What an item says about its block, or puts into its chest, would go to the block in the world. */
    @ModifyExpressionValue(method = "place", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;is(Ljava/lang/Object;)Z"))
    private boolean joinery$leaveHostAlone(boolean samePlaced, BlockPlaceContext context) {
        return samePlaced && SharedPlacement.planOf(context) == null;
    }

    /** The player's own game doesn't know what comes of the click, so it hasn't played the sound yet. */
    @WrapOperation(method = "place", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;playSound(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FF)V"))
    private void joinery$playForEveryone(Level level, Entity player, BlockPos pos, Holder<SoundEvent> sound, SoundSource source,
            float volume, float pitch, Operation<Void> original, @Local(argsOnly = true) BlockPlaceContext context) {
        original.call(level, SharedPlacement.planOf(context) == null ? player : null, pos, sound, source, volume, pitch);
    }
}

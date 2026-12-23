package com.thenathe.joinery.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.joinery.cells.Cells;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.RedstoneRule;
import com.thenathe.joinery.cells.Sharing;
import com.thenathe.joinery.client.MountGhost;
import com.thenathe.joinery.client.PieceMining;
import com.thenathe.joinery.client.PlacementGhost;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
abstract class MultiPlayerGameModeMixin {
    @Shadow private int destroyDelay;

    @Shadow
    private void ensureHasSentCarriedItem() {}

    @Shadow
    public abstract void stopDestroyBlock();

    @Shadow
    public abstract boolean startDestroyBlock(BlockPos pos, Direction direction);

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void joinery$placeShared(LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> callback) {
        ensureHasSentCarriedItem();
        if (PlacementGhost.place(player, hand, hit) || MountGhost.place(player, hand, hit)) {
            callback.setReturnValue(InteractionResult.SUCCESS);
        }
    }

    @Inject(method = "startDestroyBlock", at = @At("HEAD"))
    private void joinery$aimAtPiece(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> callback) {
        PieceMining.start(pos);
    }

    /** Looking from one piece to another in the same space starts over, as it does between two blocks. */
    @Inject(method = "continueDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void joinery$aimAtAnotherPiece(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> callback) {
        if (destroyDelay == 0 && PieceMining.isAnotherPiece(pos)) {
            ensureHasSentCarriedItem();
            stopDestroyBlock();
            callback.setReturnValue(startDestroyBlock(pos, direction));
        }
    }

    @ModifyExpressionValue(method = {"startDestroyBlock", "continueDestroyBlock"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState joinery$minePiece(BlockState host, @Local(argsOnly = true) BlockPos pos) {
        return PieceMining.mined(pos, host);
    }

    @ModifyExpressionValue(method = "destroyBlock", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState joinery$breakPiece(BlockState host, @Local(argsOnly = true) BlockPos pos) {
        return PieceMining.mined(pos, host);
    }

    @WrapOperation(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean joinery$removePiece(Level level, BlockPos pos, BlockState left, int flags, Operation<Boolean> original) {
        return PieceMining.remove(pos) || original.call(level, pos, left, flags);
    }

    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void joinery$finishPiece(BlockPos pos, CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValue()) {
            PieceMining.finish(pos);
        }
    }

    @WrapOperation(method = "performUseItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;useItemOn(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult joinery$useHostOnly(BlockState state, ItemStack stack, Level level, Player player, InteractionHand hand,
            BlockHitResult hit, Operation<InteractionResult> original) {
        if (!Cells.missesHost(level, hit.getBlockPos(), hit.getLocation())) {
            return original.call(state, stack, level, player, hand, hit);
        }
        // The server uses a lever, button, pot or candle that was clicked, and sets a small repeater or comparator;
        // anything else in the space ignores the click.
        Piece piece = Cells.pieceAt(level, hit.getBlockPos(), hit.getLocation());
        boolean switched = Sharing.reactsTo(piece.state(), stack, player) || Mini.isDiode(piece) && !RedstoneRule.rests(level);
        return switched ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }
}

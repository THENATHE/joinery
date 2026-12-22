package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thenathe.joinery.cells.Cells;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.MiniRedstone;
import com.thenathe.joinery.cells.Sharing;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.CellChanges;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayerGameMode;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerGameMode.class)
abstract class ServerPlayerGameModeMixin {
    @Shadow protected ServerLevel level;

    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void joinery$settleMinedSpace(BlockPos pos, CallbackInfoReturnable<Boolean> callback) {
        Cells.onHostMined(level, pos);
    }

    @Inject(method = "abortDestroyBlock", at = @At("RETURN"))
    private void joinery$settleAbandonedSpace(BlockPos pos, int sequence, CallbackInfo callback) {
        Cells.onMiningStopped(level, pos);
    }

    @WrapOperation(method = "useItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;useItemOn(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult joinery$useHostOnly(BlockState state, ItemStack stack, Level level, Player player, InteractionHand hand,
            BlockHitResult hit, Operation<InteractionResult> original) {
        BlockPos pos = hit.getBlockPos();
        if (!Cells.missesHost(level, pos, hit.getLocation())) {
            return original.call(state, stack, level, player, hand, hit);
        }
        Piece piece = Cells.pieceAt(level, pos, hit.getLocation());
        if (Mini.isDiode(piece) && level instanceof ServerLevel serverLevel) {
            return MiniRedstone.use(serverLevel, pos, piece, player);
        }
        if (!Sharing.worksAsPiece(piece.state())) {
            return InteractionResult.PASS;
        }
        // A lever or button is switched as the block it is, whichever hand or item clicked it.
        return CellChanges.actOnPiece(level, pos, piece, () -> {
            BlockState lever = level.getBlockState(pos);
            InteractionResult used = original.call(lever, stack, level, player, hand, hit);
            boolean tryEmptyHand = used instanceof InteractionResult.TryEmptyHandInteraction && hand == InteractionHand.MAIN_HAND;
            return tryEmptyHand ? level.getBlockState(pos).useWithoutItem(level, player, hit) : used;
        });
    }
}

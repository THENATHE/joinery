package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.CellChanges;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.CellNetworking;
import com.thenathe.joinery.cells.Cells;
import com.thenathe.joinery.cells.MinedPiece;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.MiniRedstone;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.PieceMiner;
import com.thenathe.joinery.cells.Sharing;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayerGameMode.class)
abstract class ServerPlayerGameModeMixin implements PieceMiner {
    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;
    @Shadow private boolean isDestroyingBlock;
    @Shadow private boolean hasDelayedDestroy;

    /** The piece the player last said is meant, and the one of a break that is finished late, as the game keeps two places. */
    @Unique private MinedPiece joinery$mined;
    @Unique private MinedPiece joinery$delayed;
    @Unique private boolean joinery$ticking;
    @Unique private boolean joinery$finishingDelayed;
    /** The piece being taken out right now, or null when the game breaks an ordinary block. */
    @Unique private Piece joinery$breaking;
    @Unique private boolean joinery$destroyed;

    @Override
    public void joinery$mine(BlockPos pos, Piece piece) {
        joinery$mined = new MinedPiece(pos.immutable(), piece);
    }

    @Unique
    private MinedPiece joinery$meantAt(BlockPos pos, boolean delayed) {
        MinedPiece meant = delayed ? joinery$delayed : joinery$mined;
        return meant != null && meant.pos().equals(pos) ? meant : null;
    }

    @WrapOperation(method = "handleBlockBreakAction", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;attack(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;)V"))
    private void joinery$attackPiece(BlockState host, Level level, BlockPos pos, Player player, Operation<Void> original) {
        MinedPiece meant = joinery$meantAt(pos, false);
        Piece piece = meant == null ? null : meant.now(level);
        original.call(piece == null ? host : piece.state(), level, pos, player);
    }

    @WrapOperation(method = {"handleBlockBreakAction", "incrementDestroyProgress"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getDestroyProgress(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)F"))
    private float joinery$progressOnPiece(BlockState host, Player player, BlockGetter getter, BlockPos pos, Operation<Float> original) {
        // The game's tick goes on with a late break before anything else.
        MinedPiece meant = joinery$meantAt(pos, joinery$ticking && hasDelayedDestroy);
        if (meant == null) {
            return original.call(host, player, getter, pos);
        }
        Piece piece = meant.now(level);
        return piece == null ? 0 : original.call(piece.state(), player, getter, pos);
    }

    @WrapMethod(method = "tick")
    private void joinery$tick(Operation<Void> original) {
        joinery$ticking = true;
        try {
            original.call();
        } finally {
            joinery$ticking = false;
        }
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayerGameMode;destroyBlock(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean joinery$finishDelayed(ServerPlayerGameMode mode, BlockPos pos, Operation<Boolean> original) {
        joinery$finishingDelayed = true;
        try {
            return original.call(mode, pos);
        } finally {
            joinery$finishingDelayed = false;
            joinery$delayed = null;
        }
    }

    @Inject(method = "handleBlockBreakAction", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/server/level/ServerPlayerGameMode;delayedTickStart:I"))
    private void joinery$delay(CallbackInfo callback, @Local(argsOnly = true) BlockPos pos) {
        joinery$delayed = joinery$meantAt(pos, false);
    }

    /** A break that didn't happen, or not yet, has already happened on the player's screen. */
    @Inject(method = "handleBlockBreakAction", at = @At("RETURN"))
    private void joinery$showRefusedPiece(CallbackInfo callback, @Local(argsOnly = true) BlockPos pos,
            @Local(argsOnly = true) ServerboundPlayerActionPacket.Action action) {
        boolean breaks = action == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK
                || action == ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK;
        if (breaks && !joinery$destroyed && !isDestroyingBlock && level.isLoaded(pos)) {
            CellNetworking.sendSpace(player, pos);
        }
        joinery$destroyed = false;
    }

    /**
     * Breaks one piece of a shared space and leaves the rest standing. The game's own code does everything about it,
     * from the tool to the drops, with the piece in the place of the block in the world.
     */
    @WrapMethod(method = "destroyBlock")
    private boolean joinery$destroyPiece(BlockPos pos, Operation<Boolean> original) {
        MinedPiece meant = joinery$meantAt(pos, joinery$finishingDelayed);
        Cell cell = CellLevel.of(level).get(pos);
        Piece piece = meant != null ? meant.now(level) : cell == null ? null : cell.host(level.getBlockState(pos));
        if (meant != null && piece == null) {
            // Someone else took it meanwhile, and what is left isn't what this player was mining.
            return false;
        }
        joinery$breaking = cell == null || Mini.isPort(piece.state()) ? null : piece;
        try {
            joinery$destroyed = original.call(pos);
            if (joinery$destroyed && !joinery$finishingDelayed) {
                joinery$mined = null;
            }
            return joinery$destroyed;
        } finally {
            joinery$breaking = null;
        }
    }

    @ModifyExpressionValue(method = "destroyBlock", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState joinery$breakPiece(BlockState host) {
        return joinery$breaking == null ? host : joinery$breaking.state();
    }

    @ModifyExpressionValue(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private BlockEntity joinery$noBlockEntityOfHost(BlockEntity blockEntity) {
        boolean belongs = joinery$breaking == null || blockEntity == null || blockEntity.getBlockState().is(joinery$breaking.state().getBlock());
        return belongs ? blockEntity : null;
    }

    @WrapOperation(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;removeBlock(Lnet/minecraft/core/BlockPos;Z)Z"))
    private boolean joinery$removePiece(ServerLevel level, BlockPos pos, boolean movedByPiston, Operation<Boolean> original) {
        if (joinery$breaking == null) {
            return original.call(level, pos, movedByPiston);
        }
        CellChanges.removePiece(level, pos, joinery$breaking);
        return true;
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
        if (!Sharing.reactsTo(piece.state(), stack, player)) {
            return InteractionResult.PASS;
        }
        // A lever, button or flower pot is used as the block it is, whichever hand or item clicked it.
        return CellChanges.actOnPiece(level, pos, piece, () -> {
            BlockState lever = level.getBlockState(pos);
            InteractionResult used = original.call(lever, stack, level, player, hand, hit);
            boolean tryEmptyHand = used instanceof InteractionResult.TryEmptyHandInteraction && hand == InteractionHand.MAIN_HAND;
            return tryEmptyHand ? level.getBlockState(pos).useWithoutItem(level, player, hit) : used;
        });
    }
}

package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thenathe.joinery.cells.Cells;
import com.thenathe.joinery.cells.Piece;
import net.minecraft.network.protocol.game.ServerboundPickItemFromBlockPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerImplMixin {
    @Shadow public ServerPlayer player;

    /** The packet only names the space, so the server looks where the player looks to find the piece. */
    @ModifyExpressionValue(method = "handlePickItemFromBlock",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState joinery$pickPiece(BlockState host, ServerboundPickItemFromBlockPacket packet) {
        if (player.pick(player.blockInteractionRange() + 1, 1, false) instanceof BlockHitResult hit && hit.getBlockPos().equals(packet.pos())) {
            Piece piece = Cells.pieceAt(player.level(), packet.pos(), hit.getLocation());
            return piece == null ? host : piece.state();
        }
        return host;
    }
}

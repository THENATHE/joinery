package com.thenathe.joinery.cells.mixin;

import com.thenathe.joinery.cells.CellNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerChunkSender.class)
abstract class PlayerChunkSenderMixin {
    @Inject(method = "sendChunk", at = @At("RETURN"))
    private static void joinery$sendCells(ServerGamePacketListenerImpl connection, ServerLevel level, LevelChunk chunk, CallbackInfo callback) {
        CellNetworking.sendChunk(connection.player, level, chunk.getPos());
    }
}

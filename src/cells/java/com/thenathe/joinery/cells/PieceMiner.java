package com.thenathe.joinery.cells;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/** Added to what the server keeps for each player about mining: which piece of a shared space the player means. */
public interface PieceMiner {
    void joinery$mine(BlockPos pos, Piece piece);

    static PieceMiner of(ServerPlayer player) {
        return (PieceMiner) player.gameMode;
    }
}

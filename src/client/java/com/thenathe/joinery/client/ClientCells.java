package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.CellNetworking;
import com.thenathe.joinery.cells.CellStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** The shared cells the server has sent for the loaded chunks. */
final class ClientCells {
    private ClientCells() {}

    /** Safe from any thread: chunk building asks this for each block it draws. */
    static Cell get(BlockPos pos) {
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? null : CellLevel.of(level).get(pos);
    }

    static void update(CellNetworking.Update update) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        CellLevel.of(level).put(update.pos().asLong(), update.cell().orElse(null));
        // The block's own update follows at the end of the server's tick; taking it now keeps the two in step.
        level.setServerVerifiedBlockState(update.pos(), update.host(), Block.UPDATE_ALL | Block.UPDATE_KNOWN_SHAPE);
        refresh(level, update.pos());
    }

    static void load(CellNetworking.ChunkCells chunk) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        CellStore store = CellLevel.of(level);
        store.removeChunk(chunk.chunk());
        chunk.cells().forEach(placed -> {
            store.put(placed.pos().asLong(), placed.cell());
            refresh(level, placed.pos());
        });
    }

    static void unload(ClientLevel level, ChunkPos chunk) {
        CellLevel.of(level).removeChunk(chunk);
    }

    private static void refresh(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        level.getChunkSource().getLightEngine().checkBlock(pos);
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_IMMEDIATE);
    }
}

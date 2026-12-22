package com.thenathe.joinery.cells;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Several blocks in one block space. */
public final class Cells implements ModInitializer {
    /** Spaces whose host was taken by something other than a player mining it, handled when the tick ends. */
    private static final Map<ServerLevel, Set<BlockPos>> ORPHANED = new HashMap<>();
    /** Spaces beside which something changed, whose pieces are looked at when the tick ends. */
    private static final Map<ServerLevel, Set<BlockPos>> DISTURBED = new HashMap<>();
    /** Spaces that were just loaded with a piece in them that gives light. */
    private static final Map<ServerLevel, Set<BlockPos>> LOADED_LIGHTS = new HashMap<>();

    @Override
    public void onInitialize() {
        CellStorage.register();
        CellNetworking.register();
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> CellStorage.load(level, chunk));
        // After the line above: small redstone looks at the cells of a chunk once they are loaded.
        MiniRedstone.register();
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> CellLevel.of(level).removeChunk(chunk.getPos()));
        ServerTickEvents.END_LEVEL_TICK.register(Cells::settleOrphans);
        ServerTickEvents.END_LEVEL_TICK.register(Cells::lightLoaded);
        ServerTickEvents.END_LEVEL_TICK.register(SharedTorches::tick);
        ServerTickEvents.END_LEVEL_TICK.register(CopperParts::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ORPHANED.clear();
            DISTURBED.clear();
            LOADED_LIGHTS.clear();
        });
    }

    private static void settleOrphans(ServerLevel level) {
        Set<BlockPos> orphaned = ORPHANED.remove(level);
        if (orphaned != null) {
            List.copyOf(orphaned).forEach(pos -> CellChanges.hostRemoved(level, pos));
        }
        Set<BlockPos> disturbed = DISTURBED.remove(level);
        if (disturbed != null) {
            disturbed.stream().filter(level::isLoaded).forEach(pos -> CellChanges.dropUnsupported(level, pos));
        }
    }

    static void lightWhenLoaded(ServerLevel level, BlockPos pos) {
        LOADED_LIGHTS.computeIfAbsent(level, key -> new LinkedHashSet<>()).add(pos);
    }

    /**
     * A chunk whose light is worked out from nothing, such as when a light mod was added or taken away, only has the
     * light of its blocks. A lantern beside one of them is lit again here.
     */
    private static void lightLoaded(ServerLevel level) {
        Set<BlockPos> loaded = LOADED_LIGHTS.remove(level);
        if (loaded == null) {
            return;
        }
        for (BlockPos pos : loaded) {
            if (level.isLoaded(pos) && level.getBrightness(LightLayer.BLOCK, pos)
                    < CellLevel.lightAt(level, pos.asLong(), level.getBlockState(pos).getLightEmission())) {
                level.getChunkSource().getLightEngine().checkBlock(pos);
            }
        }
    }

    /**
     * Something changed beside a block. In a shared space a piece may have lost the floor or wall that held it, or a
     * torch may have to switch; the game only asks that of the block in the world.
     */
    public static void onNeighbourChanged(Level level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel && CellLevel.of(level).get(pos) != null) {
            DISTURBED.computeIfAbsent(serverLevel, key -> new LinkedHashSet<>()).add(pos.immutable());
            SharedTorches.look(serverLevel, pos);
        }
    }

    /** Every block change in a loaded chunk on the server passes through here. */
    public static void onBlockChanged(ServerLevel level, BlockPos pos, BlockState before, BlockState after) {
        if (CellChanges.losesHost(CellLevel.of(level), pos, before, after)) {
            ORPHANED.computeIfAbsent(level, key -> new LinkedHashSet<>()).add(pos.immutable());
        }
    }

    /** A player has just mined the host, so the rest of the space is settled at once rather than a tick later. */
    public static void onHostMined(ServerLevel level, BlockPos pos) {
        Set<BlockPos> orphaned = ORPHANED.get(level);
        if (orphaned != null && orphaned.remove(pos)) {
            CellChanges.hostRemoved(level, pos);
        }
    }

    public static void onMiningStopped(ServerLevel level, BlockPos pos) {
        CellChanges.settle(level, pos);
    }

    /** The piece at a point on a block's surface, or null when the space isn't shared. */
    public static Piece pieceAt(Level level, BlockPos pos, Vec3 hit) {
        Cell cell = CellLevel.find(level, pos);
        return cell == null ? null : cell.pieceAt(level.getBlockState(pos), hit.subtract(pos.getX(), pos.getY(), pos.getZ()));
    }

    /** True when a click landed on a piece other than the host, so the host must not react to it. */
    public static boolean missesHost(Level level, BlockPos pos, Vec3 hit) {
        Piece piece = pieceAt(level, pos, hit);
        return piece != null && !piece.equals(CellLevel.of(level).get(pos).host(level.getBlockState(pos)));
    }
}

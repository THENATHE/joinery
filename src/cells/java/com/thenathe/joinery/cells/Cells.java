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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Several blocks in one block space. */
public final class Cells implements ModInitializer {
    /** Spaces whose host is gone, handled when the tick ends. */
    private static final Map<ServerLevel, Set<BlockPos>> ORPHANED = new HashMap<>();
    /** Spaces beside which something changed, whose pieces are looked at when the tick ends. */
    private static final Map<ServerLevel, Set<BlockPos>> DISTURBED = new HashMap<>();
    /** Spaces that were just loaded. */
    private static final Map<ServerLevel, Set<BlockPos>> LOADED = new HashMap<>();

    /** Where a port was put down or loaded, which is taken away again if there is no space behind it. */
    private static final Map<ServerLevel, Set<BlockPos>> PORTS = new HashMap<>();

    @Override
    public void onInitialize() {
        CellStorage.register();
        CellNetworking.register();
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> CellStorage.load(level, chunk));
        // After the line above, and the rule before the waits of small redstone, which need their surroundings awake.
        RedstoneRule.register();
        // Small redstone looks at the cells of a chunk once they are loaded.
        MiniRedstone.register();
        ServerChunkEvents.CHUNK_UNLOAD.register(CellStorage::unload);
        // A chunk comes and goes without any of its blocks changing, and not at the very moment the game says so.
        ServerTickEvents.START_SERVER_TICK.register(server -> CellStore.changed());
        ServerTickEvents.END_LEVEL_TICK.register(Cells::settleOrphans);
        ServerTickEvents.END_LEVEL_TICK.register(Cells::removeStrayPorts);
        ServerTickEvents.END_LEVEL_TICK.register(Cells::lookAtLoaded);
        ServerTickEvents.END_LEVEL_TICK.register(SharedTorches::tick);
        ServerTickEvents.END_LEVEL_TICK.register(CopperParts::tick);
        // After everything above that changes spaces.
        ServerTickEvents.END_LEVEL_TICK.register(CellStorage::write);
        ServerLifecycleEvents.BEFORE_SAVE.register((server, flush, force) -> server.getAllLevels().forEach(CellStorage::write));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ORPHANED.clear();
            DISTURBED.clear();
            LOADED.clear();
            PORTS.clear();
        });
    }

    private static void settleOrphans(ServerLevel level) {
        Set<BlockPos> orphaned = ORPHANED.remove(level);
        if (orphaned != null) {
            orphaned.stream().filter(level::isLoaded).forEach(pos -> CellChanges.hostRemoved(level, pos));
        }
        Set<BlockPos> disturbed = DISTURBED.remove(level);
        if (disturbed != null) {
            disturbed.stream().filter(level::isLoaded).forEach(pos -> CellChanges.dropUnsupported(level, pos));
        }
    }

    static void loaded(ServerLevel level, BlockPos pos) {
        LOADED.computeIfAbsent(level, key -> new LinkedHashSet<>()).add(pos);
    }

    private static void lookAtLoaded(ServerLevel level) {
        Set<BlockPos> loaded = LOADED.remove(level);
        if (loaded != null) {
            loaded.stream().filter(level::isLoaded).forEach(pos -> {
                light(level, pos);
                ButtonWaits.loaded(level, pos);
                CellChanges.freeDust(level, pos);
            });
        }
    }

    /**
     * A chunk whose light is worked out from nothing, such as when a light mod was added or taken away, only has the
     * light of its blocks. A lantern beside one of them is lit again here.
     */
    private static void light(ServerLevel level, BlockPos pos) {
        int wanted = CellLevel.lightAt(level, pos.asLong(), level.getBlockState(pos).getLightEmission());
        if (wanted > 0 && level.getBrightness(LightLayer.BLOCK, pos) < wanted) {
            level.getChunkSource().getLightEngine().checkBlock(pos);
        }
    }

    /**
     * Something changed beside a block. In a shared space a piece may have lost the floor or wall that held it, or a
     * torch may have to switch; the game only asks that of the block in the world.
     */
    public static void onNeighbourChanged(Level level, BlockPos pos, Block changed) {
        Cell cell = level instanceof ServerLevel ? CellLevel.of(level).get(pos) : null;
        if (cell != null) {
            ServerLevel serverLevel = (ServerLevel) level;
            // Nothing stands on dust, and what else is in a space with a port tells of its own changes.
            if (!(changed instanceof RedstoneWireBlock) && !(changed instanceof PortBlock)) {
                disturb(serverLevel, pos);
            }
            for (Piece part : cell.parts()) {
                if (Sharing.isTorch(part.state())) {
                    SharedTorches.look(serverLevel, pos);
                    return;
                }
            }
        }
    }

    /** The pieces of a space may have lost their footing. */
    static void disturb(ServerLevel level, BlockPos pos) {
        if (CellLevel.of(level).get(pos) != null) {
            DISTURBED.computeIfAbsent(level, key -> new LinkedHashSet<>()).add(pos.immutable());
        }
    }

    /** Every block change in a loaded chunk on the server passes through here. */
    public static void onBlockChanged(ServerLevel level, BlockPos pos, BlockState before, BlockState after) {
        if (CellChanges.losesHost(CellLevel.of(level), pos, before, after)) {
            orphan(level, pos);
        } else if (Mini.isPort(after) && CellLevel.of(level).get(pos) == null) {
            portPlaced(level, pos);
        }
    }

    static void portPlaced(ServerLevel level, BlockPos pos) {
        PORTS.computeIfAbsent(level, key -> new LinkedHashSet<>()).add(pos.immutable());
    }

    private static void removeStrayPorts(ServerLevel level) {
        Set<BlockPos> ports = PORTS.remove(level);
        if (ports != null) {
            ports.stream().filter(pos -> level.isLoaded(pos) && CellLevel.of(level).get(pos) == null && Mini.isPort(level.getBlockState(pos)))
                    .forEach(pos -> level.removeBlock(pos, false));
        }
    }

    /** A space has lost its host, or was loaded without one. */
    static void orphan(ServerLevel level, BlockPos pos) {
        ORPHANED.computeIfAbsent(level, key -> new LinkedHashSet<>()).add(pos.immutable());
    }

    /** Whether a frame or painting can hang from the block at a place, or from any piece of the space there. */
    public static boolean isSolid(Level level, BlockPos pos) {
        BlockState host = level.getBlockState(pos);
        Cell cell = CellLevel.find(level, pos);
        return cell == null ? host.isSolid() : cell.pieces(host).stream().anyMatch(piece -> piece.state().isSolid());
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

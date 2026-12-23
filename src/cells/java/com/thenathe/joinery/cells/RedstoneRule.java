package com.thenathe.joinery.cells;

import com.thenathe.joinery.config.ServerSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * The master rule for redstone in shared spaces. While it is off, what is already built rests: it gives no signal,
 * takes none and can't be switched, but every piece keeps the state it had, waits included, and goes on from there.
 *
 * <p>Signals stop and start by themselves, because each place that gives one asks {@link #rests}. What this class adds
 * is telling the blocks around, once for each chunk, so nothing stays lit from a source that rests. A chunk remembers
 * which way its surroundings were told last: the rule may be changed while the chunk, or the world, isn't loaded.
 */
public final class RedstoneRule {
    /** Chunks whose surroundings still have to hear of a change. One where redstone doesn't run yet waits until it does. */
    private static final Map<ServerLevel, Set<ChunkPos>> UNTOLD = new HashMap<>();

    private RedstoneRule() {}

    static void register() {
        ServerSettings.whenRedstoneChanges(RedstoneRule::changed);
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
            if (CellStorage.isResting(chunk) != rests(level) && !redstoneIn(level, chunk).isEmpty()) {
                untold(level).add(chunk.getPos());
            }
        });
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> untold(level).remove(chunk.getPos()));
        ServerTickEvents.END_LEVEL_TICK.register(RedstoneRule::tellChunks);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> UNTOLD.clear());
    }

    private static Set<ChunkPos> untold(ServerLevel level) {
        return UNTOLD.computeIfAbsent(level, key -> new LinkedHashSet<>());
    }

    public static boolean rests(Object level) {
        return level instanceof Level loaded && !ServerSettings.in(loaded).redstonePieces;
    }

    /**
     * Whether a lever, button or torch that is the block in the world rests as well. It does in a shared space, where
     * it is by chance that block and not one of the pieces beside it. One that stands alone is the game's.
     */
    public static boolean restsAt(Level level, BlockPos pos, BlockState state) {
        return rests(level) && (Sharing.worksAsPiece(state) || Sharing.isTorch(state)) && CellLevel.of(level).get(pos) != null;
    }

    private static void changed() {
        UNTOLD.forEach((level, chunks) -> chunks.addAll(CellLevel.of(level).chunks()));
    }

    /** The spaces with redstone in a chunk. While that is loaded, the level would wait for ever to be asked about its blocks. */
    private static List<BlockPos> redstoneIn(ServerLevel level, LevelChunk chunk) {
        List<BlockPos> spaces = new ArrayList<>();
        CellLevel.of(level).forEachIn(chunk.getPos(), (pos, cell) -> {
            if (Sharing.isRedstone(chunk.getBlockState(pos)) || cell.parts().stream().anyMatch(part -> Sharing.isRedstone(part.state()))) {
                spaces.add(pos);
            }
        });
        return spaces;
    }

    private static void tellChunks(ServerLevel level) {
        Set<ChunkPos> untold = untold(level);
        if (untold.isEmpty()) {
            return;
        }
        for (ChunkPos pos : List.copyOf(untold)) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
            if (chunk != null && !level.shouldTickBlocksAt(pos.pack())) {
                continue;
            }
            untold.remove(pos);
            if (chunk != null) {
                CellStorage.setResting(chunk, rests(level));
                tellAround(level, redstoneIn(level, chunk));
            }
        }
    }

    private static void tellAround(ServerLevel level, List<BlockPos> spaces) {
        spaces.forEach(pos -> {
            MiniRedstone.touched(level, pos);
            SharedTorches.look(level, pos);
        });
        // A line of many spaces has most of its surroundings in common, so each block is only told once.
        Set<BlockPos> around = new LinkedHashSet<>();
        for (BlockPos pos : spaces) {
            MiniRedstone.turnRedstoneBeside(level, pos);
            around.add(pos);
            for (Direction side : Direction.values()) {
                BlockPos beside = pos.relative(side);
                around.add(beside);
                if (level.getBlockState(beside).isRedstoneConductor(level, beside)) {
                    for (Direction onward : Direction.values()) {
                        around.add(beside.relative(onward));
                    }
                }
            }
        }
        around.stream().filter(level::isLoaded).forEach(pos -> level.neighborChanged(pos, Mini.port(), null));
    }
}

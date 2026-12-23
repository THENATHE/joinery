package com.thenathe.joinery.cells;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;

/** Positions sorted by the chunk they are in, so a question about one chunk doesn't go through the whole level. */
final class ChunkIndex {
    private final Map<Long, Set<Long>> chunks = new ConcurrentHashMap<>();

    private static long chunkOf(long pos) {
        return ChunkPos.pack(SectionPos.blockToSectionCoord(BlockPos.getX(pos)), SectionPos.blockToSectionCoord(BlockPos.getZ(pos)));
    }

    void set(long pos, boolean present) {
        if (present) {
            chunks.compute(chunkOf(pos), (chunk, known) -> {
                Set<Long> positions = known == null ? ConcurrentHashMap.newKeySet() : known;
                positions.add(pos);
                return positions;
            });
        } else {
            chunks.computeIfPresent(chunkOf(pos), (chunk, positions) -> {
                positions.remove(pos);
                return positions.isEmpty() ? null : positions;
            });
        }
    }

    List<ChunkPos> chunks() {
        return chunks.keySet().stream().map(ChunkPos::unpack).toList();
    }

    Set<Long> in(ChunkPos chunk) {
        return chunks.getOrDefault(ChunkPos.pack(chunk.x(), chunk.z()), Set.of());
    }

    /** True when any chunk that comes within a distance of a block holds a position. May say yes too often. */
    boolean mayHaveNear(BlockPos pos, int distance) {
        if (chunks.isEmpty()) {
            return false;
        }
        int lastX = SectionPos.blockToSectionCoord(pos.getX() + distance);
        int lastZ = SectionPos.blockToSectionCoord(pos.getZ() + distance);
        for (int x = SectionPos.blockToSectionCoord(pos.getX() - distance); x <= lastX; x++) {
            for (int z = SectionPos.blockToSectionCoord(pos.getZ() - distance); z <= lastZ; z++) {
                if (chunks.containsKey(ChunkPos.pack(x, z))) {
                    return true;
                }
            }
        }
        return false;
    }
}

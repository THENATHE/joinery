package com.thenathe.joinery.cells;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;

/**
 * The shared cells of one level's loaded chunks. Collision, light and drawing ask about every block they touch, so
 * a small bit table answers "no cell here" without a map lookup. Bits are never cleared: a stale one only costs the
 * lookup it would have saved.
 */
public final class CellStore {
    private static final int FILTER_BITS = 1 << 18;

    private final Map<Long, Cell> cells = new ConcurrentHashMap<>();
    private final AtomicLongArray filter = new AtomicLongArray(FILTER_BITS / 64);
    private final Set<Long> aging = ConcurrentHashMap.newKeySet();
    private final Set<Long> copper = ConcurrentHashMap.newKeySet();
    private final Set<Long> torches = ConcurrentHashMap.newKeySet();
    /** Set while this mod itself changes a host block, so the change isn't taken for someone else's. */
    boolean changing;

    private static int bit(long pos) {
        return (int) HashCommon.mix(pos) & FILTER_BITS - 1;
    }

    public Cell get(long pos) {
        int bit = bit(pos);
        return (filter.get(bit >> 6) & 1L << bit) == 0 ? null : cells.get(pos);
    }

    public Cell get(BlockPos pos) {
        return get(pos.asLong());
    }

    /** Stores a cell, or forgets the position when the cell is null or plain. */
    public void put(long pos, Cell cell) {
        if (cell == null || cell.isPlain()) {
            cells.remove(pos);
            aging.remove(pos);
            copper.remove(pos);
            torches.remove(pos);
            return;
        }
        cells.put(pos, cell);
        if (cell.parts().stream().anyMatch(CopperParts::ages)) {
            aging.add(pos);
        } else {
            aging.remove(pos);
        }
        if (cell.parts().stream().anyMatch(CopperParts::isCopper)) {
            copper.add(pos);
        } else {
            copper.remove(pos);
        }
        if (cell.parts().stream().anyMatch(part -> Sharing.isTorch(part.state()))) {
            torches.add(pos);
        } else {
            torches.remove(pos);
        }
        int bit = bit(pos);
        filter.getAndUpdate(bit >> 6, word -> word | 1L << bit);
    }

    /** Where copper waits to age in a piece the game itself doesn't tick. */
    Set<Long> aging() {
        return aging;
    }

    /** Where a redstone torch shares a space without being the block in the world. */
    Set<Long> torches() {
        return torches;
    }

    /** True when a piece the game doesn't see as a block is copper that counts for the ageing of copper at this place. */
    boolean hasCopperPieceNear(BlockPos pos) {
        for (long packed : copper) {
            if (BlockPos.of(packed).distManhattan(pos) <= CopperParts.REACH) {
                return true;
            }
        }
        return false;
    }

    public void forEachIn(ChunkPos chunk, BiConsumer<BlockPos, Cell> action) {
        cells.forEach((packed, cell) -> {
            if (SectionPos.blockToSectionCoord(BlockPos.getX(packed)) == chunk.x()
                    && SectionPos.blockToSectionCoord(BlockPos.getZ(packed)) == chunk.z()) {
                action.accept(BlockPos.of(packed), cell);
            }
        });
    }

    public void removeChunk(ChunkPos chunk) {
        forEachIn(chunk, (pos, cell) -> put(pos.asLong(), null));
    }
}

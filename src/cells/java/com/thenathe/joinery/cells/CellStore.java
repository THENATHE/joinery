package com.thenathe.joinery.cells;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/**
 * The shared cells of one level's loaded chunks. Collision, light and drawing ask about every block they touch, so
 * a small bit table answers "no cell here" without a map lookup. Bits are never cleared: a stale one only costs the
 * lookup it would have saved.
 */
public final class CellStore {
    private static final int FILTER_BITS = 1 << 18;
    private static final long NOWHERE = Long.MIN_VALUE;

    private final Map<Long, Cell> cells = new ConcurrentHashMap<>();
    private final ChunkIndex byChunk = new ChunkIndex();
    private final AtomicLongArray filter = new AtomicLongArray(FILTER_BITS / 64);
    private final Set<Long> aging = ConcurrentHashMap.newKeySet();
    private final ChunkIndex copper = new ChunkIndex();
    private final ChunkIndex signals = new ChunkIndex();
    private final ChunkIndex lines = new ChunkIndex();
    private final ChunkIndex observers = new ChunkIndex();
    private final Set<Long> torches = ConcurrentHashMap.newKeySet();
    /** Where this mod itself is changing a host block, so the change isn't taken for someone else's. */
    long changing = NOWHERE;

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
            byChunk.set(pos, false);
            aging.remove(pos);
            copper.set(pos, false);
            signals.set(pos, false);
            lines.set(pos, false);
            observers.set(pos, false);
            torches.remove(pos);
            return;
        }
        cells.put(pos, cell);
        byChunk.set(pos, true);
        copper.set(pos, cell.parts().stream().anyMatch(CopperParts::isCopper));
        signals.set(pos, cell.parts().stream().anyMatch(part -> part.state().isSignalSource() && !Mini.is(part)));
        lines.set(pos, cell.parts().stream().anyMatch(Mini::isWire));
        observers.set(pos, cell.parts().stream().anyMatch(Mini::isObserver));
        note(aging, pos, cell.parts().stream().anyMatch(CopperParts::ages));
        note(torches, pos, cell.parts().stream().anyMatch(part -> Sharing.isTorch(part.state())));
        int bit = bit(pos);
        filter.getAndUpdate(bit >> 6, word -> word | 1L << bit);
    }

    private static void note(Set<Long> positions, long pos, boolean present) {
        if (present) {
            positions.add(pos);
        } else {
            positions.remove(pos);
        }
    }

    /** Where copper waits to age in a piece the game itself doesn't tick. */
    Set<Long> aging() {
        return aging;
    }

    /** Where a redstone torch shares a space without being the block in the world. */
    Set<Long> torches() {
        return torches;
    }

    /** True when a piece the game doesn't see as a block may be copper that counts for the ageing of copper at this place. */
    boolean mayHaveCopperNear(BlockPos pos) {
        return copper.mayHaveNear(pos, CopperParts.REACH);
    }

    /** True when a lever, button or torch that isn't the block in the world may power dust at this place. */
    boolean mayHaveSignalsNear(BlockPos pos) {
        return signals.mayHaveNear(pos, CellSignals.REACH);
    }

    /** True when a line of Joinery's own may be joined to the game's dust at this place over the edge of a block. */
    public boolean mayHaveLinesNear(BlockPos pos) {
        return lines.mayHaveNear(pos, 1);
    }

    /** True when a small observer may see a change at this place, or give its pulse to it. */
    boolean mayHaveObserversNear(BlockPos pos) {
        return observers.mayHaveNear(pos, 1);
    }

    /** The spaces that have a line of Joinery's own in them. */
    List<BlockPos> withLines() {
        return cells.entrySet().stream().filter(entry -> entry.getValue().parts().stream().anyMatch(Mini::isWire))
                .map(entry -> BlockPos.of(entry.getKey())).toList();
    }

    public void forEachIn(ChunkPos chunk, BiConsumer<BlockPos, Cell> action) {
        for (long packed : byChunk.in(chunk)) {
            Cell cell = cells.get(packed);
            if (cell != null) {
                action.accept(BlockPos.of(packed), cell);
            }
        }
    }

    public void removeChunk(ChunkPos chunk) {
        forEachIn(chunk, (pos, cell) -> put(pos.asLong(), null));
    }
}

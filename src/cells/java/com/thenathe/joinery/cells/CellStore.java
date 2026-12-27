package com.thenathe.joinery.cells;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The shared cells of one level's loaded chunks. Collision, light and drawing ask about every block they touch, so
 * a small bit table answers "no cell here" without a map lookup. Bits are never cleared: a stale one only costs the
 * lookup it would have saved.
 */
public final class CellStore {
    private static final int FILTER_BITS = 1 << 18;
    private static final int MOST_FENCES = 4096;
    private static final int LAST_FENCES = 1 << 10;
    private static final long NOWHERE = Long.MIN_VALUE;
    private static final AtomicInteger CHANGES = new AtomicInteger();

    /** By {@link #key}. */
    private final Map<Long, Cell> cells = new ConcurrentHashMap<>();
    private final ChunkIndex byChunk = new ChunkIndex();
    private final AtomicLongArray filter = new AtomicLongArray(FILTER_BITS / 64);
    private final Set<Long> aging = ConcurrentHashMap.newKeySet();
    private final NearIndex copper = new NearIndex();
    private final NearIndex signals = new NearIndex();
    private final NearIndex lines = new NearIndex();
    private final NearIndex observers = new NearIndex();
    private final NearIndex posts = new NearIndex();
    private final ChunkIndex torches = new ChunkIndex();
    /** The shapes of ordinary fences with posts around them, by {@link #key}. */
    private final Map<Long, Railed> fences = new ConcurrentHashMap<>();
    private final Fence[] lastFences = new Fence[LAST_FENCES];
    private final MiniNet net = new MiniNet(this);
    /** Where this mod itself is changing a host block, so the change isn't taken for someone else's. */
    long changing = NOWHERE;

    /** What a position is kept under. Packed positions that lie near each other share their hashes; mixed, each is still unique. */
    private static long key(long pos) {
        return HashCommon.mix(pos);
    }

    private static int bit(long key) {
        return (int) key & FILTER_BITS - 1;
    }

    public Cell get(long pos) {
        long key = key(pos);
        int bit = bit(key);
        return (filter.get(bit >> 6) & 1L << bit) == 0 ? null : cells.get(key);
    }

    public Cell get(BlockPos pos) {
        return get(pos.asLong());
    }

    /**
     * What an ordinary fence at a place was last found to be: its shapes with rails, or none where no posts are near.
     * It holds while the count of changes stands at what it was then.
     */
    record Fence(long place, BlockState state, int changes, Railed railed) {}

    /** The last answer kept under the hash of a place, which may be that of another place. */
    Fence fence(long place) {
        return lastFences[(int) key(place) & LAST_FENCES - 1];
    }

    void keep(Fence fence) {
        lastFences[(int) key(fence.place) & LAST_FENCES - 1] = fence;
    }

    /** The shapes kept for an ordinary fence, or null. Whoever asks sees to it that they are still right. */
    Railed besidePosts(BlockPos pos) {
        return fences.get(key(pos.asLong()));
    }

    void keepBesidePosts(BlockPos pos, Railed railed) {
        if (fences.size() >= MOST_FENCES) {
            fences.clear();
        }
        fences.put(key(pos.asLong()), railed);
    }

    /**
     * How many changes to blocks and shared spaces all worlds have seen, the client's and the server's alike. What was
     * worked out from the surroundings of a place still holds while this stands still.
     */
    static int changes() {
        return CHANGES.get();
    }

    /** To be called once a block or a chunk has changed, never before. */
    public static void changed() {
        CHANGES.incrementAndGet();
    }

    /** Stores a cell, or forgets the position when the cell is null or plain. */
    public void put(long pos, Cell cell) {
        try {
            keep(pos, cell);
        } finally {
            changed();
        }
    }

    private void keep(long pos, Cell cell) {
        if (cell == null || cell.isPlain()) {
            if (cells.remove(key(pos)) != null) {
                net.changed(pos);
            }
            byChunk.set(pos, false);
            aging.remove(pos);
            copper.set(pos, false);
            signals.set(pos, false);
            lines.set(pos, false);
            observers.set(pos, false);
            posts.set(pos, false);
            torches.set(pos, false);
            return;
        }
        Cell before = cells.put(key(pos), cell);
        if (before != null && hasSameBlocks(before, cell)) {
            // Only a strength or a switch has changed, and the lists below don't go by those.
            net.switched(pos, cell);
            return;
        }
        net.changed(pos);
        byChunk.set(pos, true);
        copper.set(pos, cell.parts().stream().anyMatch(CopperParts::isCopper));
        signals.set(pos, cell.parts().stream().anyMatch(part -> part.state().isSignalSource() && !Mini.is(part)));
        lines.set(pos, cell.parts().stream().anyMatch(Mini::isWire));
        observers.set(pos, cell.parts().stream().anyMatch(Mini::isObserver));
        posts.set(pos, cell.hasHostInQuarter() || cell.parts().stream().anyMatch(Posts::isPost));
        note(aging, pos, cell.parts().stream().anyMatch(CopperParts::ages));
        torches.set(pos, cell.parts().stream().anyMatch(part -> Sharing.isTorch(part.state())));
        int bit = bit(key(pos));
        filter.getAndUpdate(bit >> 6, word -> word | 1L << bit);
    }

    private static boolean hasSameBlocks(Cell one, Cell other) {
        List<Piece> pieces = one.parts();
        if (pieces.size() != other.parts().size() || !one.hasHostWhere(other)) {
            return false;
        }
        for (int index = 0; index < pieces.size(); index++) {
            Piece piece = pieces.get(index);
            Piece same = other.parts().get(index);
            if (piece.state().getBlock() != same.state().getBlock() || piece.dx() != same.dx() || piece.dy() != same.dy() || piece.dz() != same.dz()
                    || piece.on() != same.on()) {
                return false;
            }
        }
        return true;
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
    ChunkIndex torches() {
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

    /** True when a fence, pane or wall in a quarter may be joined to an ordinary one at this place. */
    public boolean mayHavePostsNear(BlockPos pos) {
        return posts.mayHaveNear(pos, 1);
    }

    /** What the small redstone here is joined to. */
    MiniNet net() {
        return net;
    }

    /** The chunks with a shared space in them. */
    List<ChunkPos> chunks() {
        return byChunk.chunks();
    }

    public void forEachIn(ChunkPos chunk, BiConsumer<BlockPos, Cell> action) {
        for (long packed : byChunk.in(chunk)) {
            Cell cell = get(packed);
            if (cell != null) {
                action.accept(BlockPos.of(packed), cell);
            }
        }
    }

    public void removeChunk(ChunkPos chunk) {
        forEachIn(chunk, (pos, cell) -> put(pos.asLong(), null));
    }
}

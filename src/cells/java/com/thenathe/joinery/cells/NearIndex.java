package com.thenathe.joinery.cells;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLongArray;
import net.minecraft.core.BlockPos;

/**
 * Positions sorted by the cube of four blocks they are in, for asking whether there may be one within a block or two. All of
 * the game's own dust asks that each time it works out its strength, and a chunk is far too coarse an answer for it.
 * As in {@link CellStore}, a small bit table spares most questions the map, and its bits are never cleared.
 */
final class NearIndex {
    private static final int SHIFT = 2;
    private static final int FILTER_BITS = 1 << 16;

    private final Map<Long, Set<Long>> cubes = new ConcurrentHashMap<>();
    private final AtomicLongArray filter = new AtomicLongArray(FILTER_BITS / 64);

    /** A cube by its place in the grid of cubes, mixed because packed places near each other share their hashes. */
    private static long cube(int x, int y, int z) {
        return HashCommon.mix(BlockPos.asLong(x, y, z));
    }

    private static int bit(long cube) {
        return (int) cube & FILTER_BITS - 1;
    }

    void set(long pos, boolean present) {
        long cube = cube(BlockPos.getX(pos) >> SHIFT, BlockPos.getY(pos) >> SHIFT, BlockPos.getZ(pos) >> SHIFT);
        if (present) {
            cubes.compute(cube, (key, known) -> {
                Set<Long> positions = known == null ? ConcurrentHashMap.newKeySet() : known;
                positions.add(pos);
                return positions;
            });
            int bit = bit(cube);
            filter.getAndUpdate(bit >> 6, word -> word | 1L << bit);
        } else {
            cubes.computeIfPresent(cube, (key, positions) -> {
                positions.remove(pos);
                return positions.isEmpty() ? null : positions;
            });
        }
    }

    /** True when any cube that comes within a distance of a block holds a position. May say yes too often. */
    boolean mayHaveNear(BlockPos pos, int distance) {
        if (cubes.isEmpty()) {
            return false;
        }
        int lastX = pos.getX() + distance >> SHIFT;
        int lastY = pos.getY() + distance >> SHIFT;
        int lastZ = pos.getZ() + distance >> SHIFT;
        for (int x = pos.getX() - distance >> SHIFT; x <= lastX; x++) {
            for (int y = pos.getY() - distance >> SHIFT; y <= lastY; y++) {
                for (int z = pos.getZ() - distance >> SHIFT; z <= lastZ; z++) {
                    long cube = cube(x, y, z);
                    int bit = bit(cube);
                    if ((filter.get(bit >> 6) & 1L << bit) != 0 && cubes.containsKey(cube)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}

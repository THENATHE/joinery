package com.thenathe.joinery.cells;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

/**
 * The waiting list for quarter-size repeaters and comparators. The game's own scheduled ticks belong to the block in
 * the world, and several small pieces share one of those, so they wait here instead. Nothing of it is saved: when a
 * chunk loads, its small repeaters and comparators are simply checked again.
 *
 * @param <K> what waits
 */
public final class MiniTicks<K> {
    private final TreeMap<Long, List<K>> byTime = new TreeMap<>();
    private final Set<K> waiting = new HashSet<>();

    public boolean isWaiting(K key) {
        return waiting.contains(key);
    }

    public void schedule(K key, long time) {
        if (waiting.add(key)) {
            byTime.computeIfAbsent(time, at -> new ArrayList<>()).add(key);
        }
    }

    /** Everything due at or before the given time, in the order it was scheduled. */
    public List<K> takeDue(long now) {
        List<K> due = new ArrayList<>();
        while (!byTime.isEmpty() && byTime.firstKey() <= now) {
            due.addAll(byTime.pollFirstEntry().getValue());
        }
        waiting.removeAll(due);
        return due;
    }
}

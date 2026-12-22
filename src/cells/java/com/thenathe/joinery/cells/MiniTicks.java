package com.thenathe.joinery.cells;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The waiting list for quarter-size repeaters and comparators. The game's own scheduled ticks belong to the block in
 * the world, and several small pieces share one of those, so they wait here instead. {@link MiniRedstone} keeps the
 * list with the chunks it belongs to, so a wait goes on after the world was closed.
 *
 * @param <K> what waits
 */
public final class MiniTicks<K> {
    private final TreeMap<Long, List<K>> byTime = new TreeMap<>();
    private final Map<K, Long> waiting = new LinkedHashMap<>();

    public boolean isWaiting(K key) {
        return waiting.containsKey(key);
    }

    /** Starts a wait until the given time. Returns false when the key is waiting already; that wait stays as it is. */
    public boolean schedule(K key, long time) {
        if (waiting.putIfAbsent(key, time) != null) {
            return false;
        }
        byTime.computeIfAbsent(time, at -> new ArrayList<>()).add(key);
        return true;
    }

    /** Ends a wait without anything happening. */
    public void cancel(K key) {
        Long time = waiting.remove(key);
        if (time != null) {
            List<K> keys = byTime.get(time);
            keys.remove(key);
            if (keys.isEmpty()) {
                byTime.remove(time);
            }
        }
    }

    /** Everything due at or before the given time, in the order it was scheduled. */
    public List<K> takeDue(long now) {
        List<K> due = new ArrayList<>();
        while (!byTime.isEmpty() && byTime.firstKey() <= now) {
            due.addAll(byTime.pollFirstEntry().getValue());
        }
        due.forEach(waiting::remove);
        return due;
    }

    /** Everything that waits, with the time it waits for, in the order it was scheduled. */
    public Map<K, Long> waiting() {
        return Collections.unmodifiableMap(waiting);
    }
}

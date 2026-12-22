package com.thenathe.joinery.cells;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Works out the strength of every line in a network of quarter-size dust in one pass.
 *
 * <p>The way of working follows Alternate Current by Space Walker (MIT), which does this for the game's own dust:
 * instead of letting each line look around and correct itself again and again, the joined lines are gathered into
 * one network, the lines that get power from outside it are found, and the power is spread from the strongest
 * down. Each line then asks the world for outside power once, looks at its neighbours twice, and is written once.
 * A line that turns out to need no change ends the pass before the network is searched at all. No code is taken
 * from that mod.
 *
 * <p>This class knows nothing of the game, so it can be tested on its own.
 *
 * @param <N> a place where a line lies
 */
public final class WirePass<N> {
    /** The lines and what powers them. */
    public interface Net<N> {
        /** The lines joined to this one. */
        List<N> neighbours(N line);

        /** The strength the line has now. */
        int strength(N line);

        /** The strength the line gets from anything that isn't a line of this kind. */
        int outside(N line);

        /** The strength that is lost on the way into the line. */
        default int cost(N line) {
            return 1;
        }
    }

    private final Net<N> net;
    private final int most;
    private final Map<N, List<N>> neighbours = new HashMap<>();

    private WirePass(Net<N> net, int most) {
        this.net = net;
        this.most = most;
    }

    /**
     * Settles the network the given lines belong to. Returns the new strength of each line that changes, the
     * strongest first; lines that go dark come last.
     */
    public static <N> Map<N, Integer> settle(Net<N> net, Collection<N> starts, int most) {
        return new WirePass<>(net, most).settle(starts);
    }

    private Map<N, Integer> settle(Collection<N> starts) {
        Map<N, Integer> outside = new HashMap<>();
        if (starts.stream().allMatch(line -> isSettled(line, outside))) {
            return Map.of();
        }

        // The network, each line starting from what it gets from outside.
        Map<N, Integer> settled = new LinkedHashMap<>();
        ArrayDeque<N> open = new ArrayDeque<>(starts);
        while (!open.isEmpty()) {
            N line = open.poll();
            if (settled.containsKey(line)) {
                continue;
            }
            settled.put(line, outside.computeIfAbsent(line, net::outside));
            open.addAll(neighboursOf(line));
        }

        // Spread from the strongest down; each line has less than the one it is fed by.
        List<List<N>> byStrength = new ArrayList<>();
        for (int strength = 0; strength <= most; strength++) {
            byStrength.add(new ArrayList<>());
        }
        settled.forEach((line, strength) -> byStrength.get(Math.min(strength, most)).add(line));
        Map<N, Integer> changes = new LinkedHashMap<>();
        for (int strength = most; strength >= 0; strength--) {
            for (N line : byStrength.get(strength)) {
                if (settled.get(line) != strength) {
                    // It was reached by something stronger after it was put here.
                    continue;
                }
                if (net.strength(line) != strength) {
                    changes.put(line, strength);
                }
                for (N neighbour : neighboursOf(line)) {
                    int passedOn = strength - net.cost(neighbour);
                    if (settled.get(neighbour) < passedOn) {
                        settled.put(neighbour, passedOn);
                        byStrength.get(passedOn).add(neighbour);
                    }
                }
            }
        }
        return changes;
    }

    /** True when a line already has the strength its surroundings give it. */
    private boolean isSettled(N line, Map<N, Integer> outside) {
        int expected = outside.computeIfAbsent(line, net::outside);
        for (N neighbour : neighboursOf(line)) {
            expected = Math.max(expected, net.strength(neighbour) - net.cost(line));
        }
        return expected == net.strength(line);
    }

    private List<N> neighboursOf(N line) {
        return neighbours.computeIfAbsent(line, net::neighbours);
    }
}

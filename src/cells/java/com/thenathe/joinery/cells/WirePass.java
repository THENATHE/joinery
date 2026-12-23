package com.thenathe.joinery.cells;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Collection;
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
 * A line that turns out to need no change ends the pass before the network is searched at all. As there, the search
 * notes each line's connections as it meets them, and lines wait for their turn in a queue sorted by strength, so
 * the spreading itself only goes from line to line and asks nothing more.
 *
 * <p>Unlike there, the whole network is gathered and not just the part a change reaches. One source may power
 * several lines at once, and they all have to take their new strength in the same pass.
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

    private static final int NOT_ASKED = -1;

    private final Net<N> net;
    private final int most;

    /** The lines of the network in the order they were met. From here on each is known by its place in this list. */
    private final List<N> lines = new ArrayList<>();
    private final Object2IntOpenHashMap<N> places = new Object2IntOpenHashMap<>();

    private WirePass(Net<N> net, int most) {
        this.net = net;
        this.most = most;
        places.defaultReturnValue(-1);
    }

    /**
     * Settles the network the given lines belong to. Returns the new strength of each line that changes, the
     * strongest first; lines that go dark come last.
     */
    public static <N> Map<N, Integer> settle(Net<N> net, Collection<N> starts, int most) {
        // What the starts were found to get from outside, so that none is asked twice.
        IntArrayList asked = new IntArrayList(starts.size());
        for (N line : starts) {
            asked.add(net.outside(line));
            if (!isSettled(net, line, asked.getLast())) {
                return new WirePass<>(net, most).settle(starts, asked);
            }
        }
        return Map.of();
    }

    /** True when a line already has the strength its surroundings give it. */
    private static <N> boolean isSettled(Net<N> net, N line, int outside) {
        int expected = outside;
        int cost = net.cost(line);
        for (N neighbour : net.neighbours(line)) {
            expected = Math.max(expected, net.strength(neighbour) - cost);
        }
        return expected == net.strength(line);
    }

    private Map<N, Integer> settle(Collection<N> starts, IntArrayList asked) {
        IntArrayList settled = new IntArrayList();
        int next = 0;
        for (N line : starts) {
            int outside = next < asked.size() ? asked.getInt(next) : NOT_ASKED;
            next++;
            if (placeOf(line) == settled.size()) {
                settled.add(outside);
            }
        }

        // The network, each line starting from what it gets from outside.
        List<int[]> neighbours = new ArrayList<>();
        for (int place = 0; place < lines.size(); place++) {
            N line = lines.get(place);
            if (place == settled.size()) {
                settled.add(NOT_ASKED);
            }
            if (settled.getInt(place) == NOT_ASKED) {
                settled.set(place, net.outside(line));
            }
            neighbours.add(placesOf(net.neighbours(line)));
        }
        return spread(settled.elements(), neighbours);
    }

    /** The place of a line in the list, at its end when it is met for the first time. */
    private int placeOf(N line) {
        int place = places.putIfAbsent(line, lines.size());
        if (place >= 0) {
            return place;
        }
        lines.add(line);
        return lines.size() - 1;
    }

    private int[] placesOf(List<N> met) {
        int[] found = new int[met.size()];
        for (int index = 0; index < found.length; index++) {
            found[index] = placeOf(met.get(index));
        }
        return found;
    }

    /** Spreads from the strongest down; each line has less than the one it is fed by. */
    private Map<N, Integer> spread(int[] settled, List<int[]> neighbours) {
        IntArrayList[] byStrength = new IntArrayList[most + 1];
        int[] costs = new int[lines.size()];
        for (int place = 0; place < costs.length; place++) {
            costs[place] = net.cost(lines.get(place));
            queue(byStrength, Math.min(settled[place], most), place);
        }
        Map<N, Integer> changes = new LinkedHashMap<>();
        for (int strength = most; strength >= 0; strength--) {
            IntArrayList waiting = byStrength[strength];
            for (int index = 0; waiting != null && index < waiting.size(); index++) {
                int place = waiting.getInt(index);
                if (settled[place] != strength) {
                    // It was reached by something stronger after it was put here.
                    continue;
                }
                N line = lines.get(place);
                if (net.strength(line) != strength) {
                    changes.put(line, strength);
                }
                for (int neighbour : neighbours.get(place)) {
                    int passedOn = strength - costs[neighbour];
                    if (settled[neighbour] < passedOn) {
                        settled[neighbour] = passedOn;
                        queue(byStrength, passedOn, neighbour);
                    }
                }
            }
        }
        return changes;
    }

    private static void queue(IntArrayList[] byStrength, int strength, int place) {
        if (byStrength[strength] == null) {
            byStrength[strength] = new IntArrayList();
        }
        byStrength[strength].add(place);
    }
}

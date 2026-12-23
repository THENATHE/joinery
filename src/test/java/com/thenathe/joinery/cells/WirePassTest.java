package com.thenathe.joinery.cells;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The fast way through a network against the plain one: the same strengths, handed out in the same order. */
class WirePassTest {
    private static final int MOST = 30;

    /** Lines joined at random. Counts how often each is asked for power from outside. */
    private static final class Web implements WirePass.Net<Integer> {
        final List<List<Integer>> joined = new ArrayList<>();
        final int[] strength;
        final int[] outside;
        final int[] cost;
        final int[] asked;

        Web(Random random, int size) {
            strength = new int[size];
            outside = new int[size];
            cost = new int[size];
            asked = new int[size];
            for (int line = 0; line < size; line++) {
                joined.add(new ArrayList<>());
                cost[line] = random.nextInt(4) == 0 ? 2 : 1;
                for (int other = Math.max(0, line - 4); other < line; other++) {
                    if (random.nextInt(3) == 0) {
                        joined.get(line).add(random.nextInt(joined.get(line).size() + 1), other);
                        joined.get(other).add(random.nextInt(joined.get(other).size() + 1), line);
                    }
                }
            }
        }

        @Override
        public List<Integer> neighbours(Integer line) {
            return joined.get(line);
        }

        @Override
        public int strength(Integer line) {
            return strength[line];
        }

        @Override
        public int outside(Integer line) {
            asked[line]++;
            return outside[line];
        }

        @Override
        public int cost(Integer line) {
            return cost[line];
        }
    }

    @Test
    void anyNetworkSettlesAsThePlainWayWouldSettleIt() {
        Random random = new Random(8);
        for (int web = 0; web < 200; web++) {
            Web net = new Web(random, 2 + random.nextInt(60));
            for (int change = 0; change < 30; change++) {
                Set<Integer> starts = new LinkedHashSet<>();
                for (int count = 1 + random.nextInt(3); count > 0; count--) {
                    int line = random.nextInt(net.strength.length);
                    net.outside[line] = random.nextBoolean() ? 0 : random.nextInt(MOST + 1);
                    starts.add(line);
                }
                Map<Integer, Integer> expected = plainly(net, List.copyOf(starts));
                Arrays.fill(net.asked, 0);
                Map<Integer, Integer> changes = WirePass.settle(net, starts, MOST);
                assertEquals(List.copyOf(expected.entrySet()), List.copyOf(changes.entrySet()));
                for (int asked : net.asked) {
                    assertTrue(asked <= 1);
                }
                changes.forEach((line, strength) -> net.strength[line] = strength);
            }
        }
    }

    private static Map<Integer, Integer> plainly(Web net, List<Integer> starts) {
        boolean inOrder = starts.stream().allMatch(line -> net.strength[line] == Math.max(net.outside[line],
                net.joined.get(line).stream().mapToInt(other -> net.strength[other] - net.cost[line]).max().orElse(0)));
        if (inOrder) {
            return Map.of();
        }
        Map<Integer, Integer> settled = new LinkedHashMap<>();
        ArrayDeque<Integer> open = new ArrayDeque<>(starts);
        while (!open.isEmpty()) {
            Integer line = open.poll();
            if (settled.putIfAbsent(line, net.outside[line]) == null) {
                open.addAll(net.joined.get(line));
            }
        }
        Map<Integer, List<Integer>> byStrength = new HashMap<>();
        settled.forEach((line, strength) -> byStrength.computeIfAbsent(strength, key -> new ArrayList<>()).add(line));
        Map<Integer, Integer> changes = new LinkedHashMap<>();
        for (int strength = MOST; strength >= 0; strength--) {
            List<Integer> waiting = byStrength.getOrDefault(strength, List.of());
            for (int index = 0; index < waiting.size(); index++) {
                Integer line = waiting.get(index);
                if (settled.get(line) != strength) {
                    continue;
                }
                if (net.strength[line] != strength) {
                    changes.put(line, strength);
                }
                for (Integer other : net.joined.get(line)) {
                    int passedOn = strength - net.cost[other];
                    if (settled.get(other) < passedOn) {
                        settled.put(other, passedOn);
                        byStrength.computeIfAbsent(passedOn, key -> new ArrayList<>()).add(other);
                    }
                }
            }
        }
        return changes;
    }
}

package com.thenathe.joinery.cells;

/**
 * The rules of repeaters and comparators as the game has them, apart from any level, so the quarter-size ones can
 * follow them exactly and the rules can be tested on their own.
 */
public final class MiniDiodes {
    /** A comparator answers two game ticks after its inputs change. */
    public static final int COMPARATOR_DELAY = 2;

    private MiniDiodes() {}

    /** What a repeater does when the wait it started is over. */
    public enum RepeaterStep { STAY, TURN_OFF, TURN_ON, PULSE }

    /** Game ticks a repeater waits, from its delay setting of one to four. */
    public static int repeaterDelay(int setting) {
        return setting * 2;
    }

    /** True when a repeater has to start waiting: its input no longer matches what it gives, and it isn't locked. */
    public static boolean repeaterShouldWait(boolean powered, boolean locked, boolean input) {
        return !locked && powered != input;
    }

    /**
     * The repeater's turn once its wait is over. A pulse shorter than the delay still comes through: the repeater
     * turns on and at once starts the wait to turn off again.
     */
    public static RepeaterStep repeaterStep(boolean powered, boolean locked, boolean input) {
        if (locked) {
            return RepeaterStep.STAY;
        }
        if (powered) {
            return input ? RepeaterStep.STAY : RepeaterStep.TURN_OFF;
        }
        return input ? RepeaterStep.TURN_ON : RepeaterStep.PULSE;
    }

    /** A comparator's output from the signal behind it and the stronger of the two at its sides. */
    public static int comparatorOutput(boolean subtract, int rear, int side) {
        if (rear == 0 || side > rear) {
            return 0;
        }
        return subtract ? rear - side : rear;
    }

    /** Whether the comparator's front torch is lit. */
    public static boolean comparatorLit(boolean subtract, int rear, int side) {
        return rear > side || rear > 0 && rear == side && !subtract;
    }
}

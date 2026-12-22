package com.thenathe.joinery;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.thenathe.joinery.cells.Pulses.Pulse;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class PulsesTest {
    private static final BlockPos STONE = new BlockPos(0, 64, 0);
    private static final BlockPos BUTTON = STONE.north();

    @Test
    void aPulseOnABlockIsAButtonOnIt() {
        Pulse pulse = new Pulse(STONE, null, BUTTON, null);
        // The game asks a neighbour with the direction from the one that asks to that neighbour.
        assertEquals(15, pulse.signal(BUTTON, Direction.NORTH, true));
        for (Direction side : Direction.values()) {
            assertEquals(15, pulse.signal(BUTTON, side, false));
            assertEquals(side == Direction.NORTH ? 15 : 0, pulse.signal(BUTTON, side, true));
        }
        assertEquals(0, pulse.signal(STONE.above(2), Direction.UP, false));
    }

    @Test
    void aRepeaterOnlyTakesItFromBehind() {
        Pulse pulse = new Pulse(STONE, Direction.WEST, null, null);
        for (Direction side : Direction.values()) {
            assertEquals(side == Direction.WEST ? 15 : 0, pulse.signal(STONE.relative(side), side, false));
            assertEquals(side == Direction.WEST ? 15 : 0, pulse.signal(STONE.relative(side), side, true));
        }
    }
}

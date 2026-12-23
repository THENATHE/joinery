package com.thenathe.joinery.cells;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class NearIndexTest {
    @Test
    void neverMissesAPositionInReach() {
        Random random = new Random(4);
        for (int round = 0; round < 2000; round++) {
            NearIndex index = new NearIndex();
            BlockPos pos = new BlockPos(random.nextInt(-40, 40), random.nextInt(-64, 320), random.nextInt(-40, 40));
            index.set(pos.asLong(), true);
            assertTrue(index.mayHaveNear(pos.offset(random.nextInt(-2, 3), random.nextInt(-2, 3), random.nextInt(-2, 3)), 2));
            assertFalse(index.mayHaveNear(pos.offset(6, 0, 0), 2));
        }
    }

    @Test
    void forgetsACubeWithItsLastPosition() {
        NearIndex index = new NearIndex();
        BlockPos pos = new BlockPos(-4, -4, -4);
        index.set(pos.asLong(), true);
        index.set(pos.above().asLong(), true);
        index.set(pos.asLong(), false);
        assertTrue(index.mayHaveNear(pos, 1));
        index.set(pos.above().asLong(), false);
        assertFalse(index.mayHaveNear(pos, 1));
    }
}

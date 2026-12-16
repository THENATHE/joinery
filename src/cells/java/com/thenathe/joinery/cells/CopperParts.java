package com.thenathe.joinery.cells;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;

/** Copper pieces age in a shared space too. The game only ticks the host, so the others get their ticks here. */
final class CopperParts {
    private static final int INTERVAL = 40;
    private static final int BLOCKS_PER_SECTION = 4096;
    /** The share of its random ticks that copper acts on, as in vanilla. */
    private static final float AGING_CHANCE = 0.05688889f;

    private CopperParts() {}

    static boolean ages(Piece part) {
        return part.state().getBlock() instanceof WeatheringCopper && part.state().isRandomlyTicking();
    }

    static void tick(ServerLevel level) {
        if (level.getGameTime() % INTERVAL != 0) {
            return;
        }
        // As likely as having been picked in any of the ticks since the last round.
        float chance = AGING_CHANCE * INTERVAL * level.getGameRules().get(GameRules.RANDOM_TICK_SPEED) / BLOCKS_PER_SECTION;
        for (long packed : List.copyOf(CellLevel.of(level).aging())) {
            if (level.getRandom().nextFloat() < chance) {
                BlockPos pos = BlockPos.of(packed);
                if (level.shouldTickBlocksAt(pos)) {
                    age(level, pos);
                }
            }
        }
    }

    private static void age(ServerLevel level, BlockPos pos) {
        Cell cell = CellLevel.of(level).get(pos);
        if (cell == null) {
            return;
        }
        List<Piece> aging = cell.parts().stream().filter(CopperParts::ages).toList();
        if (!aging.isEmpty()) {
            Piece piece = aging.get(level.getRandom().nextInt(aging.size()));
            BlockState state = piece.state();
            ((WeatheringCopper) state.getBlock()).getNextState(state, level, pos, level.getRandom())
                    .ifPresent(next -> CellChanges.replacePart(level, pos, piece, piece.withState(next)));
        }
    }
}

package com.thenathe.joinery.cells;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gamerules.GameRules;

/** Copper pieces age in a shared space too. The game only ticks the host, so the others get their ticks here. */
public final class CopperParts {
    /** How far copper looks for other copper, in blocks walked, as in vanilla. */
    static final int REACH = 4;
    private static final int INTERVAL = 40;
    private static final int BLOCKS_PER_SECTION = 4096;
    /** The share of its random ticks that copper acts on, as in vanilla. */
    private static final float AGING_CHANCE = 0.05688889f;

    private CopperParts() {}

    static boolean isCopper(Piece part) {
        return part.state().getBlock() instanceof WeatheringCopper;
    }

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
            next(level, pos, piece.state(), piece)
                    .ifPresent(next -> CellChanges.replacePart(level, pos, piece, piece.withState(next)));
        }
    }

    /**
     * The random tick of a copper block near spaces with copper pieces, which the game's own count would miss. False
     * leaves the tick to the game: elsewhere, and for copper with rules of its own, such as a chest that is open.
     */
    public static boolean tickBlock(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof WeatheringCopper) || state.getBlock() instanceof EntityBlock
                || state.getOptionalValue(BlockStateProperties.DOUBLE_BLOCK_HALF).orElse(DoubleBlockHalf.LOWER) != DoubleBlockHalf.LOWER
                || !CellLevel.of(level).mayHaveCopperNear(pos)) {
            return false;
        }
        if (level.getRandom().nextFloat() < AGING_CHANCE) {
            next(level, pos, state, null).ifPresent(next -> level.setBlockAndUpdate(pos, next));
        }
        return true;
    }

    /**
     * What a piece of copper turns into now, if anything. The rule is vanilla's: it waits while any copper around it
     * is less aged, and the more of it is further on, the sooner it follows. Here every piece in a shared space
     * counts, whether or not it touches. {@code part} is the piece asked about, or null for the block itself.
     */
    private static Optional<BlockState> next(ServerLevel level, BlockPos pos, BlockState state, Piece part) {
        WeatheringCopper copper = (WeatheringCopper) state.getBlock();
        int age = copper.getAge().ordinal();
        int same = 0;
        int older = 0;
        CellStore cells = CellLevel.of(level);
        for (BlockPos near : BlockPos.withinManhattan(pos, REACH)) {
            BlockState block = level.getBlockState(near);
            Cell cell = cells.get(near);
            List<Piece> pieces = cell == null ? List.of(new Piece(block, 0, 0, 0)) : cell.pieces(block);
            for (int index = 0; index < pieces.size(); index++) {
                Piece other = pieces.get(index);
                boolean itself = near.equals(pos) && (part == null ? index == 0 : other == part);
                if (itself || !(other.state().getBlock() instanceof WeatheringCopper otherCopper)) {
                    continue;
                }
                int otherAge = otherCopper.getAge().ordinal();
                if (otherAge < age) {
                    return Optional.empty();
                }
                if (otherAge > age) {
                    older++;
                } else {
                    same++;
                }
            }
        }
        float chance = (float) (older + 1) / (older + same + 1);
        return level.getRandom().nextFloat() < chance * chance * copper.getChanceModifier() ? copper.getNext(state) : Optional.empty();
    }
}

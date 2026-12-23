package com.thenathe.joinery.cells;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Redstone power from pieces that aren't the block in the world. The game asks the block at a place for its signal;
 * a lever or button standing beside it in the same space answers through here.
 */
public final class CellSignals {
    /** Set while a piece is asked, so the question doesn't come back here for the whole space. */
    private static final ThreadLocal<Boolean> ASKING_PIECE = ThreadLocal.withInitial(() -> false);

    private static final Direction[] DIRECTIONS = Direction.values();

    /** How far away a piece can be that powers dust: on the other side of a block beside it. */
    static final int REACH = 2;

    private CellSignals() {}

    /** What a space gives in a direction, from what the block in the world gives there and the pieces beside it. */
    public static int ofSpace(int signal, BlockState host, BlockGetter level, BlockPos pos, Direction direction, boolean direct) {
        boolean resting = signal > 0 && level instanceof Level loaded && RedstoneRule.restsAt(loaded, pos, host);
        return resting ? 0 : Math.max(signal, ofParts(level, pos, direction, direct));
    }

    /** The strongest signal the other pieces give in a direction, or zero. */
    public static int ofParts(BlockGetter level, BlockPos pos, Direction direction, boolean direct) {
        return Math.max(Pulses.signal(level, pos, direction, direct), strongest(level, pos, direction, direct, state -> true));
    }

    /** The strongest direct signal the levers and buttons of a space give in a direction, or zero. */
    static int ofSwitches(BlockGetter level, BlockPos pos, Direction direction) {
        return Math.max(Pulses.signal(level, pos, direction, true), strongest(level, pos, direction, true, Sharing::worksAsPiece));
    }

    private static int strongest(BlockGetter level, BlockPos pos, Direction direction, boolean direct, Predicate<BlockState> which) {
        Cell cell = CellLevel.find(level, pos);
        if (cell == null) {
            return 0;
        }
        int strongest = 0;
        for (Piece part : cell.parts()) {
            BlockState state = part.state();
            // Quarter-size redstone answers through the port, by where each piece lies.
            if (state.isSignalSource() && !isOff(state) && !Mini.is(part) && which.test(state)) {
                if (ASKING_PIECE.get() || RedstoneRule.rests(level)) {
                    return 0;
                }
                strongest = Math.max(strongest, askPiece(state, level, pos, direction, direct));
            }
        }
        return strongest;
    }

    private static int askPiece(BlockState state, BlockGetter level, BlockPos pos, Direction direction, boolean direct) {
        ASKING_PIECE.set(true);
        try {
            return direct ? state.getDirectSignal(level, pos, direction) : state.getSignal(level, pos, direction);
        } finally {
            ASKING_PIECE.set(false);
        }
    }

    /** True for one of the game's own levers, buttons and torches that is off, so there is no need to ask it. */
    private static boolean isOff(BlockState state) {
        Class<?> kind = state.getBlock().getClass();
        if (kind == LeverBlock.class || kind == ButtonBlock.class) {
            return !state.getValue(BlockStateProperties.POWERED);
        }
        return (kind == RedstoneTorchBlock.class || kind == RedstoneWallTorchBlock.class) && !state.getValue(BlockStateProperties.LIT);
    }

    /** The strongest signal the other pieces give to the dust lying in their own space. */
    public static int intoOwnSpace(BlockGetter level, BlockPos pos) {
        int strongest = Pulses.fills(level, pos) ? 15 : 0;
        if (strongest == 15 || CellLevel.find(level, pos) == null) {
            return strongest;
        }
        for (Direction direction : DIRECTIONS) {
            strongest = Math.max(strongest, strongest(level, pos, direction, false, state -> true));
        }
        return strongest;
    }

    /**
     * What full-size dust gets from the pieces of its own space and of the spaces around it, also through a solid
     * block, and from Joinery's own lines over the edges of blocks. The game's wiring hears most of these itself. Mods
     * that speed it up only ask blocks that give a signal and aren't dust, and so miss a lever beside a lantern, or a
     * torch in the next piece of dust's space.
     */
    public static int intoDust(BlockGetter level, BlockPos dust) {
        if (!(level instanceof CellLevel cells) || RedstoneRule.rests(level)) {
            return 0;
        }
        boolean lines = cells.joinery$cells().mayHaveLinesNear(dust) && !PortBlock.areLinesSilent();
        int fromLines = lines ? MiniLinks.intoDust(MiniLinks.View.of(level), dust) : 0;
        boolean switches = cells.joinery$cells().mayHaveSignalsNear(dust) || Pulses.anyIn(level);
        return switches ? Math.max(fromLines, fromSwitches(level, dust)) : fromLines;
    }

    private static int fromSwitches(BlockGetter level, BlockPos dust) {
        int strongest = intoOwnSpace(level, dust);
        BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos beyond = new BlockPos.MutableBlockPos();
        for (Direction towards : DIRECTIONS) {
            if (strongest == 15) {
                return strongest;
            }
            beside.setWithOffset(dust, towards);
            strongest = Math.max(strongest, ofParts(level, beside, towards, false));
            if (strongest == 15 || !level.getBlockState(beside).isRedstoneConductor(level, beside)) {
                continue;
            }
            for (Direction onward : DIRECTIONS) {
                // The way back leads to the dust's own space, which has been counted.
                if (onward != towards.getOpposite()) {
                    strongest = Math.max(strongest, ofParts(level, beyond.setWithOffset(beside, onward), onward, true));
                }
            }
        }
        return strongest;
    }
}

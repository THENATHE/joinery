package com.thenathe.joinery.cells;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;

/**
 * When each pressed button of a shared space springs back. The game keeps one waiting tick for a kind of block at a
 * place, so a second button of that kind would share the tick of the first.
 */
public final class ButtonWaits {
    /** By the button as it is when it isn't pressed. */
    private static final Map<ServerLevel, Map<BlockPos, Map<Piece, Long>>> WAITS = new WeakHashMap<>();

    private ButtonWaits() {}

    private static Piece released(Piece button) {
        return button.withState(button.state().setValue(ButtonBlock.POWERED, false));
    }

    private static boolean isPressed(Piece piece, Block kind) {
        return piece.state().is(kind) && piece.state().getValue(ButtonBlock.POWERED);
    }

    /** The button that is the block in the world right now was pressed. */
    public static void pressed(ServerLevel level, BlockPos pos, int ticks) {
        Cell cell = CellLevel.of(level).get(pos);
        if (cell != null) {
            WAITS.computeIfAbsent(level, key -> new HashMap<>()).computeIfAbsent(pos.immutable(), key -> new HashMap<>())
                    .put(released(cell.host(level.getBlockState(pos))), level.getGameTime() + ticks);
        }
    }

    /**
     * The game's tick for one kind of button in a space: lets those spring back whose time has come, and asks for
     * another tick when more are waiting. One whose time isn't known was pressed before it shared the space, or
     * before the world was closed, and is due.
     */
    static void tick(ServerLevel level, BlockPos pos, Block kind) {
        Map<BlockPos, Map<Piece, Long>> inLevel = WAITS.getOrDefault(level, new HashMap<>());
        Map<Piece, Long> waits = inLevel.getOrDefault(pos, new HashMap<>());
        long now = level.getGameTime();
        long next = Long.MAX_VALUE;
        for (Piece button : CellLevel.of(level).get(pos).pieces(level.getBlockState(pos))) {
            if (!isPressed(button, kind)) {
                continue;
            }
            long due = waits.getOrDefault(released(button), now);
            if (due > now) {
                next = Math.min(next, due);
                continue;
            }
            waits.remove(released(button));
            CellChanges.actOnPiece(level, pos, button, () -> {
                level.getBlockState(pos).tick(level, pos, level.getRandom());
                return null;
            });
        }
        waits.values().removeIf(due -> due <= now);
        if (waits.isEmpty()) {
            inLevel.remove(pos);
        }
        if (next != Long.MAX_VALUE) {
            level.scheduleTick(pos, kind, (int) (next - now));
        }
    }

    /** A space was loaded. A button in it that is pressed with no tick to come would stay so for ever. */
    static void loaded(ServerLevel level, BlockPos pos) {
        Cell cell = CellLevel.of(level).get(pos);
        if (cell == null) {
            return;
        }
        for (Piece piece : cell.pieces(level.getBlockState(pos))) {
            Block block = piece.state().getBlock();
            if (block instanceof ButtonBlock && isPressed(piece, block) && !level.getBlockTicks().hasScheduledTick(pos, block)) {
                level.scheduleTick(pos, block, 1);
            }
        }
    }
}

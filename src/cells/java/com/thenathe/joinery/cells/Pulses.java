package com.thenathe.joinery.cells;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Power that comes from no block: for one redstone tick a place acts as if a pressed button were on it. Nothing is
 * put in the world for that. The questions the game asks about signals are answered here, together with those of
 * pieces that share a space.
 */
public final class Pulses {
    /** One redstone tick, in game ticks. */
    private static final int LENGTH = 2;
    private static final int STRENGTH = 15;

    private static final Map<ServerLevel, List<Running>> RUNNING = new HashMap<>();
    /** Signals are asked for all the time, and there is hardly ever a pulse. */
    private static volatile boolean any;

    private Pulses() {}

    /**
     * What one click powers.
     *
     * @param clicked the block that gets power from outside, or null when only pieces of its space do
     * @param input the one side {@code clicked} takes that power from, or null for every side
     * @param button the space the button would be in, which powers what is beside it; null for a click on redstone,
     *         where only the clicked part is meant
     * @param small the quarter-size piece that gets the power, or null
     */
    public record Pulse(BlockPos clicked, Direction input, BlockPos button, Spot small) {
        /** What the block at {@code asked} gives, by this pulse, to the one that asks from the other side. */
        public int signal(BlockPos asked, Direction direction, boolean direct) {
            if (clicked != null && (input == null || input == direction) && asked.relative(direction.getOpposite()).equals(clicked)) {
                return STRENGTH;
            }
            return !direct && asked.equals(button) ? STRENGTH : 0;
        }
    }

    private static final class Running {
        final Pulse pulse;
        long until;

        Running(Pulse pulse, long until) {
            this.pulse = pulse;
            this.until = until;
        }
    }

    /** Has to come after the small redstone, whose waits end in the same tick and still have to see the power. */
    public static void register() {
        ServerTickEvents.END_LEVEL_TICK.register(level -> end(level, level.getGameTime()));
        // Dust that is lit when the world is saved would stay so.
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> server.getAllLevels().forEach(level -> end(level, Long.MAX_VALUE)));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            RUNNING.clear();
            any = false;
        });
    }

    /** What a click powers: the small piece it landed on, the redstone it landed on, or all a button there would. */
    static Pulse of(ServerLevel level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos().immutable();
        BlockState host = level.getBlockState(pos);
        Piece piece = Cells.pieceAt(level, pos, hit.getLocation());
        if (piece != null && Mini.is(piece)) {
            return new Pulse(null, null, null, Spot.of(pos, piece));
        }
        BlockState state = piece == null ? host : piece.state();
        boolean torch = Sharing.isTorch(state);
        boolean redstone = torch || state.getBlock() instanceof RedstoneWireBlock || state.getBlock() instanceof DiodeBlock;
        // A repeater must not be locked by its own pulse, and small redstone gets it as from a button in its space.
        Direction input = state.getBlock() instanceof DiodeBlock ? state.getValue(DiodeBlock.FACING) : null;
        return new Pulse(Mini.isPort(host) && !torch ? null : pos, input, redstone ? null : SharePlan.targetOf(hit), null);
    }

    /** Powers what was clicked for one redstone tick. */
    public static void start(ServerLevel level, BlockHitResult hit) {
        Pulse pulse = of(level, hit);
        long until = level.getGameTime() + LENGTH;
        List<Running> running = RUNNING.computeIfAbsent(level, key -> new ArrayList<>());
        for (Running other : running) {
            if (other.pulse.equals(pulse)) {
                other.until = until;
                return;
            }
        }
        running.add(new Running(pulse, until));
        any = true;
        tell(level, pulse);
    }

    private static void end(ServerLevel level, long now) {
        List<Running> running = RUNNING.get(level);
        if (running == null) {
            return;
        }
        List<Pulse> over = running.stream().filter(one -> one.until <= now).map(one -> one.pulse).toList();
        running.removeIf(one -> one.until <= now);
        if (running.isEmpty()) {
            RUNNING.remove(level);
            any = !RUNNING.isEmpty();
        }
        over.forEach(pulse -> tell(level, pulse));
    }

    private static void tell(ServerLevel level, Pulse pulse) {
        if (pulse.small() != null) {
            MiniRedstone.touched(level, pulse.small().pos());
        }
        tellAt(level, pulse.clicked());
        if (pulse.button() != null && !pulse.button().equals(pulse.clicked())) {
            tellAt(level, pulse.button());
        }
    }

    private static void tellAt(ServerLevel level, BlockPos pos) {
        if (pos != null && level.isLoaded(pos)) {
            Block button = Blocks.STONE_BUTTON;
            level.neighborChanged(pos, button, null);
            level.updateNeighborsAt(pos, button);
        }
    }

    private static List<Running> in(BlockGetter level) {
        return any && level instanceof ServerLevel serverLevel && !RedstoneRule.rests(level) ? RUNNING.getOrDefault(serverLevel, List.of()) : List.of();
    }

    static boolean anyIn(BlockGetter level) {
        return !in(level).isEmpty();
    }

    /** The signal a place gives in a direction because of a pulse, or zero. */
    static int signal(BlockGetter level, BlockPos pos, Direction direction, boolean direct) {
        if (!any) {
            return 0;
        }
        int strongest = 0;
        for (Running running : in(level)) {
            strongest = Math.max(strongest, running.pulse.signal(pos, direction, direct));
        }
        return strongest;
    }

    /** True when a pulse is in this space as a button would be, so the redstone in it is powered. */
    static boolean fills(BlockGetter level, BlockPos pos) {
        for (Running running : in(level)) {
            if (pos.equals(running.pulse.button())) {
                return true;
            }
        }
        return false;
    }

    /** True when a small piece is powered, itself or by a pulse in its space. */
    static boolean powers(BlockGetter level, Spot spot) {
        for (Running running : in(level)) {
            if (spot.equals(running.pulse.small()) || spot.pos().equals(running.pulse.button())) {
                return true;
            }
        }
        return false;
    }
}

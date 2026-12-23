package com.thenathe.joinery.cells;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Redstone torches in a space where dust or small redstone needs the place of the block in the world. The game runs
 * a torch that is that block; for the others this follows the same rules: a torch goes out while what it is attached
 * to is powered, two ticks late, and burns out when it switches too often.
 *
 * <p>A lit torch powers all redstone in its space. That power reaches the block the torch is attached to as well, so
 * it is left out when the torch looks at that block, or every torch beside dust would put itself out. Levers and
 * buttons of the space do count: they have power of their own.
 */
final class SharedTorches {
    private static final int DELAY = 2;
    private static final int BURNOUT_WINDOW = 60;
    private static final int BURNOUT_SWITCHES = 8;
    private static final int BURNOUT_REST = 160;
    private static final int LOOK_INTERVAL = 10;
    private static final boolean WIRING_REPLACED = FabricLoader.getInstance().isModLoaded("alternate-current")
            || FabricLoader.getInstance().isModLoaded("lithium");

    /** When each torch went out lately. */
    private static final Map<ServerLevel, Map<Spot, Deque<Long>>> WENT_OUT = new WeakHashMap<>();
    /** The torches that burned out, and until when. */
    private static final Map<ServerLevel, Map<Spot, Long>> BURNED_OUT = new WeakHashMap<>();

    private SharedTorches() {}

    /** True when a lit torch stands or hangs in the space, whether or not it is the block in the world. */
    static boolean powers(ServerLevel level, BlockPos pos) {
        Cell cell = CellLevel.of(level).get(pos);
        if (cell == null || RedstoneRule.rests(level)) {
            return false;
        }
        for (Piece part : cell.parts()) {
            if (isLitTorch(part.state())) {
                return true;
            }
        }
        return isLitTorch(level.getBlockState(pos));
    }

    private static boolean isLitTorch(BlockState state) {
        return Sharing.isTorch(state) && state.getValue(RedstoneTorchBlock.LIT);
    }

    /** Something around the space changed: a torch that no longer matches what it is attached to starts its wait. */
    static void look(ServerLevel level, BlockPos pos) {
        Cell cell = CellLevel.of(level).get(pos);
        // Where the game doesn't tick blocks, what a torch looks at may lie in a chunk that isn't loaded.
        if (cell == null || !level.shouldTickBlocksAt(pos) || RedstoneRule.rests(level)) {
            return;
        }
        for (Piece piece : cell.parts()) {
            Block block = piece.state().getBlock();
            if (Sharing.isTorch(piece.state()) && !isBurnedOut(level, Spot.of(pos, piece))
                    && piece.state().getValue(RedstoneTorchBlock.LIT) == isHeldPowered(level, pos, piece)
                    && !level.getBlockTicks().willTickThisTick(pos, block)) {
                level.scheduleTick(pos, block, DELAY);
            }
        }
    }

    /**
     * Lets torches that have rested long enough look again. Torches beside dust look every tick where a mod has taken
     * over the wiring: such mods don't tell dust about changes made by other dust, so a torch in its space would miss
     * those. The game itself tells it, and the torch only looks now and then in case another mod doesn't.
     */
    static void tick(ServerLevel level) {
        if (RedstoneRule.rests(level)) {
            return;
        }
        Map<Spot, Long> burnedOut = BURNED_OUT.get(level);
        if (burnedOut != null) {
            List<Spot> rested = burnedOut.keySet().stream().filter(spot -> burnedOut.get(spot) <= level.getGameTime()).toList();
            burnedOut.keySet().removeAll(rested);
            rested.stream().map(Spot::pos).filter(level::isLoaded).forEach(pos -> look(level, pos));
        }
        if (!WIRING_REPLACED && level.getGameTime() % LOOK_INTERVAL != 0) {
            return;
        }
        for (long packed : CellLevel.of(level).torches()) {
            BlockPos pos = BlockPos.of(packed);
            if (level.shouldTickBlocksAt(pos) && level.getBlockState(pos).getBlock() instanceof RedstoneWireBlock) {
                look(level, pos);
            }
        }
    }

    /** The wait of the torches of one kind in a space is over. */
    static void tick(ServerLevel level, BlockPos pos, Block kind) {
        Cell cell = CellLevel.of(level).get(pos);
        if (cell == null || RedstoneRule.rests(level)) {
            return;
        }
        for (Piece torch : cell.parts()) {
            // One that switches may bring down another, so each is looked for again.
            Cell now = CellLevel.of(level).get(pos);
            if (!torch.state().is(kind) || now == null || !now.parts().contains(torch)) {
                continue;
            }
            boolean lit = torch.state().getValue(RedstoneTorchBlock.LIT);
            boolean powered = isHeldPowered(level, pos, torch);
            Spot spot = Spot.of(pos, torch);
            if (lit && powered) {
                if (switchesTooOften(level, spot)) {
                    BURNED_OUT.computeIfAbsent(level, key -> new HashMap<>()).put(spot, level.getGameTime() + BURNOUT_REST);
                    level.levelEvent(LevelEvent.REDSTONE_TORCH_BURNOUT, pos, 0);
                }
                change(level, pos, torch, false);
            } else if (!lit && !powered && !isBurnedOut(level, spot)) {
                change(level, pos, torch, true);
            }
        }
    }

    private static void change(ServerLevel level, BlockPos pos, Piece torch, boolean lit) {
        CellChanges.replacePart(level, pos, torch, torch.withState(torch.state().setValue(RedstoneTorchBlock.LIT, lit)));
        CellChanges.tellFarAround(level, pos, torch.state().getBlock());
    }

    /** Whether the block a torch stands on or hangs from has power that isn't the torch's own doing. */
    private static boolean isHeldPowered(ServerLevel level, BlockPos pos, Piece torch) {
        Direction towards = torch.heldFrom();
        if (towards != Direction.DOWN && !torch.isHeldByNeighbour()) {
            // It hangs on a building piece of its own space, which carries no power.
            return false;
        }
        BlockPos holder = pos.relative(towards);
        BlockState state = level.getBlockState(holder);
        if (state.getSignal(level, holder, towards) > 0) {
            return true;
        }
        if (!state.isRedstoneConductor(level, holder)) {
            return false;
        }
        for (Direction side : Direction.values()) {
            BlockPos beside = holder.relative(side);
            int power = beside.equals(pos) ? CellSignals.ofSwitches(level, pos, side) : level.getDirectSignal(beside, side);
            if (power > 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBurnedOut(ServerLevel level, Spot spot) {
        return BURNED_OUT.getOrDefault(level, Map.of()).containsKey(spot);
    }

    /** Notes that a torch goes out now, and tells whether that was once too often. */
    private static boolean switchesTooOften(ServerLevel level, Spot spot) {
        Map<Spot, Deque<Long>> wentOut = WENT_OUT.computeIfAbsent(level, key -> new HashMap<>());
        long now = level.getGameTime();
        wentOut.values().removeIf(times -> {
            times.removeIf(time -> now - time > BURNOUT_WINDOW);
            return times.isEmpty();
        });
        Deque<Long> times = wentOut.computeIfAbsent(spot, key -> new ArrayDeque<>());
        times.add(now);
        return times.size() >= BURNOUT_SWITCHES;
    }
}

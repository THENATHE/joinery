package com.thenathe.joinery.cells;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Every change to a shared cell. One piece is always the host, the real block in the world. Breaking another piece
 * first makes it the host, so the game's own mining, tools, sounds and drops apply to exactly that block.
 */
public final class CellChanges {
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS
            | Block.UPDATE_SKIP_ON_PLACE;

    /** Set while a piece is asked whether it can stay, so the answer isn't the one for the host of its space. */
    private static final ThreadLocal<Boolean> ASKING_PIECE = ThreadLocal.withInitial(() -> false);

    private CellChanges() {}

    /** Whether a block has what it needs to stay at a place, as the game asks it of a block that stands there alone. */
    static boolean survivesAsPiece(BlockState state, LevelReader level, BlockPos pos) {
        ASKING_PIECE.set(true);
        try {
            return state.canSurvive(level, pos);
        } finally {
            ASKING_PIECE.set(false);
        }
    }

    public static boolean isAskingPiece() {
        return ASKING_PIECE.get();
    }

    /** Adds the planned piece and makes the largest piece the host. */
    static void place(ServerLevel level, SharePlan plan) {
        Cell cell = CellLevel.of(level).get(plan.pos());
        List<Piece> pieces = new ArrayList<>(cell == null ? List.of() : cell.parts());
        if (plan.host() != null) {
            pieces.addFirst(plan.host());
        }
        pieces.add(plan.piece());
        write(level, plan.pos(), pieces, null, Block.UPDATE_ALL);
        redstoneChanged(level, plan.pos(), Mini.hasAny(pieces), true);
        BlockState placed = plan.piece().state();
        if (Sharing.isTorch(placed)) {
            // Beside dust or small redstone it isn't the block in the world, so the game tells nobody.
            tellFarAround(level, plan.pos(), placed.getBlock());
        }
    }

    /** Makes one piece the host without telling the neighbours; nothing about the space looks different. */
    public static void focus(Level level, BlockPos pos, Piece piece) {
        BlockState host = level.getBlockState(pos);
        Cell cell = CellLevel.of(level).get(pos);
        if (cell == null) {
            return;
        }
        // A small line changes strength and a torch switches; the one the player meant is the one standing in that place.
        Piece meant = cell.parts().contains(piece) ? piece : cell.parts().stream()
                .filter(part -> (Mini.is(part) || Sharing.isTorch(part.state())) && Spot.of(pos, piece).holds(part) && part.state().is(piece.state().getBlock()))
                .findFirst().orElse(null);
        if (meant != null) {
            write(level, pos, cell.pieces(host), meant, QUIET);
        }
    }

    /** Puts the largest piece back as host, after mining one was given up. */
    public static void settle(Level level, BlockPos pos) {
        Cell cell = CellLevel.of(level).get(pos);
        if (cell != null) {
            List<Piece> before = cell.pieces(level.getBlockState(pos));
            List<Piece> pieces = Mini.withPort(before);
            if (pieces.isEmpty() || bestHost(pieces) != pieces.getFirst() || !pieces.equals(before)) {
                write(level, pos, pieces, null, QUIET);
            }
            // A small piece that was the host for a moment has forgotten its strength.
            redstoneChanged(level, pos, Mini.hasAny(pieces), false);
        }
    }

    /** Makes the port of a space as bright as its pieces, where a world from before ports had light is loaded. */
    static void lightPort(ServerLevel level, BlockPos pos) {
        Cell cell = CellLevel.of(level).get(pos);
        if (cell != null) {
            List<Piece> before = cell.pieces(level.getBlockState(pos));
            List<Piece> pieces = Mini.withPort(before);
            if (!pieces.equals(before)) {
                write(level, pos, pieces, null, QUIET);
            }
        }
    }

    /** Uses an item on the piece that was clicked, which is made the host for as long as that takes. */
    public static InteractionResult useOnPiece(UseOnContext context, Supplier<InteractionResult> use) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (!Cells.missesHost(level, pos, context.getClickLocation())) {
            return use.get();
        }
        focus(level, pos, Cells.pieceAt(level, pos, context.getClickLocation()));
        try {
            return use.get();
        } finally {
            settle(level, pos);
        }
    }

    /**
     * Lets the game act on one piece as the block it is: the piece is the block in the world for as long as that
     * takes. Afterwards dust in the space is told, because a lever beside it may have switched, and so is the dust
     * around it, which found no dust here meanwhile.
     */
    public static <T> T actOnPiece(Level level, BlockPos pos, Piece piece, Supplier<T> action) {
        focus(level, pos, piece);
        try {
            return action.get();
        } finally {
            settle(level, pos);
            BlockState host = level.getBlockState(pos);
            if (Sharing.mustBeHost(host)) {
                level.neighborChanged(pos, host.getBlock(), null);
                tellFarAround(level, pos, host.getBlock());
            }
        }
    }

    /** Lets the small redstone in and around a space look again, after pieces came or went or a lever was switched. */
    private static void redstoneChanged(Level level, BlockPos pos, boolean hasSmallRedstone, boolean piecesChanged) {
        if (hasSmallRedstone && level instanceof ServerLevel serverLevel) {
            MiniRedstone.spaceChanged(serverLevel, pos, piecesChanged);
        }
    }

    /** Puts changed pieces in the place of the ones they were, without touching the block in the world. */
    static void swapParts(ServerLevel level, BlockPos pos, Map<Piece, Piece> swaps) {
        CellStore store = CellLevel.of(level);
        Cell cell = store.get(pos);
        if (cell == null) {
            return;
        }
        BlockState hostState = level.getBlockState(pos);
        Piece host = cell.host(hostState);
        List<Piece> parts = new ArrayList<>(cell.parts());
        parts.replaceAll(part -> swaps.getOrDefault(part, part));
        Cell changed = new Cell(host.dx(), host.dy(), host.dz(), parts);
        store.put(pos.asLong(), changed);
        CellStorage.save(level, pos);
        CellNetworking.sendUpdate(level, pos, hostState, changed);
    }

    /** Passes a scheduled tick on to the piece it was meant for. Returns false when it is the host's own. */
    public static boolean tickPiece(ServerLevel level, BlockPos pos, Block type) {
        Cell cell = CellLevel.of(level).get(pos);
        if (cell != null && type instanceof RedstoneTorchBlock) {
            // One torch may be the block in the world and others pieces beside it.
            SharedTorches.tick(level, pos, type);
            return false;
        }
        if (cell == null || level.getBlockState(pos).is(type)) {
            return false;
        }
        for (Piece part : cell.parts()) {
            if (part.state().is(type)) {
                actOnPiece(level, pos, part, () -> {
                    level.getBlockState(pos).tick(level, pos, level.getRandom());
                    return null;
                });
                return true;
            }
        }
        return false;
    }

    /** Swaps one piece for another of the same size and place. */
    static void replacePart(ServerLevel level, BlockPos pos, Piece before, Piece after) {
        Cell cell = CellLevel.of(level).get(pos);
        List<Piece> pieces = new ArrayList<>(cell.pieces(level.getBlockState(pos)));
        pieces.set(pieces.lastIndexOf(before), after);
        Piece host = pieces.getFirst();
        // The port may be exchanged for a brighter or darker one.
        write(level, pos, pieces, Mini.isPort(host.state()) ? null : host, QUIET);
    }

    /**
     * The host is gone. What can still stand stays, with a new host; the rest drops. When another block took its
     * place, everything drops.
     */
    public static void hostRemoved(Level level, BlockPos pos) {
        Cell cell = CellLevel.of(level).get(pos);
        if (cell == null) {
            return;
        }
        BlockState now = level.getBlockState(pos);
        boolean free = now.isAir() || now.liquid();
        List<Piece> standing = new ArrayList<>(free ? cell.parts() : List.of());
        List<Piece> falling = new ArrayList<>(free ? List.of() : cell.parts());
        // The small piece that was mined was the block in the world; the port it leaves behind tells of it.
        boolean hadSmallRedstone = cell.parts().stream().anyMatch(part -> Mini.is(part) || Mini.isPort(part.state()));
        if (now.liquid()) {
            // Water washes small redstone away as it does the full-size kind.
            Predicate<Piece> washesAway = piece -> Mini.is(piece) || Sharing.isTorch(piece.state());
            standing.removeIf(washesAway);
            cell.parts().stream().filter(washesAway).forEach(falling::add);
        }
        falling.addAll(takeUnsupported(level, pos, standing));
        standing = new ArrayList<>(Mini.withPort(standing));
        if (standing.isEmpty()) {
            forget(level, pos);
        } else {
            write(level, pos, standing, null, Block.UPDATE_ALL);
        }
        if (level instanceof ServerLevel) {
            falling.forEach(piece -> Block.dropResources(piece.state(), level, pos));
            signalsLost(level, pos, falling);
        }
        redstoneChanged(level, pos, hadSmallRedstone, true);
    }

    /** Takes out every piece that has nothing to stand on, also those that stood on one of the others. */
    private static List<Piece> takeUnsupported(Level level, BlockPos pos, List<Piece> standing) {
        List<Piece> falling = new ArrayList<>();
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Piece piece : List.copyOf(standing)) {
                if (!isSupported(level, pos, piece, standing)) {
                    standing.remove(piece);
                    falling.add(piece);
                    changed = true;
                }
            }
        }
        return falling;
    }

    /**
     * Drops the pieces of a space that have lost their footing. The game does this for the block in the world, but
     * a lever on the wall beside a lantern is not that block, and neither is anything in a space with small
     * redstone, where the block in the world is the port, which stands anywhere.
     */
    static void dropUnsupported(ServerLevel level, BlockPos pos) {
        Cell cell = CellLevel.of(level).get(pos);
        if (cell == null) {
            return;
        }
        List<Piece> standing = new ArrayList<>(cell.pieces(level.getBlockState(pos)));
        List<Piece> falling = takeUnsupported(level, pos, standing);
        if (falling.isEmpty()) {
            return;
        }
        boolean hadSmallRedstone = Mini.hasAny(cell.parts());
        write(level, pos, standing, null, Block.UPDATE_ALL);
        falling.forEach(piece -> Block.dropResources(piece.state(), level, pos));
        signalsLost(level, pos, falling);
        redstoneChanged(level, pos, hadSmallRedstone, true);
    }

    /** A lever or torch that fell was powering what is around the space, and what is around the block it was on. */
    private static void signalsLost(Level level, BlockPos pos, List<Piece> fallen) {
        if (fallen.stream().anyMatch(piece -> piece.state().isSignalSource())) {
            tellFarAround(level, pos, level.getBlockState(pos).getBlock());
        }
    }

    /** Tells the blocks around a space, and those around them, as the game does for a lever or torch that switches. */
    static void tellFarAround(Level level, BlockPos pos, Block changed) {
        level.updateNeighborsAt(pos, changed);
        for (Direction side : Direction.values()) {
            level.updateNeighborsAt(pos.relative(side), changed);
        }
    }

    private static boolean isSupported(Level level, BlockPos pos, Piece piece, List<Piece> standing) {
        if (Sharing.isStructural(piece.state())) {
            return true;
        }
        if (piece.dy() == 0 || Sharing.hangsOnNeighbour(piece.state())) {
            return survivesAsPiece(piece.state(), level, pos);
        }
        AABB box = piece.outline().bounds();
        VoxelShape below = Shapes.create(box.minX, box.minY - 1.0 / 16, box.minZ, box.maxX, box.minY, box.maxZ);
        return standing.stream().anyMatch(other -> other != piece
                && Shapes.joinIsNotEmpty(below, other.outline(), BooleanOp.AND));
    }

    private static Piece bestHost(List<Piece> pieces) {
        return pieces.stream().max(Comparator
                // Small redstone is only heard by the rest of the world through its port.
                .<Piece>comparingInt(piece -> Mini.isPort(piece.state()) ? 1 : 0)
                .thenComparingInt(piece -> Sharing.mustBeHost(piece.state()) ? 1 : 0)
                // A block that does something only goes on doing it as the block in the world.
                .thenComparingInt(piece -> Sharing.canShare(piece.state()) ? 0 : 1)
                .thenComparingInt(piece -> Sharing.LIGHT_FROM_HOST_ONLY ? piece.state().getLightEmission() : 0)
                .thenComparingInt(piece -> piece.dy() == 0 ? 1 : 0)
                .thenComparingDouble(piece -> volume(piece.collision()))
                // Equal pieces keep their order, so the host doesn't change back and forth.
                .thenComparingInt(piece -> -pieces.indexOf(piece))).orElseThrow();
    }

    private static double volume(VoxelShape shape) {
        return shape.toAabbs().stream().mapToDouble(box -> box.getXsize() * box.getYsize() * box.getZsize()).sum();
    }

    /** Writes a space from its pieces. With no host named, the piece that suits best becomes it. */
    private static void write(Level level, BlockPos pos, List<Piece> pieces, Piece chosenHost, int flags) {
        pieces = Mini.withPort(pieces);
        if (pieces.isEmpty()) {
            apply(level, pos, Blocks.AIR.defaultBlockState(), null, flags);
            return;
        }
        Piece host = chosenHost != null ? chosenHost : bestHost(pieces);
        boolean water = level.getFluidState(pos).isSourceOfType(Fluids.WATER);
        List<Piece> parts = new ArrayList<>(pieces);
        parts.remove(host);
        parts.replaceAll(part -> part.withState(withWater(part.state(), false)));
        apply(level, pos, withWater(host.state(), water), new Cell(host.dx(), host.dy(), host.dz(), parts), flags);
    }

    private static BlockState withWater(BlockState state, boolean water) {
        return state.hasProperty(BlockStateProperties.WATERLOGGED) ? state.setValue(BlockStateProperties.WATERLOGGED, water) : state;
    }

    private static void forget(Level level, BlockPos pos) {
        apply(level, pos, level.getBlockState(pos), null, Block.UPDATE_CLIENTS);
    }

    /** Writes the host and the cell together, then updates light, the save data and every watching player. */
    static void apply(Level level, BlockPos pos, BlockState host, Cell cell, int flags) {
        CellStore store = CellLevel.of(level);
        store.put(pos.asLong(), cell);
        if (level.getBlockState(pos) != host) {
            store.changing = true;
            try {
                level.setBlock(pos, host, flags);
            } finally {
                store.changing = false;
            }
        } else if ((flags & Block.UPDATE_NEIGHBORS) != 0) {
            // The same block moved within its space: a fence beside it may have to let go of it.
            host.updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
        }
        level.getChunkSource().getLightEngine().checkBlock(pos);
        if (level instanceof ServerLevel serverLevel) {
            CellStorage.save(serverLevel, pos);
            CellNetworking.sendUpdate(serverLevel, pos, host, store.get(pos));
        }
    }

    /** Called for each block change the server makes. Returns true when a cell there has lost its host. */
    static boolean losesHost(CellStore store, BlockPos pos, BlockState before, BlockState after) {
        return !store.changing && before != null && !before.is(after.getBlock()) && store.get(pos) != null
                && !fillsSamePlace(before, after);
    }

    /** Copper that ages or is waxed is another block, but the space it is in stays as it was. */
    private static boolean fillsSamePlace(BlockState before, BlockState after) {
        return (Sharing.canShare(after) || Sharing.canBeCovered(after)) && !Shapes.joinIsNotEmpty(new Piece(before, 0, 0, 0).outline(),
                new Piece(after, 0, 0, 0).outline(), BooleanOp.NOT_SAME);
    }
}

package com.thenathe.joinery.cells;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Every change to a shared cell. One piece is always the host, the real block in the world. A piece that is used
 * becomes the host for that moment, so the game acts on exactly that block; one that is mined is taken out where it
 * stands.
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
    public static void place(ServerLevel level, SharePlan plan) {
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
    private static void focus(Level level, BlockPos pos, Piece piece) {
        BlockState host = level.getBlockState(pos);
        Cell cell = CellLevel.of(level).get(pos);
        if (cell == null) {
            return;
        }
        // A small line changes strength and a torch switches; the one the player meant is the one standing in that place.
        Piece meant = cell.parts().contains(piece) ? piece : cell.parts().stream()
                .filter(part -> (Mini.is(part) || Sharing.isTorch(part.state())) && MinedPiece.isSame(pos, piece, part))
                .findFirst().orElse(null);
        if (meant != null) {
            write(level, pos, cell.pieces(host), meant, QUIET);
        }
    }

    /** Puts the piece that suits best back as host. */
    private static void settle(Level level, BlockPos pos) {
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
        BlockState host = level.getBlockState(pos);
        if (!Sharing.canShare(host) && !Sharing.mustBeHost(host) && !Sharing.isTorch(host) && !Mini.isPort(host)) {
            // A bed or door is never taken out of the world, and what lies under it is a carpet.
            return InteractionResult.PASS;
        }
        List<Piece> before = seenBefore(level, pos);
        focus(level, pos, Cells.pieceAt(level, pos, context.getClickLocation()));
        try {
            return use.get();
        } finally {
            settle(level, pos);
            showObservers(level, pos, before);
        }
    }

    /**
     * Lets the game act on one piece as the block it is: the piece is the block in the world for as long as that
     * takes. Afterwards dust in the space is told, because a lever beside it may have switched, and so is the dust
     * around it, which found no dust here meanwhile.
     */
    public static <T> T actOnPiece(Level level, BlockPos pos, Piece piece, Supplier<T> action) {
        List<Piece> before = seenBefore(level, pos);
        focus(level, pos, piece);
        try {
            return action.get();
        } finally {
            settle(level, pos);
            showObservers(level, pos, before);
            BlockState host = level.getBlockState(pos);
            if (Sharing.mustBeHost(host)) {
                level.neighborChanged(pos, host.getBlock(), null);
                tellFarAround(level, pos, host.getBlock());
            }
        }
    }

    private static List<Piece> seenBefore(Level level, BlockPos pos) {
        return level instanceof ServerLevel serverLevel ? MiniObservers.before(serverLevel, pos) : null;
    }

    private static void showObservers(Level level, BlockPos pos, List<Piece> before) {
        if (level instanceof ServerLevel serverLevel) {
            MiniObservers.compare(serverLevel, pos, before);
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
        Cell changed = new Cell(host.dx(), host.dy(), host.dz(), parts, cell.isWet());
        List<Piece> before = MiniObservers.before(level, pos);
        store.put(pos.asLong(), changed);
        MiniObservers.compare(level, pos, before);
        CellStorage.save(level, pos);
        CellNetworking.sendUpdate(level, pos, hostState, changed);
    }

    /** Passes a scheduled tick on to the piece it was meant for. Returns false when it is the host's own. */
    public static boolean tickPiece(ServerLevel level, BlockPos pos, Block type) {
        Cell cell = CellLevel.of(level).get(pos);
        if (cell != null && type instanceof RedstoneTorchBlock) {
            // One torch may be the block in the world and others pieces beside it.
            SharedTorches.tick(level, pos, type);
            return RedstoneRule.rests(level);
        }
        if (cell != null && type instanceof ButtonBlock) {
            ButtonWaits.tick(level, pos, type);
            return true;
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
            falling.addAll(takeWashedAway(standing));
        }
        falling.addAll(takeUnsupported(level, pos, standing));
        if (Mini.withPort(standing).isEmpty()) {
            forget(level, pos);
        } else {
            write(level, pos, standing, null, Block.UPDATE_ALL);
        }
        drop(level, pos, falling);
        signalsLost(level, pos, falling);
        redstoneChanged(level, pos, hadSmallRedstone, true);
    }

    /**
     * Takes one piece out of a space, as a player who has mined it does; its own drops are the caller's. What it held
     * drops, and the rest stays. The block in the world changes straight into the next one, so nothing beside the
     * space, such as the other half of a bed in it, ever finds the place empty.
     */
    public static void removePiece(Level level, BlockPos pos, Piece piece) {
        Cell cell = CellLevel.of(level).get(pos);
        List<Piece> standing = new ArrayList<>(cell.pieces(level.getBlockState(pos)));
        boolean hadSmallRedstone = Mini.hasAny(standing);
        standing.remove(piece);
        List<Piece> falling = new ArrayList<>();
        if (isWet(level, pos) && standing.stream().noneMatch(other -> other.state().hasProperty(BlockStateProperties.WATERLOGGED))) {
            // The piece that held the water is gone.
            falling.addAll(takeWashedAway(standing));
        }
        falling.addAll(takeUnsupported(level, pos, standing));
        write(level, pos, standing, null, Block.UPDATE_ALL);
        drop(level, pos, falling);
        falling.add(piece);
        signalsLost(level, pos, falling);
        redstoneChanged(level, pos, hadSmallRedstone, true);
    }

    /** An explosion reaches a space. When its host doesn't stand it, nothing else in there does. */
    public static void explode(ServerLevel level, BlockPos pos, Explosion explosion, BiConsumer<ItemStack, BlockPos> drops, Runnable host) {
        CellStore store = CellLevel.of(level);
        Cell cell = store.get(pos);
        if (cell == null || explosion.getBlockInteraction() == Explosion.BlockInteraction.TRIGGER_BLOCK) {
            // A wind charge switches levers and buttons, but not while they rest.
            if (!RedstoneRule.restsAt(level, pos, level.getBlockState(pos))) {
                host.run();
            }
            return;
        }
        store.put(pos.asLong(), null);
        host.run();
        if (!level.getBlockState(pos).isAir()) {
            store.put(pos.asLong(), cell);
            return;
        }
        cell.parts().forEach(part -> part.state().onExplosionHit(level, pos, explosion, drops));
        forget(level, pos);
        signalsLost(level, pos, cell.parts());
        redstoneChanged(level, pos, Mini.hasAny(cell.parts()), true);
    }

    /** Full-size dust that isn't the block in the world is no wire. Mining that never ended could leave it so. */
    static void freeDust(ServerLevel level, BlockPos pos) {
        Cell cell = CellLevel.of(level).get(pos);
        if (cell != null && cell.parts().stream().anyMatch(part -> Sharing.mustBeHost(part.state()) && !Mini.is(part))
                && !Mini.isPort(level.getBlockState(pos))) {
            write(level, pos, cell.pieces(level.getBlockState(pos)), null, Block.UPDATE_ALL);
        }
    }

    private static void drop(Level level, BlockPos pos, List<Piece> pieces) {
        if (level instanceof ServerLevel) {
            pieces.forEach(piece -> Block.dropResources(piece.state(), level, pos));
        }
    }

    /** Takes out what water carries off. It does that to small redstone as to the full-size kind. */
    private static List<Piece> takeWashedAway(List<Piece> standing) {
        List<Piece> washedAway = standing.stream().filter(piece -> Mini.is(piece) && !Mini.isObserver(piece) || Sharing.isTorch(piece.state())).toList();
        standing.removeAll(washedAway);
        return washedAway;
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
        if (level.getBlockState(pos).isAir()) {
            hostRemoved(level, pos);
            return;
        }
        List<Piece> standing = new ArrayList<>(cell.pieces(level.getBlockState(pos)));
        List<Piece> falling = takeUnsupported(level, pos, standing);
        if (falling.isEmpty()) {
            return;
        }
        boolean hadSmallRedstone = Mini.hasAny(cell.parts());
        write(level, pos, standing, null, Block.UPDATE_ALL);
        drop(level, pos, falling);
        signalsLost(level, pos, falling);
        redstoneChanged(level, pos, hadSmallRedstone, true);
    }

    /** A lever or torch that fell was powering what is around the space, and what is around the block it was on. */
    private static void signalsLost(Level level, BlockPos pos, List<Piece> fallen) {
        if (level instanceof ServerLevel && fallen.stream().anyMatch(piece -> piece.state().isSignalSource())) {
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
        if (Sharing.isStructural(piece.state()) || Mini.isObserver(piece)) {
            return true;
        }
        if (piece.isHeldByNeighbour()) {
            return piece.heldFrom() == Direction.DOWN || !Mini.is(piece) ? survivesAsPiece(piece.state(), level, pos)
                    : holdsRedstone(level, pos, piece.heldFrom());
        }
        // A rod that hung over a slab in a world from before walls were shared stands on that slab.
        return touches(piece, piece.heldFrom(), standing) || touches(piece, Direction.DOWN, standing);
    }

    /** Whether redstone can lie on the block at one side of a space: that needs a whole face, as it does on the floor. */
    static boolean holdsRedstone(Level level, BlockPos pos, Direction side) {
        BlockPos beside = pos.relative(side);
        return level.getBlockState(beside).isFaceSturdy(level, beside, side.getOpposite());
    }

    private static boolean touches(Piece piece, Direction side, List<Piece> standing) {
        AABB box = piece.outline().bounds();
        double thin = 1.0 / 16;
        VoxelShape beyond = Shapes.create(box.move(thin * side.getStepX(), thin * side.getStepY(), thin * side.getStepZ()));
        VoxelShape rim = Shapes.join(beyond, Shapes.create(box), BooleanOp.ONLY_FIRST);
        return standing.stream().anyMatch(other -> other != piece && Shapes.joinIsNotEmpty(rim, other.outline(), BooleanOp.AND));
    }

    private static Piece bestHost(List<Piece> pieces) {
        return pieces.stream().max(Comparator
                // Small redstone is only heard by the rest of the world through its port.
                .<Piece>comparingInt(piece -> Mini.isPort(piece.state()) ? 1 : 0)
                .thenComparingInt(piece -> Sharing.mustBeHost(piece.state()) ? 1 : 0)
                // A block that does something only goes on doing it as the block in the world.
                .thenComparingInt(piece -> Sharing.canShare(piece.state()) ? 0 : 1)
                // The game only looks for a fence that reaches into the space above where the block in the world does.
                .thenComparingInt(piece -> isTall(piece) ? 1 : 0)
                .thenComparingInt(piece -> Sharing.LIGHT_FROM_HOST_ONLY ? piece.state().getLightEmission() : 0)
                .thenComparingInt(piece -> piece.dy() == 0 ? 1 : 0)
                .thenComparingDouble(piece -> volume(piece.collision()))
                // Equal pieces keep their order, so the host doesn't change back and forth.
                .thenComparingInt(piece -> -pieces.indexOf(piece))).orElseThrow();
    }

    private static boolean isTall(Piece piece) {
        VoxelShape collision = piece.collision();
        return !collision.isEmpty() && collision.max(Direction.Axis.Y) > 1;
    }

    private static double volume(VoxelShape shape) {
        return shape.toAabbs().stream().mapToDouble(box -> box.getXsize() * box.getYsize() * box.getZsize()).sum();
    }

    /** Writes a space from its pieces. With no host named, the piece that suits best becomes it. */
    private static void write(Level level, BlockPos pos, List<Piece> pieces, Piece chosenHost, int flags) {
        pieces = Mini.withPort(pieces);
        boolean water = isWet(level, pos);
        if (pieces.isEmpty()) {
            apply(level, pos, (water ? Blocks.WATER : Blocks.AIR).defaultBlockState(), null, flags);
            return;
        }
        Piece host = chosenHost != null ? chosenHost : bestHost(pieces);
        if (Sharing.mustBeHost(host.state()) && !Mini.is(host) && Mini.isPort(level.getBlockState(pos))) {
            // The dust goes back to the game, and turns to what lies around it as if it had just been placed.
            BlockState turned = Block.updateFromNeighbourShapes(host.state(), level, pos);
            pieces = new ArrayList<>(pieces);
            pieces.remove(host);
            host = turned.isAir() ? host : host.withState(turned);
            pieces.add(host);
        }
        // Dust can't stand in open water, but a slab under water stays so while a lever beside it is the host.
        boolean hidden = water && !host.state().hasProperty(BlockStateProperties.WATERLOGGED) && !level.getBlockState(pos).liquid();
        List<Piece> parts = new ArrayList<>(pieces);
        parts.remove(host);
        parts.replaceAll(part -> part.withState(withWater(part.state(), false)));
        apply(level, pos, withWater(host.state(), water), new Cell(host.dx(), host.dy(), host.dz(), parts, hidden), flags);
    }

    /** Whether there is water in a space, also when the block in the world can't hold it right now. */
    private static boolean isWet(Level level, BlockPos pos) {
        Cell cell = CellLevel.of(level).get(pos);
        return cell != null && cell.isWet() || level.getFluidState(pos).isSourceOfType(Fluids.WATER);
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
        List<Piece> seen = seenBefore(level, pos);
        store.put(pos.asLong(), cell);
        long changing = store.changing;
        if (level.getBlockState(pos) != host) {
            store.changing = pos.asLong();
            try {
                level.setBlock(pos, host, flags);
            } finally {
                store.changing = changing;
            }
            boolean lost = cell != null && store.get(pos) == cell && !fillsSamePlace(host, level.getBlockState(pos));
            if (lost && level instanceof ServerLevel serverLevel) {
                // A neighbour that heard of the change has already taken the block away again.
                Cells.orphan(serverLevel, pos);
            }
        } else if ((flags & Block.UPDATE_NEIGHBORS) != 0) {
            // The host is the same, but what is beside the space may have to let go of a piece that went.
            store.changing = pos.asLong();
            try {
                host.updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
            } finally {
                store.changing = changing;
            }
            level.updateNeighborsAt(pos, host.getBlock());
        }
        level.getChunkSource().getLightEngine().checkBlock(pos);
        showObservers(level, pos, seen);
        if (level instanceof ServerLevel serverLevel) {
            if (cell == null || (flags & Block.UPDATE_NEIGHBORS) != 0) {
                for (Direction side : Direction.values()) {
                    Cells.disturb(serverLevel, pos.relative(side));
                }
            }
            CellStorage.save(serverLevel, pos);
            CellNetworking.sendUpdate(serverLevel, pos, host, store.get(pos));
        } else {
            // The space may look different though the block in the world is the same.
            level.sendBlockUpdated(pos, host, host, Block.UPDATE_IMMEDIATE);
        }
    }

    /** Called for each block change the server makes. Returns true when a cell there has lost its host. */
    static boolean losesHost(CellStore store, BlockPos pos, BlockState before, BlockState after) {
        return store.changing != pos.asLong() && before != null && !before.is(after.getBlock()) && store.get(pos) != null
                && !fillsSamePlace(before, after);
    }

    /** Copper that ages or is waxed is another block, but the space it is in stays as it was. */
    private static boolean fillsSamePlace(BlockState before, BlockState after) {
        if (before.is(after.getBlock())) {
            return true;
        }
        return (Sharing.canShare(after) || Sharing.canBeCovered(after)) && !Shapes.joinIsNotEmpty(new Piece(before, 0, 0, 0).outline(),
                new Piece(after, 0, 0, 0).outline(), BooleanOp.NOT_SAME);
    }
}

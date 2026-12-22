package com.thenathe.joinery.cells;

import com.thenathe.joinery.cells.mixin.BlockItemInvoker;
import com.thenathe.joinery.config.ServerSettings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Where a held block would go in a shared space: the piece itself, and the host moved aside if it has to make room.
 * The client draws the ghost from it and the server works it out again from the same click, so both always agree.
 */
public record SharePlan(BlockPos pos, Piece piece, Piece host) {
    // Small blocks stand in the middle of a quarter of the space, this many sixteenths from the centre.
    private static final int SLOT = 4;
    private static final VoxelShape DUST_ON_FLOOR = Block.box(3, 0, 3, 13, 1, 13);
    private static final double SMALL = 0.5 + 1.0E-4;
    private static final double FLAT = 2.0 / 16 + 1.0E-4;

    /**
     * Works out the placement, or returns null when the block can't share the space that was aimed at. With
     * {@code auto} the piece goes wherever there is room in the space that was clicked, not only where the click landed.
     */
    public static SharePlan find(Level level, Player player, InteractionHand hand, ItemStack stack, BlockHitResult hit, boolean auto,
            boolean smallRedstone) {
        if (!ServerSettings.in(level).sharedSpaces) {
            return null;
        }
        if (!(stack.getItem() instanceof BlockItem item)) {
            return null;
        }
        BlockState held = item.getBlock().defaultBlockState();
        // Dust, repeaters and comparators go into a quarter at half size when the player asks for that.
        boolean mini = smallRedstone && Mini.canBeMini(held) && (!isObserver(held) || ServerSettings.in(level).flowingRedstone);
        if (!mini && !Sharing.canShare(held) && !Sharing.mustBeHost(held) && !Sharing.isTorch(held)
                || Sharing.isRedstone(held) && !ServerSettings.in(level).redstonePieces) {
            return null;
        }
        BlockPos inFront = targetOf(hit);
        if (auto && !inFront.equals(hit.getBlockPos())) {
            // Any face of a block stands for the space it is in.
            SharePlan plan = find(level, player, hand, stack, hit, item, hit.getBlockPos(), true, mini);
            if (plan != null) {
                return plan;
            }
        }
        return find(level, player, hand, stack, hit, item, inFront, auto, mini);
    }

    private static SharePlan find(Level level, Player player, InteractionHand hand, ItemStack stack, BlockHitResult hit, BlockItem item,
            BlockPos target, boolean auto, boolean mini) {
        BlockState existing = level.getBlockState(target);
        boolean empty = (existing.canBeReplaced() && !Sharing.isStructural(existing) || Mini.isPort(existing))
                && CellLevel.find(level, target) == null;
        // A space with small redstone in it shares like any other, though the block the world holds there can't.
        boolean port = !empty && Mini.isPort(existing);
        if (!empty && !port && !Sharing.canShare(existing) && !Sharing.canBeCovered(existing)) {
            return null;
        }
        BlockState held = item.getBlock().defaultBlockState();
        boolean redstoneHere = !empty && (Sharing.isRedstone(existing) || CellLevel.find(level, target) != null
                && CellLevel.find(level, target).parts().stream().anyMatch(part -> Sharing.isRedstone(part.state())));
        if (redstoneHere && !ServerSettings.in(level).redstonePieces) {
            return null;
        }
        if (!empty && (mini || Sharing.mustBeHost(held) || Sharing.isTorch(held)) && !takesRedstone(existing, held, mini)) {
            return null;
        }
        Vec3 hitInCell = hit.getLocation().subtract(target.getX(), target.getY(), target.getZ());
        Direction face = hit.getDirection();
        Vec3 aim = hitInCell.add(face.getStepX() * 0.1, face.getStepY() * 0.1, face.getStepZ() * 0.1);
        Cell cell = CellLevel.find(level, target);
        Piece host = empty ? null : cell == null ? new Piece(existing, 0, 0, 0) : cell.host(existing);
        List<Piece> parts = cell == null || empty ? List.of() : cell.parts();
        if (parts.size() + (port ? 1 : 2) > ServerSettings.in(level).piecesPerSpace) {
            return null;
        }

        SharedPlacement context = new SharedPlacement(player, hand, stack, hit, target);
        SharePlan plan;
        boolean onWall = !isObserver(held) && (mini || Sharing.mustBeHost(held)) && face != Direction.UP && ServerSettings.in(level).wallRedstone;
        int depth = onWall ? depthAt(face.getOpposite(), aim, host, parts, hitInCell) : 0;
        if (onWall && (depth > 0 || CellChanges.holdsRedstone(level, target, face.getOpposite()))) {
            plan = redstoneOnWall(target, held, face.getOpposite(), depth, mini, player, host, parts, aim, auto);
        } else if (isObserver(held)) {
            BlockState state = ((BlockItemInvoker) item).joinery$getPlacementState(context);
            plan = observer(target, state != null ? state
                    : held.setValue(BlockStateProperties.FACING, Direction.getApproximateNearest(player.getLookAngle())), host, parts, aim, auto);
        } else if (mini) {
            BlockState state = miniState(((BlockItemInvoker) item).joinery$getPlacementState(context), held, player);
            plan = small(level, target, state, host, parts, hitInCell, aim, auto, true);
        } else if (Sharing.isStructural(held)) {
            // Into an empty space these place the normal way.
            plan = empty ? null : structural(target, item, host, parts, aim, auto);
        } else {
            BlockState hung = Attachment.on(face, item, player);
            plan = hung == null || !Sharing.canShare(hung) && !Sharing.isTorch(hung) ? null
                    : against(level, target, hung, host, parts, hitInCell, aim, auto);
            if (plan == null) {
                BlockState state = ((BlockItemInvoker) item).joinery$getPlacementState(context);
                if (state == null && empty) {
                    return null;
                }
                state = state == null ? held : state;
                plan = Attachment.of(state) == Direction.DOWN ? small(level, target, state, host, parts, hitInCell, aim, auto, false)
                        : against(level, target, state, host, parts, hitInCell, aim, auto);
            }
        }
        if (plan == null || !isClearOfEntities(level, plan)) {
            return null;
        }
        // A block that does something stays the block in the world, and only takes a carpet.
        boolean coverOnly = host != null && !port && !Sharing.canShare(host.state()) && !Sharing.mustBeHost(host.state())
                && !Sharing.isTorch(host.state());
        return coverOnly && !isFlat(plan.piece.outline()) ? null : plan;
    }

    /**
     * Whether dust, small redstone or a torch goes in with the block the world holds in a space. Full-size dust, small
     * redstone and a block that only takes a carpet all need to be that block, so a space has one of them at most. A
     * torch goes with either kind of dust, and full-size dust on the floor goes with redstone on the walls, which then
     * looks after it.
     */
    private static boolean takesRedstone(BlockState existing, BlockState held, boolean mini) {
        if (Sharing.canShare(existing) || Sharing.isTorch(existing)) {
            return true;
        }
        return Mini.isPort(existing) || Sharing.mustBeHost(existing) && (mini || Sharing.isTorch(held) || Sharing.mustBeHost(held));
    }

    /** The space the click points into: the block that was hit if its shape leaves room there, or the one in front. */
    static BlockPos targetOf(BlockHitResult hit) {
        Vec3 inside = hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i()).scale(0.01));
        return BlockPos.containing(inside);
    }

    /** Picks the way round that fills the spot aimed at and touches nothing already there. */
    private static SharePlan structural(BlockPos pos, BlockItem item, Piece host, List<Piece> parts, Vec3 aim, boolean auto) {
        Piece best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockState state : item.getBlock().getStateDefinition().getPossibleStates()) {
            if (state.getValueOrElse(BlockStateProperties.WATERLOGGED, false)
                    || state.getValueOrElse(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM) == SlabType.DOUBLE
                    || state.getValueOrElse(BlockStateProperties.STAIRS_SHAPE, StairsShape.STRAIGHT) != StairsShape.STRAIGHT) {
                continue;
            }
            Piece piece = new Piece(state, 0, 0, 0);
            VoxelShape shape = piece.outline();
            if (!auto && !contains(shape, aim) || !fits(piece, host, parts)) {
                continue;
            }
            double distance = shape.bounds().getCenter().distanceToSqr(aim);
            if (distance < bestDistance) {
                best = piece;
                bestDistance = distance;
            }
        }
        return best == null ? null : new SharePlan(pos, best, host);
    }

    /** A small redstone piece as it is first put down: unpowered, and facing the way the player placed it. */
    private static BlockState miniState(BlockState placed, BlockState held, Player player) {
        if (held.getBlock() instanceof RedstoneWireBlock) {
            return held;
        }
        // Nothing comes back for a place the full-size block couldn't stand in, such as on top of a slab.
        BlockState state = placed != null ? placed
                : held.setValue(BlockStateProperties.HORIZONTAL_FACING, player.getDirection().getOpposite());
        state = state.setValue(BlockStateProperties.POWERED, false);
        return state.hasProperty(BlockStateProperties.LOCKED) ? state.setValue(BlockStateProperties.LOCKED, false) : state;
    }

    /**
     * Puts redstone on a wall or ceiling, or on the side of a building piece that is {@code depth} sixteenths in: a
     * small piece into the quarter that was aimed at, full-size dust over all of it. A repeater or comparator points
     * the way the player looks along the wall, as on the floor.
     */
    private static SharePlan redstoneOnWall(BlockPos pos, BlockState held, Direction from, int depth, boolean mini, Player player,
            Piece host, List<Piece> parts, Vec3 aim, boolean auto) {
        BlockState state = held;
        if (!(held.getBlock() instanceof RedstoneWireBlock)) {
            Vec3 look = player.getLookAngle();
            Direction output = new Spot(pos, 0, 0, 0, from).sides().stream()
                    .max(Comparator.comparingDouble(side -> look.dot(side.getUnitVec3()))).orElseThrow();
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, Faces.toFloor(from, output.getOpposite()));
        }
        List<int[]> quarters = new ArrayList<>(List.of(new int[] {-depth * from.getStepX(), -depth * from.getStepY(), -depth * from.getStepZ()}));
        if (mini) {
            for (Direction.Axis axis : Direction.Axis.VALUES) {
                if (axis != from.getAxis()) {
                    int aimed = aim.get(axis) > 0.5 ? SLOT : -SLOT;
                    List<int[]> split = new ArrayList<>();
                    // The quarter aimed at first; the others are only tried when any free place will do.
                    for (int offset : auto ? new int[] {aimed, -aimed} : new int[] {aimed}) {
                        for (int[] quarter : quarters) {
                            int[] moved = quarter.clone();
                            moved[axis.ordinal()] = offset;
                            split.add(moved);
                        }
                    }
                    quarters = split;
                }
            }
        }
        for (int[] quarter : quarters) {
            Piece piece = new Piece(state, quarter[0], quarter[1], quarter[2], 0, from);
            if (fits(piece, host, parts)) {
                return new SharePlan(pos, piece, host);
            }
        }
        return null;
    }

    private static boolean isObserver(BlockState state) {
        return state.getBlock() instanceof ObserverBlock;
    }

    /** Puts a small observer into the eighth of a space that was aimed at. It holds itself up, as a full-size one does. */
    private static SharePlan observer(BlockPos pos, BlockState state, Piece host, List<Piece> parts, Vec3 aim, boolean auto) {
        BlockState still = state.setValue(BlockStateProperties.POWERED, false);
        Piece best = null;
        double nearest = Double.MAX_VALUE;
        for (int dy : new int[] {0, 2 * SLOT}) {
            for (int dx : new int[] {-SLOT, SLOT}) {
                for (int dz : new int[] {-SLOT, SLOT}) {
                    Piece piece = new Piece(still, dx, dy, dz);
                    double distance = piece.outline().bounds().getCenter().distanceToSqr(aim);
                    if (distance < nearest && (auto || contains(piece.outline(), aim)) && fits(piece, host, parts)) {
                        best = piece;
                        nearest = distance;
                    }
                }
            }
        }
        return best == null ? null : new SharePlan(pos, best, host);
    }

    private static SharePlan small(Level level, BlockPos pos, BlockState state, Piece host, List<Piece> parts, Vec3 hit, Vec3 aim,
            boolean auto, boolean mini) {
        BlockState dry = alone(state.hasProperty(BlockStateProperties.WATERLOGGED) && host != null
                ? state.setValue(BlockStateProperties.WATERLOGGED, false) : state);
        VoxelShape shape = new Piece(dry, 0, 0, 0).outline();
        if (shape.isEmpty()) {
            return null;
        }
        if (!mini && !isSlotSized(shape)) {
            return small(level, pos, dry, 0, 0, host, parts, hit);
        }
        int dx = aim.x > 0.5 ? SLOT : -SLOT;
        int dz = aim.z > 0.5 ? SLOT : -SLOT;
        // The quarter aimed at first; the others are only tried when any free place will do.
        int[][] slots = {{dx, dz}, {-dx, dz}, {dx, -dz}, {-dx, -dz}};
        for (int[] slot : slots) {
            SharePlan plan = small(level, pos, dry, slot[0], slot[1], host, parts, hit);
            if (plan != null || !auto) {
                return plan;
            }
        }
        return null;
    }

    private static SharePlan small(Level level, BlockPos pos, BlockState state, int dx, int dz, Piece host, List<Piece> parts, Vec3 hit) {
        int dy = restingHeight(host, parts, hit, dx, dz);
        Piece piece = new Piece(state, dx, dy, dz);
        // On the ground a piece needs what its block always needs. A plant grows nowhere else.
        if (dy == 0 ? !CellChanges.survivesAsPiece(state, level, pos) : state.getBlock() instanceof VegetationBlock) {
            return null;
        }
        boolean inSlot = dx != 0 || dz != 0;
        // A lone small block stands in the middle of its space, across all four quarters. It steps aside for another.
        boolean hostInTheWay = inSlot && host != null && !host.isMoved()
                && (Sharing.canShare(host.state()) || Sharing.isTorch(host.state()))
                && !Sharing.isStructural(host.state()) && isSlotSized(host.outline());
        if (!hostInTheWay) {
            return fits(piece, host, parts) ? new SharePlan(pos, piece, host) : null;
        }
        int[][] asides = {{-dx, dz}, {dx, -dz}, {-dx, -dz}};
        for (int[] aside : asides) {
            Piece moved = new Piece(host.state(), aside[0], 0, aside[1]);
            if (fits(moved, null, parts) && fits(piece, moved, parts)) {
                return new SharePlan(pos, piece, moved);
            }
        }
        return null;
    }

    /**
     * Hangs a block on a wall or from a ceiling, in the quarter of it that was aimed at, or on a building piece in the
     * space whose side was clicked. What is wider or higher than half a block keeps to the middle.
     */
    private static SharePlan against(Level level, BlockPos pos, BlockState state, Piece host, List<Piece> parts, Vec3 hit, Vec3 aim,
            boolean auto) {
        BlockState dry = state.hasProperty(BlockStateProperties.WATERLOGGED) && host != null
                ? state.setValue(BlockStateProperties.WATERLOGGED, false) : state;
        Direction from = Attachment.of(dry);
        List<int[]> quarters = quarters(dry, from);
        int[] aimed = quarters.stream().min(Comparator.comparingDouble(quarter -> distance(dry, quarter, from, aim))).orElseThrow();
        List<int[]> tried = new ArrayList<>(List.of(aimed));
        if (auto) {
            quarters.stream().filter(quarter -> quarter != aimed).forEach(tried::add);
        }
        for (int[] quarter : tried) {
            Piece piece = new Piece(dry, quarter[0], quarter[1], quarter[2]);
            int depth = depthAt(from, piece.outline().bounds().getCenter(), host, parts, hit);
            piece = new Piece(dry, quarter[0] - depth * from.getStepX(), quarter[1] - depth * from.getStepY(), quarter[2] - depth * from.getStepZ());
            if (depth == 0 && !CellChanges.survivesAsPiece(dry, level, pos)) {
                continue;
            }
            if (fits(piece, host, parts)) {
                return new SharePlan(pos, piece, host);
            }
            // One that was hung the ordinary way is in the middle of the wall, and steps aside for another.
            boolean hostInTheWay = host != null && !host.isMoved() && host.heldFrom() == from
                    && (Sharing.canShare(host.state()) || Sharing.isTorch(host.state()));
            if (hostInTheWay) {
                List<int[]> asides = new ArrayList<>(quarters(host.state(), from));
                asides.sort(Comparator.comparingDouble(aside -> -distance(host.state(), aside, from, aim)));
                for (int[] aside : asides) {
                    Piece moved = new Piece(host.state(), aside[0], aside[1], aside[2]);
                    if (moved.isMoved() && fits(moved, null, parts) && fits(piece, moved, parts)) {
                        return new SharePlan(pos, piece, moved);
                    }
                }
            }
        }
        return null;
    }

    /** How far a block is moved to fill each quarter of the wall or ceiling that holds it. */
    private static List<int[]> quarters(BlockState state, Direction from) {
        AABB box = new Piece(state, 0, 0, 0).outline().bounds();
        List<int[]> quarters = new ArrayList<>(List.of(new int[3]));
        for (Direction.Axis axis : Direction.Axis.VALUES) {
            if (axis == from.getAxis()) {
                continue;
            }
            List<int[]> split = new ArrayList<>();
            for (int[] quarter : quarters) {
                for (int offset : halves(box.min(axis) * 16, box.max(axis) * 16)) {
                    int[] moved = quarter.clone();
                    moved[axis.ordinal()] = offset;
                    split.add(moved);
                }
            }
            quarters = split;
        }
        return quarters;
    }

    /** The two offsets that put something into the lower or upper half of a side: in its middle, or if it is larger at the edge. */
    private static int[] halves(double min, double max) {
        if (max - min > 15.9) {
            return new int[] {0};
        }
        if (max - min > 8.1) {
            return new int[] {(int) -Math.round(min), (int) Math.round(16 - max)};
        }
        int middle = (int) Math.round((min + max) / 2);
        return new int[] {SLOT - middle, 3 * SLOT - middle};
    }

    /** How far a piece in a quarter is from the point aimed at, along the wall or ceiling. */
    private static double distance(BlockState state, int[] quarter, Direction from, Vec3 aim) {
        Vec3 center = new Piece(state, quarter[0], quarter[1], quarter[2]).outline().bounds().getCenter();
        return center.subtract(aim).with(from.getAxis(), 0).lengthSqr();
    }

    /**
     * How far the surface that holds a hanging piece is from the side of the space, in sixteenths: 0 for the block
     * beside the space, more when the side of a building piece in it was clicked.
     */
    private static int depthAt(Direction from, Vec3 center, Piece host, List<Piece> parts, Vec3 hit) {
        Direction.Axis axis = from.getAxis();
        boolean positive = from.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        double clicked = positive ? 1 - hit.get(axis) : hit.get(axis);
        double depth = 0;
        for (Piece piece : all(host, parts)) {
            if (!Sharing.isStructural(piece.state())) {
                continue;
            }
            for (AABB box : piece.outline().toAabbs()) {
                double surface = positive ? 1 - box.min(axis) : box.max(axis);
                if (covers(box, center, axis) && surface <= clicked + 1.0E-4) {
                    depth = Math.max(depth, surface);
                }
            }
        }
        return (int) Math.round(depth * 16);
    }

    /** True when a box, seen along an axis, lies over a point. */
    private static boolean covers(AABB box, Vec3 point, Direction.Axis axis) {
        for (Direction.Axis other : Direction.Axis.VALUES) {
            if (other != axis && (point.get(other) < box.min(other) || point.get(other) > box.max(other))) {
                return false;
            }
        }
        return true;
    }

    /**
     * A fence or a pane as it stands on its own. In a quarter of a space it is a post, and it would otherwise reach
     * for the neighbours of the whole space.
     */
    private static BlockState alone(BlockState state) {
        Block block = state.getBlock();
        return block instanceof CrossCollisionBlock || block instanceof WallBlock ? block.defaultBlockState() : state;
    }

    /** Narrow blocks that stand in the middle. A wall torch is narrow too, but belongs against its wall. */
    private static boolean isSlotSized(VoxelShape shape) {
        AABB box = shape.bounds();
        return box.getXsize() <= SMALL && box.getZsize() <= SMALL
                && Math.abs(box.getCenter().x - 0.5) < 0.07 && Math.abs(box.getCenter().z - 0.5) < 0.07;
    }

    public static boolean isFlat(VoxelShape shape) {
        return shape.max(Direction.Axis.Y) - shape.min(Direction.Axis.Y) <= FLAT;
    }

    /**
     * How high the surface under the new piece is, in sixteenths: the highest one at or below the click. Only
     * building pieces and carpets are surfaces; nothing stands on a lantern or a flower.
     */
    private static int restingHeight(Piece host, List<Piece> parts, Vec3 hit, int dx, int dz) {
        double height = 0;
        for (Piece piece : all(host, parts)) {
            VoxelShape shape = piece.outline();
            if (shape.isEmpty() || Mini.is(piece) || !Sharing.isStructural(piece.state()) && !isFlat(shape)
                    || Sharing.mustBeHost(piece.state())) {
                continue;
            }
            // The game takes the two places in the order of the axes that follow this one.
            double top = shape.max(Direction.Axis.Y, 0.5 + dz / 16.0, 0.5 + dx / 16.0);
            if (top <= hit.y + 1.0E-4 && top > height) {
                height = top;
            }
        }
        return (int) Math.round(height * 16);
    }

    private static List<Piece> all(Piece host, List<Piece> parts) {
        List<Piece> pieces = new ArrayList<>(parts);
        if (host != null) {
            pieces.add(host);
        }
        return pieces;
    }

    private static VoxelShape room(Piece piece) {
        return Mini.is(piece) ? Mini.core(piece) : piece.outline();
    }

    private static boolean fits(Piece piece, Piece host, List<Piece> parts) {
        VoxelShape shape = room(piece);
        AABB box = shape.bounds();
        // Reaching into the space above is fine for a torch on a slab, but not for something solid.
        if (box.minY < -1.0E-4 || box.maxY > 1.5 || !piece.collision().isEmpty() && piece.collision().max(Direction.Axis.Y) > 1.5) {
            return false;
        }
        boolean flat = isFlat(shape);
        for (Piece other : all(host, parts)) {
            // The strip dust draws up a wall is only how it looks from the floor; other dust may lie there.
            VoxelShape otherShape = piece.on() != null && Sharing.mustBeHost(other.state()) && !Mini.is(other) ? DUST_ON_FLOOR : room(other);
            if (otherShape.isEmpty()) {
                continue;
            }
            boolean otherFlat = isFlat(otherShape);
            // Small redstone is flat too, but nothing lies in the same place as it.
            if (flat != otherFlat && !Mini.is(piece) && !Mini.is(other)) {
                // A carpet lies under and around anything else, as long as some of it still shows.
                VoxelShape carpet = flat ? shape : otherShape;
                if (Shapes.joinIsNotEmpty(carpet, flat ? otherShape : shape, BooleanOp.ONLY_FIRST)) {
                    continue;
                }
                return false;
            }
            if (Shapes.joinIsNotEmpty(shape, otherShape, BooleanOp.AND)) {
                return false;
            }
        }
        return true;
    }

    private static boolean contains(VoxelShape shape, Vec3 point) {
        return shape.toAabbs().stream().anyMatch(box -> box.inflate(1.0E-4).contains(point));
    }

    private static boolean isClearOfEntities(Level level, SharePlan plan) {
        return level.isUnobstructed(null, plan.piece.collision().move(plan.pos));
    }
}

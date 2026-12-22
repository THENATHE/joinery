package com.thenathe.joinery.cells;

import com.thenathe.joinery.cells.mixin.BlockItemInvoker;
import com.thenathe.joinery.config.ServerSettings;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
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
    private static final double SMALL = 0.5 + 1.0E-4;
    private static final double FLAT = 2.0 / 16 + 1.0E-4;

    /** A placement that stays in the space it is given, whether or not a block is already there. */
    private static final class SharedContext extends BlockPlaceContext {
        private final BlockPos target;

        SharedContext(Player player, InteractionHand hand, ItemStack stack, BlockHitResult hit, BlockPos target) {
            super(player, hand, stack, hit);
            this.target = target;
        }

        @Override
        public BlockPos getClickedPos() {
            // The parent constructor asks before the field is set.
            return target == null ? super.getClickedPos() : target;
        }

        @Override
        public boolean canPlace() {
            return true;
        }
    }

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
        boolean mini = smallRedstone && Mini.canBeMini(held);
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
        boolean empty = existing.canBeReplaced() && !Sharing.isStructural(existing) && CellLevel.find(level, target) == null;
        // A space with small redstone in it shares like any other, though the block the world holds there can't.
        boolean port = Mini.isPort(existing);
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

        SharedContext context = new SharedContext(player, hand, stack, hit, target);
        SharePlan plan;
        if (mini) {
            BlockState state = miniState(((BlockItemInvoker) item).joinery$getPlacementState(context), held, player);
            plan = small(level, target, state, host, parts, hitInCell, aim, auto, true);
        } else if (Sharing.isStructural(item.getBlock().defaultBlockState())) {
            // Into an empty space these place the normal way.
            plan = empty ? null : structural(target, item, host, parts, aim, auto);
        } else {
            BlockState state = ((BlockItemInvoker) item).joinery$getPlacementState(context);
            if (state == null && empty) {
                return null;
            }
            plan = small(level, target, state == null ? item.getBlock().defaultBlockState() : state, host, parts, hitInCell, aim, auto,
                    false);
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
     * torch goes with either kind of dust.
     */
    private static boolean takesRedstone(BlockState existing, BlockState held, boolean mini) {
        if (Sharing.canShare(existing) || Sharing.isTorch(existing)) {
            return true;
        }
        return Mini.isPort(existing) ? mini || Sharing.isTorch(held) : Sharing.mustBeHost(existing) && Sharing.isTorch(held);
    }

    /** The space the click points into: the block that was hit if its shape leaves room there, or the one in front. */
    private static BlockPos targetOf(BlockHitResult hit) {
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
        boolean hanging = state.getValueOrElse(BlockStateProperties.HANGING, false)
                || state.getValueOrElse(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR) == AttachFace.CEILING;
        int dy = hanging ? 0 : restingHeight(host, parts, hit, dx, dz);
        Piece piece = new Piece(state, dx, dy, dz);
        // On the ground a piece needs what its block always needs, and so does one that hangs on the block beside
        // its space. A plant grows nowhere else.
        boolean needsItsOwnFooting = dy == 0 || Sharing.hangsOnNeighbour(state);
        if (needsItsOwnFooting ? !CellChanges.survivesAsPiece(state, level, pos) : state.getBlock() instanceof VegetationBlock) {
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
            double top = shape.max(Direction.Axis.Y, 0.5 + dx / 16.0, 0.5 + dz / 16.0);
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

    private static boolean fits(Piece piece, Piece host, List<Piece> parts) {
        VoxelShape shape = piece.outline();
        AABB box = shape.bounds();
        // Reaching into the space above is fine for a torch on a slab, but not for something solid.
        if (box.minY < -1.0E-4 || box.maxY > 1.5 || !piece.collision().isEmpty() && piece.collision().max(Direction.Axis.Y) > 1.5) {
            return false;
        }
        boolean flat = isFlat(shape);
        for (Piece other : all(host, parts)) {
            VoxelShape otherShape = other.outline();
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

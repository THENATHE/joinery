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

    /** Works out the placement, or returns null when the block can't share the space that was aimed at. */
    public static SharePlan find(Level level, Player player, InteractionHand hand, ItemStack stack, BlockHitResult hit) {
        ServerSettings settings = ServerSettings.in(level);
        if (!settings.sharedSpaces) {
            return null;
        }
        if (!(stack.getItem() instanceof BlockItem item) || !Sharing.canShare(item.getBlock().defaultBlockState())) {
            return null;
        }
        BlockPos target = targetOf(hit);
        BlockState existing = level.getBlockState(target);
        boolean empty = existing.canBeReplaced() && !Sharing.isStructural(existing) && CellLevel.find(level, target) == null;
        if (!empty && !Sharing.canShare(existing)) {
            return null;
        }
        Vec3 hitInCell = hit.getLocation().subtract(target.getX(), target.getY(), target.getZ());
        Direction face = hit.getDirection();
        Vec3 aim = hitInCell.add(face.getStepX() * 0.1, face.getStepY() * 0.1, face.getStepZ() * 0.1);
        Cell cell = CellLevel.find(level, target);
        Piece host = empty ? null : cell == null ? new Piece(existing, 0, 0, 0) : cell.host(existing);
        List<Piece> parts = cell == null || empty ? List.of() : cell.parts();
        if (parts.size() + 2 > settings.piecesPerSpace) {
            return null;
        }

        SharedContext context = new SharedContext(player, hand, stack, hit, target);
        SharePlan plan;
        if (Sharing.isStructural(item.getBlock().defaultBlockState())) {
            // Into an empty space these place the normal way.
            plan = empty ? null : structural(target, item, host, parts, aim);
        } else {
            BlockState state = ((BlockItemInvoker) item).joinery$getPlacementState(context);
            if (state == null && empty) {
                return null;
            }
            plan = small(target, state == null ? item.getBlock().defaultBlockState() : state, host, parts, hitInCell, aim, face);
        }
        return plan != null && isClearOfEntities(level, plan) ? plan : null;
    }

    /** The space the click points into: the block that was hit if its shape leaves room there, or the one in front. */
    private static BlockPos targetOf(BlockHitResult hit) {
        Vec3 inside = hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i()).scale(0.01));
        return BlockPos.containing(inside);
    }

    /** Picks the way round that fills the spot aimed at and touches nothing already there. */
    private static SharePlan structural(BlockPos pos, BlockItem item, Piece host, List<Piece> parts, Vec3 aim) {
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
            if (!contains(shape, aim) || !fits(piece, host, parts)) {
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

    private static SharePlan small(BlockPos pos, BlockState state, Piece host, List<Piece> parts, Vec3 hit, Vec3 aim, Direction face) {
        BlockState dry = state.hasProperty(BlockStateProperties.WATERLOGGED) && host != null
                ? state.setValue(BlockStateProperties.WATERLOGGED, false) : state;
        Piece centered = new Piece(dry, 0, 0, 0);
        VoxelShape shape = centered.outline();
        if (shape.isEmpty()) {
            return null;
        }
        int dx = 0;
        int dz = 0;
        if (isSlotSized(shape)) {
            dx = aim.x > 0.5 ? SLOT : -SLOT;
            dz = aim.z > 0.5 ? SLOT : -SLOT;
        }
        boolean hanging = dry.getValueOrElse(BlockStateProperties.HANGING, false);
        int dy = hanging ? 0 : restingHeight(host, parts, hit, dx, dz, face);
        Piece piece = new Piece(dry, dx, dy, dz);
        if (fits(piece, host, parts)) {
            return new SharePlan(pos, piece, host);
        }
        // A lone small block stands in the middle of its space; let it step aside for the second one.
        if (host != null && parts.isEmpty() && !host.isMoved() && !Sharing.isStructural(host.state()) && isSlotSized(host.outline())) {
            int[][] asides = {{-dx, dz}, {dx, -dz}, {-dx, -dz}};
            for (int[] aside : asides) {
                Piece moved = new Piece(host.state(), aside[0], 0, aside[1]);
                if (fits(piece, moved, List.of())) {
                    return new SharePlan(pos, piece, moved);
                }
            }
        }
        return null;
    }

    /** Narrow blocks that stand in the middle. A wall torch is narrow too, but belongs against its wall. */
    private static boolean isSlotSized(VoxelShape shape) {
        AABB box = shape.bounds();
        return box.getXsize() <= SMALL && box.getZsize() <= SMALL
                && Math.abs(box.getCenter().x - 0.5) < 0.07 && Math.abs(box.getCenter().z - 0.5) < 0.07;
    }

    /** How high the surface under the new piece is, in sixteenths: the one clicked, or the highest below the aim. */
    private static int restingHeight(Piece host, List<Piece> parts, Vec3 hit, int dx, int dz, Direction face) {
        if (face == Direction.UP) {
            return (int) Math.round(hit.y * 16);
        }
        double height = 0;
        for (Piece piece : all(host, parts)) {
            VoxelShape shape = piece.outline();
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
        boolean flat = box.getYsize() <= FLAT;
        for (Piece other : all(host, parts)) {
            VoxelShape otherShape = other.outline();
            boolean otherFlat = otherShape.max(Direction.Axis.Y) - otherShape.min(Direction.Axis.Y) <= FLAT;
            // A carpet may lie under or around anything that isn't another carpet or a building piece.
            if (flat != otherFlat && !Sharing.isStructural(flat ? other.state() : piece.state())) {
                continue;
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

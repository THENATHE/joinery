package com.thenathe.joinery.mounts;

import com.thenathe.joinery.shapes.Shapes;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Item frames and paintings hung anywhere on a surface. They stay vanilla entities with one attachment saying where
 * they are; one without it behaves exactly as vanilla has it.
 */
public final class Mounts implements ModInitializer {
    public static final double DEPTH = 1.0 / 16;
    static final double FRAME_SIZE = 0.75;

    private static final double TOUCHING = 1.0E-4;
    /** How far behind a frame or painting the surface is looked for. */
    private static final double BEHIND = 1.0 / 32;
    private static final double PAINTING_SAMPLE = 0.25;

    public static final AttachmentType<Mount> MOUNT = AttachmentRegistry.create(Shapes.id("mount"), builder ->
            builder.persistent(Mount.CODEC).syncWith(Mount.STREAM_CODEC, AttachmentSyncPredicate.all()));

    @Override
    public void onInitialize() {
        MountNetworking.register();
    }

    public static Mount of(Entity entity) {
        return entity.getAttached(MOUNT);
    }

    /** The way the front faces. */
    public static Direction front(HangingEntity entity, Mount mount) {
        return mount.surface().orElse(entity.getDirection());
    }

    /** Whether something off the grid still has its surface, and no block or other picture in its way. */
    public static boolean holds(HangingEntity entity, Mount mount) {
        return fits(entity.level(), roomFor(entity), front(entity, mount), entity instanceof ItemFrame, entity);
    }

    static boolean fits(Level level, AABB box, Direction front, boolean isFrame, HangingEntity self) {
        AABB room = box.deflate(TOUCHING);
        return level.noBlockCollision(self, room) && isBacked(level, box, front, isFrame) && isFree(level, room, self);
    }

    private static boolean isFree(Level level, AABB room, HangingEntity self) {
        List<HangingEntity> nearby = level.getEntitiesOfClass(HangingEntity.class, room, other -> other != self);
        return nearby.stream().noneMatch(other -> roomFor(other).intersects(room));
    }

    /** A framed map is drawn over the frame's edges, which vanilla doesn't count as being in the way. */
    private static AABB roomFor(HangingEntity entity) {
        AABB box = entity.getBoundingBox();
        return entity instanceof ItemFrame ? AABB.ofSize(box.getCenter(), Math.min(box.getXsize(), FRAME_SIZE),
                Math.min(box.getYsize(), FRAME_SIZE), Math.min(box.getZsize(), FRAME_SIZE)) : box;
    }

    /** A frame needs something behind its middle, so it can hang on a post; a painting needs all of it backed. */
    private static boolean isBacked(Level level, AABB box, Direction front, boolean isFrame) {
        Vec3 behind = box.getCenter().relative(front, -DEPTH / 2 - BEHIND);
        if (isFrame) {
            return isSolidAt(level, behind);
        }
        Direction.Axis across = front.getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
        Direction.Axis along = front.getAxis() == Direction.Axis.Y ? Direction.Axis.Z : Direction.Axis.Y;
        double halfWidth = (box.max(across) - box.min(across)) / 2;
        double halfHeight = (box.max(along) - box.min(along)) / 2;
        for (double a = -halfWidth + PAINTING_SAMPLE / 2; a < halfWidth; a += PAINTING_SAMPLE) {
            for (double b = -halfHeight + PAINTING_SAMPLE / 2; b < halfHeight; b += PAINTING_SAMPLE) {
                if (!isSolidAt(level, behind.relative(Direction.get(Direction.AxisDirection.POSITIVE, across), a)
                        .relative(Direction.get(Direction.AxisDirection.POSITIVE, along), b))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isSolidAt(Level level, Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
        if (!level.isLoaded(pos)) {
            // Nothing is known to be missing, so nothing falls off.
            return true;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getCollisionShape(level, pos).isEmpty()) {
            return false;
        }
        Vec3 inBlock = point.subtract(pos.getX(), pos.getY(), pos.getZ());
        return state.getShape(level, pos).toAabbs().stream().anyMatch(box -> box.contains(inBlock));
    }
}

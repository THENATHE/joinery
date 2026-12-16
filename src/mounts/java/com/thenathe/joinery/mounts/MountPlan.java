package com.thenathe.joinery.mounts;

import com.thenathe.joinery.config.ServerSettings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.PaintingVariantTags;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Where a frame or painting would hang, worked out the same way for the ghost and on the server.
 *
 * @param direction the direction the entity keeps, which for a painting lying flat is not the way it faces
 * @param variants  the paintings of the size that fits, or none for a frame
 */
public record MountPlan(BlockPos pos, Direction direction, Mount mount, AABB box, List<Holder<PaintingVariant>> variants) {
    private static final double SIXTEENTH = 1.0 / 16;
    /** Fine enough for any block's shape, coarse enough to drop the noise of looking at it from an angle. */
    private static final double SURFACE_GRID = 256;

    public static boolean isMountable(ItemStack stack) {
        return stack.is(Items.ITEM_FRAME) || stack.is(Items.GLOW_ITEM_FRAME) || stack.is(Items.PAINTING);
    }

    /** Returns null when nothing can hang at the spot aimed at. The middle snaps to steps of so many sixteenths. */
    public static MountPlan find(Level level, Player player, ItemStack stack, BlockHitResult hit, int step) {
        if (!isMountable(stack) || !ServerSettings.in(level).offGridMounts) {
            return null;
        }
        Direction front = hit.getDirection();
        Vec3 centre = snap(hit.getLocation(), front.getAxis(), step * SIXTEENTH).relative(front, Mounts.DEPTH / 2);
        BlockPos pos = BlockPos.containing(centre);
        if (!level.isInsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
            return null;
        }
        Vec3 inBlock = centre.subtract(Vec3.atLowerCornerOf(pos));
        if (!stack.is(Items.PAINTING)) {
            AABB box = sized(centre, front.getAxis(), Mounts.FRAME_SIZE, Mounts.FRAME_SIZE, front);
            return Mounts.fits(level, box, front, true, null)
                    ? new MountPlan(pos, front, new Mount(inBlock, Optional.empty()), box, List.of()) : null;
        }
        boolean flat = front.getAxis().isVertical();
        // Flat paintings lie the right way up for whoever hangs them.
        Direction direction = flat ? player.getDirection().getOpposite() : front;
        return painting(level, stack, centre, front, new MountPlan(pos, direction,
                new Mount(inBlock, flat ? Optional.of(front) : Optional.empty()), null, List.of()));
    }

    private static Vec3 snap(Vec3 hit, Direction.Axis through, double step) {
        return new Vec3(snap(hit.x, through == Direction.Axis.X, step), snap(hit.y, through == Direction.Axis.Y, step),
                snap(hit.z, through == Direction.Axis.Z, step));
    }

    private static double snap(double value, boolean isSurface, double step) {
        return isSurface ? Math.round(value * SURFACE_GRID) / SURFACE_GRID : Math.round(value / step) * step;
    }

    /** The largest painting that fits with its middle here, as vanilla hangs the largest that fits its spot. */
    private static MountPlan painting(Level level, ItemStack stack, Vec3 centre, Direction front, MountPlan plan) {
        List<Holder<PaintingVariant>> choices = new ArrayList<>();
        Holder<PaintingVariant> chosen = stack.get(DataComponents.PAINTING_VARIANT);
        if (chosen != null) {
            choices.add(chosen);
        } else {
            level.registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT).getTagOrEmpty(PaintingVariantTags.PLACEABLE).forEach(choices::add);
        }
        record Size(int width, int height) {}
        List<Size> sizes = choices.stream().map(variant -> new Size(variant.value().width(), variant.value().height())).distinct()
                .sorted(Comparator.comparingInt((Size size) -> size.width * size.height).reversed()
                        .thenComparing(Comparator.comparingInt(Size::width).reversed())).toList();
        for (Size size : sizes) {
            AABB box = sized(centre, plan.direction.getAxis(), size.width, size.height, front);
            if (Mounts.fits(level, box, front, false, null)) {
                return new MountPlan(plan.pos, plan.direction, plan.mount, box, choices.stream()
                        .filter(variant -> variant.value().width() == size.width && variant.value().height() == size.height).toList());
            }
        }
        return null;
    }

    private static AABB sized(Vec3 centre, Direction.Axis direction, double width, double height, Direction front) {
        if (front.getAxis() == Direction.Axis.Y) {
            return direction == Direction.Axis.X ? AABB.ofSize(centre, height, Mounts.DEPTH, width)
                    : AABB.ofSize(centre, width, Mounts.DEPTH, height);
        }
        return front.getAxis() == Direction.Axis.X ? AABB.ofSize(centre, Mounts.DEPTH, height, width)
                : AABB.ofSize(centre, width, height, Mounts.DEPTH);
    }

    HangingEntity create(Level level, ItemStack stack, Player player) {
        HangingEntity entity;
        if (stack.is(Items.PAINTING)) {
            entity = new Painting(level, pos, direction, Util.getRandom(variants, level.getRandom()));
        } else if (stack.is(Items.GLOW_ITEM_FRAME)) {
            entity = new GlowItemFrame(level, pos, direction);
        } else {
            entity = new ItemFrame(EntityTypes.ITEM_FRAME, level, pos, direction);
        }
        entity.setAttached(Mounts.MOUNT, mount);
        EntityType.<HangingEntity>createDefaultStackConfig(level, stack, player).apply(entity);
        return entity;
    }
}

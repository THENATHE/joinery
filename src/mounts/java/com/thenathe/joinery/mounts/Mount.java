package com.thenathe.joinery.mounts;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where a frame or painting hangs when it is off the grid.
 *
 * @param centre  its middle, counted from the corner of the block position the entity keeps
 * @param surface the way the front faces when that is up or down. Only paintings need it: vanilla keeps a horizontal
 *                direction for them, which then says which way up the picture is. A frame's own direction does both.
 */
public record Mount(Vec3 centre, Optional<Direction> surface) {
    public static final Codec<Mount> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Vec3.CODEC.fieldOf("centre").forGetter(Mount::centre),
            Direction.CODEC.optionalFieldOf("surface").forGetter(Mount::surface)).apply(instance, Mount::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, Mount> STREAM_CODEC = StreamCodec.composite(
            Vec3.STREAM_CODEC, Mount::centre, ByteBufCodecs.optional(Direction.STREAM_CODEC), Mount::surface, Mount::new);

    /** The room it takes up, given the box vanilla would use on the grid. */
    public AABB box(BlockPos pos, Direction direction, AABB onGrid) {
        Vec3 middle = Vec3.atLowerCornerOf(pos).add(centre);
        double width = direction.getAxis() == Direction.Axis.X ? onGrid.getZsize() : onGrid.getXsize();
        if (surface.isEmpty()) {
            return AABB.ofSize(middle, onGrid.getXsize(), onGrid.getYsize(), onGrid.getZsize());
        }
        double height = onGrid.getYsize();
        return direction.getAxis() == Direction.Axis.X
                ? AABB.ofSize(middle, height, Mounts.DEPTH, width) : AABB.ofSize(middle, width, Mounts.DEPTH, height);
    }

    public Mount rotated(Rotation rotation) {
        double x = centre.x - 0.5;
        double z = centre.z - 0.5;
        return switch (rotation) {
            case NONE -> this;
            case CLOCKWISE_90 -> at(0.5 - z, 0.5 + x);
            case CLOCKWISE_180 -> at(0.5 - x, 0.5 - z);
            case COUNTERCLOCKWISE_90 -> at(0.5 + z, 0.5 - x);
        };
    }

    public Mount mirrored(Mirror mirror) {
        return switch (mirror) {
            case NONE -> this;
            case LEFT_RIGHT -> at(centre.x, 1 - centre.z);
            case FRONT_BACK -> at(1 - centre.x, centre.z);
        };
    }

    /** A middle that lands on the far edge belongs to the next block along, and is counted from there. */
    private Mount at(double x, double z) {
        return new Mount(new Vec3(Mth.frac(x), centre.y, Mth.frac(z)), surface);
    }
}

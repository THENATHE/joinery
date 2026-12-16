package com.thenathe.joinery.client;

import com.thenathe.joinery.shapes.ShapeBoxes;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Cuts the faces of a full block down to a smaller box, keeping the texture where it was. */
final class QuadCropper {
    private static final float EPSILON = 1.0E-4f;

    private QuadCropper() {}

    /** True when the box's face on this side lies on the edge of the block, where a neighbour can hide it. */
    static boolean isOnBlockEdge(Direction side, ShapeBoxes.Box box) {
        boolean positive = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        return positive ? box.max(side.getAxis()) > 1 - EPSILON : box.min(side.getAxis()) < EPSILON;
    }

    /**
     * The part of a block face that the box shows, moved to the box's own face, or null when there is none. Corners
     * keep their order, so a face that was drawn turned stays turned.
     */
    static BakedQuad crop(BakedQuad quad, ShapeBoxes.Box box) {
        Direction.Axis facing = quad.direction().getAxis();
        boolean positive = quad.direction().getAxisDirection() == Direction.AxisDirection.POSITIVE;
        float plane = positive ? box.max(facing) : box.min(facing);
        Vector3f[] positions = new Vector3f[4];
        long[] uvs = new long[4];
        for (int vertex = 0; vertex < 4; vertex++) {
            Vector3fc original = quad.position(vertex);
            Vector3f moved = new Vector3f(
                    clamp(original.x(), box, Direction.Axis.X),
                    clamp(original.y(), box, Direction.Axis.Y),
                    clamp(original.z(), box, Direction.Axis.Z));
            uvs[vertex] = textureAt(quad, moved, facing);
            moved.setComponent(facing.ordinal(), plane);
            positions[vertex] = moved;
        }
        if (positions[0].distanceSquared(positions[2]) < EPSILON || positions[0].distanceSquared(positions[1]) < EPSILON
                || positions[1].distanceSquared(positions[2]) < EPSILON) {
            return null;
        }
        return new BakedQuad(positions[0], positions[1], positions[2], positions[3], uvs[0], uvs[1], uvs[2], uvs[3],
                quad.direction(), quad.materialInfo());
    }

    private static float clamp(float value, ShapeBoxes.Box box, Direction.Axis axis) {
        return Math.clamp(value, box.min(axis), box.max(axis));
    }

    /** The texture coordinate the original face has at a point, found from its two edges at the first corner. */
    private static long textureAt(BakedQuad quad, Vector3fc point, Direction.Axis facing) {
        Vector3fc origin = quad.position(0);
        Vector3f along = new Vector3f(quad.position(1)).sub(origin);
        Vector3f across = new Vector3f(quad.position(3)).sub(origin);
        Vector3f offset = new Vector3f(point).sub(origin);
        // Only distances within the face count.
        offset.setComponent(facing.ordinal(), 0);
        float s = along.lengthSquared() == 0 ? 0 : offset.dot(along) / along.lengthSquared();
        float t = across.lengthSquared() == 0 ? 0 : offset.dot(across) / across.lengthSquared();
        float u0 = UVPair.unpackU(quad.packedUV(0));
        float v0 = UVPair.unpackV(quad.packedUV(0));
        float u = u0 + s * (UVPair.unpackU(quad.packedUV(1)) - u0) + t * (UVPair.unpackU(quad.packedUV(3)) - u0);
        float v = v0 + s * (UVPair.unpackV(quad.packedUV(1)) - v0) + t * (UVPair.unpackV(quad.packedUV(3)) - v0);
        return UVPair.pack(u, v);
    }
}

package com.thenathe.joinery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thenathe.joinery.cells.Faces;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.core.Direction;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Draws what is laid out for the floor of a space on one of its walls or its ceiling. */
final class SurfaceLook {
    private static final Matrix3f[] TURNS = new Matrix3f[6];

    static {
        for (Direction surface : Direction.values()) {
            TURNS[surface.ordinal()] = new Matrix3f(turned(surface, Direction.EAST), turned(surface, Direction.UP),
                    turned(surface, Direction.SOUTH));
        }
    }

    private SurfaceLook() {}

    private static Vector3f turned(Direction surface, Direction onFloor) {
        return Faces.toWorld(surface, onFloor).step();
    }

    /** Runs a drawing with everything in it turned from the floor to a surface, about the middle of the space. */
    static void emitOn(Direction surface, QuadEmitter emitter, Runnable drawing) {
        if (surface == Direction.DOWN) {
            drawing.run();
            return;
        }
        Matrix3f turn = TURNS[surface.ordinal()];
        emitter.pushTransform(quad -> {
            Vector3f corner = new Vector3f();
            for (int vertex = 0; vertex < 4; vertex++) {
                quad.copyPos(vertex, corner).sub(0.5f, 0.5f, 0.5f);
                turn.transform(corner).add(0.5f, 0.5f, 0.5f);
                quad.pos(vertex, corner);
            }
            quad.nominalFace(quad.lightFace());
            return true;
        });
        drawing.run();
        emitter.popTransform();
    }

    static void turn(PoseStack pose, Direction surface) {
        if (surface != Direction.DOWN) {
            pose.translate(0.5, 0.5, 0.5);
            pose.mulPose(new Matrix4f(TURNS[surface.ordinal()]));
            pose.translate(-0.5, -0.5, -0.5);
        }
    }
}

package com.thenathe.joinery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thenathe.joinery.mounts.FrameVisibility;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

/** Switches item frames between visible and invisible, and outlines the invisible ones while shared placing is on. */
public final class FrameOutlines {
    private static final float LINE_WIDTH = 2.5f;
    private static final double RANGE = 32;
    private static final int ALPHA = 200;

    /** Found once a tick: going through every entity is too much for every frame drawn. */
    private static List<AABB> invisible = List.of();

    private FrameOutlines() {}

    /** Sneaking and using an empty hand on a frame, with shared placing on. Returns false for any other click. */
    public static boolean toggle(LocalPlayer player, Entity entity, InteractionHand hand) {
        if (!(entity instanceof ItemFrame) || hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()
                || !player.isShiftKeyDown() || !JoineryClient.isSharing() || player.isSpectator() || !player.mayBuild()) {
            return false;
        }
        ClientPlayNetworking.send(new FrameVisibility.Toggle(entity.getId()));
        return true;
    }

    static void tick(Minecraft client) {
        if (client.player == null || client.level == null || !JoineryClient.isSharing()) {
            invisible = List.of();
            return;
        }
        List<AABB> found = new ArrayList<>();
        for (Entity entity : client.level.entitiesForRendering()) {
            if (entity instanceof ItemFrame && entity.isInvisible() && entity.closerThan(client.player, RANGE)) {
                found.add(entity.getBoundingBox());
            }
        }
        invisible = found;
    }

    static void submit(LevelSubmitContext context) {
        Vec3 camera = context.levelState().cameraRenderState.pos;
        PoseStack pose = context.poseStack();
        for (AABB box : invisible) {
            pose.pushPose();
            pose.translate(box.minX - camera.x, box.minY - camera.y, box.minZ - camera.z);
            context.submitNodeCollector().submitShapeOutline(pose, Shapes.create(box.move(-box.minX, -box.minY, -box.minZ)),
                    RenderTypes.linesTranslucent(), ARGB.white(ALPHA), LINE_WIDTH, true);
            pose.popPose();
        }
    }
}

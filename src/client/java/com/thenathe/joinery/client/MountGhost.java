package com.thenathe.joinery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thenathe.joinery.mounts.MountNetworking;
import com.thenathe.joinery.mounts.MountPlan;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Direction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

/** Outlines where a frame or painting would hang off the grid, and hangs it there. */
public final class MountGhost {
    private static final float LINE_WIDTH = 2.5f;
    private static final double FRAME_WIDTH = 12 / 16.0;
    private static final double FRAME_DEPTH = 1 / 16.0;
    /** Looking for the largest painting that fits is too much work for every frame, so it is done once a tick. */
    private static AABB outline;

    private MountGhost() {}

    private static MountPlan plan(LocalPlayer player, InteractionHand hand, BlockHitResult hit) {
        if (!JoineryClient.isSharing() || player.isSpectator() || !player.mayBuild() || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        return MountPlan.find(player.level(), player, player.getItemInHand(hand), hit, ClientConfig.get().mountStep);
    }

    /** Sends the click to the server. Returns false when it isn't for hanging something off the grid. */
    public static boolean place(LocalPlayer player, InteractionHand hand, BlockHitResult hit) {
        if (plan(player, hand, hit) == null) {
            return false;
        }
        ClientPlayNetworking.send(new MountNetworking.Hang(hand, hit, ClientConfig.get().mountStep));
        return true;
    }

    static void tick(Minecraft client) {
        outline = null;
        if (client.player == null || !ClientConfig.get().ghost || !(client.hitResult instanceof BlockHitResult hit)) {
            return;
        }
        for (InteractionHand hand : InteractionHand.values()) {
            MountPlan plan = plan(client.player, hand, hit);
            if (plan != null) {
                outline = plan.box();
                return;
            }
            ItemStack stack = client.player.getItemInHand(hand);
            boolean frame = stack.is(Items.ITEM_FRAME) || stack.is(Items.GLOW_ITEM_FRAME);
            if (frame && ClientConfig.get().ghostMounts == GhostWhen.ALWAYS && !JoineryClient.isSharing()
                    && hit.getType() == HitResult.Type.BLOCK) {
                outline = ordinaryFrame(hit);
                return;
            }
        }
    }

    /**
     * Where an ordinary click hangs a frame: in the middle of the face that was clicked. A painting has no such
     * outline, because the game picks its size at random when it is hung.
     */
    private static AABB ordinaryFrame(BlockHitResult hit) {
        Direction face = hit.getDirection();
        Vec3 middle = Vec3.atCenterOf(hit.getBlockPos()).add(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(0.5 + FRAME_DEPTH / 2));
        double x = face.getAxis() == Direction.Axis.X ? FRAME_DEPTH / 2 : FRAME_WIDTH / 2;
        double y = face.getAxis() == Direction.Axis.Y ? FRAME_DEPTH / 2 : FRAME_WIDTH / 2;
        double z = face.getAxis() == Direction.Axis.Z ? FRAME_DEPTH / 2 : FRAME_WIDTH / 2;
        return new AABB(middle.x - x, middle.y - y, middle.z - z, middle.x + x, middle.y + y, middle.z + z);
    }

    static void submit(LevelSubmitContext context) {
        if (outline == null) {
            return;
        }
        Vec3 camera = context.levelState().cameraRenderState.pos;
        PoseStack pose = context.poseStack();
        pose.pushPose();
        pose.translate(outline.minX - camera.x, outline.minY - camera.y, outline.minZ - camera.z);
        context.submitNodeCollector().submitShapeOutline(pose,
                Shapes.create(outline.move(-outline.minX, -outline.minY, -outline.minZ)), RenderTypes.linesTranslucent(),
                ARGB.white(ClientConfig.get().ghostAlpha()), LINE_WIDTH, true);
        pose.popPose();
    }
}

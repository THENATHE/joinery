package com.thenathe.joinery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thenathe.joinery.mounts.MountNetworking;
import com.thenathe.joinery.mounts.MountPlan;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import java.util.List;
import com.thenathe.joinery.mounts.PaintingSize;
import com.thenathe.joinery.mounts.PaintingSizes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.level.Level;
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
        if (client.player == null || !ClientConfig.get().showsGhosts() || !(client.hitResult instanceof BlockHitResult hit)) {
            return;
        }
        for (InteractionHand hand : InteractionHand.values()) {
            MountPlan plan = plan(client.player, hand, hit);
            if (plan != null) {
                outline = plan.box();
                return;
            }
            ItemStack stack = client.player.getItemInHand(hand);
            boolean ordinary = ClientConfig.get().inForce(ClientConfig.get().ghostMounts) == GhostWhen.ALWAYS && !JoineryClient.isSharing()
                    && hit.getType() == HitResult.Type.BLOCK;
            if (ordinary && (stack.is(Items.ITEM_FRAME) || stack.is(Items.GLOW_ITEM_FRAME))) {
                outline = onFace(hit, FRAME_WIDTH);
                return;
            }
            if (ordinary && stack.is(Items.PAINTING)) {
                outline = ordinaryPainting(client.player, stack, hit);
                return;
            }
        }
    }

    /** A thin square in the middle of the face that was clicked, which is where an ordinary click hangs a frame. */
    private static AABB onFace(BlockHitResult hit, double width) {
        Direction face = hit.getDirection();
        Vec3 middle = Vec3.atCenterOf(hit.getBlockPos()).add(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(0.5 + FRAME_DEPTH / 2));
        double x = face.getAxis() == Direction.Axis.X ? FRAME_DEPTH / 2 : width / 2;
        double y = face.getAxis() == Direction.Axis.Y ? FRAME_DEPTH / 2 : width / 2;
        double z = face.getAxis() == Direction.Axis.Z ? FRAME_DEPTH / 2 : width / 2;
        return new AABB(middle.x - x, middle.y - y, middle.z - z, middle.x + x, middle.y + y, middle.z + z);
    }

    /**
     * Where an ordinary click hangs a painting. With a size picked, or a painting that names its picture, that is
     * where a painting of that size goes. Left to the game, the size is only chosen on the server when the painting
     * is hung, so the face that was clicked is outlined instead.
     */
    private static AABB ordinaryPainting(LocalPlayer player, ItemStack stack, BlockHitResult hit) {
        Direction face = hit.getDirection();
        if (face.getAxis().isVertical()) {
            return null;
        }
        Level level = player.level();
        Holder<PaintingVariant> named = stack.get(DataComponents.PAINTING_VARIANT);
        PaintingSize size = named != null ? PaintingSize.of(named) : PaintingSizes.chosen(player);
        if (size == null) {
            return onFace(hit, 1);
        }
        BlockPos pos = hit.getBlockPos().relative(face);
        for (Holder<PaintingVariant> variant : named != null ? List.of(named) : PaintingSize.placeable(level)) {
            if (size.matches(variant)) {
                Painting painting = new Painting(level, pos, face, variant);
                return painting.canBePlaced() ? painting.getBoundingBox() : null;
            }
        }
        return null;
    }

    /** The outline as it was last worked out, or null when there is none. */
    public static AABB outline() {
        return outline;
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

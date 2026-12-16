package com.thenathe.joinery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.CellNetworking;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.SharePlan;
import com.thenathe.joinery.shapes.ShapeBlock;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Shows where the held block would go, and places it there. */
public final class PlacementGhost {
    private PlacementGhost() {}

    /** The placement a click would make now, or null when the click should act as it normally does. */
    private static SharePlan plan(LocalPlayer player, InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSpectator() || !player.mayBuild() || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        if (!JoineryClient.isSharing() && !completesShape(player, stack, hit)) {
            return null;
        }
        return SharePlan.find(player.level(), player, hand, stack, hit);
    }

    /**
     * A generated shape fills in the rest of a space that already holds one without any key, as a second slab does.
     * These blocks have no vanilla behaviour to keep.
     */
    private static boolean completesShape(LocalPlayer player, ItemStack stack, BlockHitResult hit) {
        if (!(stack.getItem() instanceof BlockItem item) || !(item.getBlock() instanceof ShapeBlock)) {
            return false;
        }
        Vec3 inside = hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i()).scale(0.01));
        var target = BlockPos.containing(inside);
        return player.level().getBlockState(target).getBlock() instanceof ShapeBlock || CellLevel.find(player.level(), target) != null;
    }

    /** Sends the placement to the server. Returns false when the click isn't a shared one. */
    public static boolean place(LocalPlayer player, InteractionHand hand, BlockHitResult hit) {
        if (plan(player, hand, hit) == null) {
            return false;
        }
        ClientPlayNetworking.send(new CellNetworking.Place(hand, hit));
        return true;
    }

    static void submit(LevelSubmitContext context) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || !ClientConfig.get().ghost || !(client.hitResult instanceof BlockHitResult hit)) {
            return;
        }
        SharePlan plan = null;
        for (InteractionHand hand : InteractionHand.values()) {
            plan = plan == null ? plan(client.player, hand, hit) : plan;
        }
        if (plan == null) {
            return;
        }
        Piece piece = plan.piece();
        List<BlockStateModelPart> parts = new ArrayList<>();
        client.getModelManager().getBlockStateModelSet().get(piece.state())
                .collectParts(RandomSource.create(piece.state().getSeed(plan.pos())), parts);
        Vec3 camera = context.levelState().cameraRenderState.pos;
        PoseStack pose = context.poseStack();
        pose.pushPose();
        pose.translate(plan.pos().getX() - camera.x + piece.dx() / 16.0, plan.pos().getY() - camera.y + piece.dy() / 16.0,
                plan.pos().getZ() - camera.z + piece.dz() / 16.0);
        // A hair larger, so a ghost against another block's face doesn't flicker.
        pose.translate(0.5, 0.5, 0.5);
        pose.scale(1.002f, 1.002f, 1.002f);
        pose.translate(-0.5, -0.5, -0.5);
        QuadInstance look = new QuadInstance();
        look.setColor(ARGB.white(ClientConfig.get().ghostAlpha()));
        look.setLightCoords(LightCoordsUtil.FULL_BRIGHT);
        look.setOverlayCoords(OverlayTexture.NO_OVERLAY);
        context.submitNodeCollector().submitCustomGeometry(pose, RenderTypes.translucentMovingBlock(), (at, buffer) -> {
            for (BlockStateModelPart part : parts) {
                for (Direction side : Direction.values()) {
                    part.getQuads(side).forEach(quad -> buffer.putBakedQuad(at, quad, look));
                }
                for (BakedQuad quad : part.getQuads(null)) {
                    buffer.putBakedQuad(at, quad, look);
                }
            }
        });
        pose.popPose();
    }
}

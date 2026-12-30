package com.thenathe.joinery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.CellNetworking;
import com.thenathe.joinery.cells.Faces;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.MiniLinks;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.SharePlan;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.context.BlockPlaceContext;
import com.thenathe.joinery.cells.mixin.BlockItemInvoker;
import com.thenathe.joinery.cells.Sharing;
import com.thenathe.joinery.frame.BuildingFrame;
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
    private static List<GhostPart> shown = List.of();

    private PlacementGhost() {}

    /** The shared placement a click would make now, or null when the click should act as it normally does. */
    private static SharePlan plan(LocalPlayer player, InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = BuildingFrame.stackToPlace(player.getItemInHand(hand));
        if (player.isSpectator() || !player.mayBuild() || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        if (!JoineryClient.isSharing() && !completesShape(player, stack, hit)) {
            return null;
        }
        return SharePlan.find(player.level(), player, hand, stack, hit, ClientConfig.get().autoPlace, ClientConfig.get().smallRedstone);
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
        ClientPlayNetworking.send(new CellNetworking.Place(hand, hit, ClientConfig.get().autoPlace, ClientConfig.get().smallRedstone));
        return true;
    }

    /** When the ghost shows for the block in this stack, by the kind of block it is. Null for anything else. */
    private static GhostWhen ghostFor(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) {
            return null;
        }
        ClientConfig config = ClientConfig.get();
        BlockState state = item.getBlock().defaultBlockState();
        if (Sharing.isStructural(state)) {
            return config.inForce(config.ghostShapes);
        }
        return config.inForce(Sharing.canShare(state) ? config.ghostSmall : config.ghostBlocks);
    }

    /** What the game itself would put down for the held block: the ghost for a click that isn't a shared one. */
    private static List<GhostPart> ordinaryPlacement(LocalPlayer player, InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = BuildingFrame.stackToPlace(player.getItemInHand(hand));
        if (player.isSpectator() || !player.mayBuild() || hit.getType() != HitResult.Type.BLOCK) {
            return List.of();
        }
        BlockPlaceContext context = new BlockPlaceContext(player, hand, stack, hit);
        if (!context.canPlace()) {
            return List.of();
        }
        // Scaffolding goes on at the end of the row that was clicked.
        context = ((BlockItem) stack.getItem()).updatePlacementContext(context);
        if (context == null) {
            return List.of();
        }
        BlockState state = ((BlockItemInvoker) stack.getItem()).joinery$getPlacementState(context);
        return state == null ? List.of() : GhostPart.placedBy(state, context.getClickedPos());
    }

    private static List<GhostPart> find(Minecraft client) {
        if (client.player == null || !ClientConfig.get().showsGhosts() || !(client.hitResult instanceof BlockHitResult hit)) {
            return List.of();
        }
        for (InteractionHand hand : InteractionHand.values()) {
            GhostWhen when = ghostFor(BuildingFrame.stackToPlace(client.player.getItemInHand(hand)));
            if (when == null) {
                continue;
            }
            SharePlan plan = plan(client.player, hand, hit);
            if (plan != null) {
                return List.of(new GhostPart(plan.pos(), plan.piece()));
            }
            if (when == GhostWhen.ALWAYS || JoineryClient.isSharing()) {
                List<GhostPart> parts = ordinaryPlacement(client.player, hand, hit);
                if (!parts.isEmpty()) {
                    return parts;
                }
            }
        }
        return List.of();
    }

    static void submit(LevelSubmitContext context) {
        shown = find(Minecraft.getInstance());
        shown.forEach(part -> draw(context, part.pos(), part.piece()));
    }

    /** What the ghost showed in the last frame. */
    public static List<GhostPart> shown() {
        return shown;
    }

    private static void draw(LevelSubmitContext context, BlockPos pos, Piece piece) {
        Minecraft client = Minecraft.getInstance();
        List<BlockStateModelPart> parts = new ArrayList<>();
        // A small line is shown with the arms it will have.
        BlockState look = Mini.isWire(piece) ? MiniLinks.drawn(MiniLinks.View.of(client.level), pos, piece) : piece.state();
        client.getModelManager().getBlockStateModelSet().get(look).collectParts(RandomSource.create(look.getSeed(pos)), parts);
        Vec3 camera = context.levelState().cameraRenderState.pos;
        PoseStack pose = context.poseStack();
        pose.pushPose();
        pose.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
        if (Mini.is(piece)) {
            SurfaceLook.turn(pose, piece.heldFrom());
        }
        Piece lying = Mini.is(piece) ? Faces.toFloor(piece) : piece;
        pose.translate(lying.dx() / 16.0, lying.dy() / 16.0, lying.dz() / 16.0);
        // A hair larger, so a ghost against another block's face doesn't flicker.
        pose.translate(0.5, 0.5, 0.5);
        pose.scale(1.002f, 1.002f, 1.002f);
        pose.translate(-0.5, -0.5, -0.5);
        if (Mini.is(lying)) {
            // Half size, standing on the middle of its own floor.
            pose.translate(0.5, 0, 0.5);
            pose.scale(0.5f, 0.5f, 0.5f);
            pose.translate(-0.5, 0, -0.5);
        }
        QuadInstance tint = new QuadInstance();
        tint.setColor(ARGB.white(ClientConfig.get().ghostAlpha()));
        tint.setLightCoords(LightCoordsUtil.FULL_BRIGHT);
        tint.setOverlayCoords(OverlayTexture.NO_OVERLAY);
        context.submitNodeCollector().submitCustomGeometry(pose, RenderTypes.translucentMovingBlock(), (at, buffer) -> {
            for (BlockStateModelPart part : parts) {
                for (Direction side : Direction.values()) {
                    part.getQuads(side).forEach(quad -> buffer.putBakedQuad(at, quad, tint));
                }
                for (BakedQuad quad : part.getQuads(null)) {
                    buffer.putBakedQuad(at, quad, tint);
                }
            }
        });
        pose.popPose();
    }
}

package com.thenathe.joinery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.Piece;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.state.level.BlockBreakingRenderState;
import net.minecraft.world.phys.Vec3;

/** Where the cracks go in a shared space: on the piece that is being mined. */
public final class MiningLook {
    public static final RenderStateDataKey<Vec3> OFFSET = RenderStateDataKey.create(() -> "joinery:piece_offset");

    private static final RenderStateDataKey<Boolean> HALF_SIZE = RenderStateDataKey.create(() -> "joinery:half_size");

    private MiningLook() {}

    /** Draws the cracks as small as the piece, standing on the middle of its own floor. */
    public static void shrink(PoseStack pose, BlockBreakingRenderState breaking) {
        if (breaking.getDataOrDefault(HALF_SIZE, false)) {
            pose.translate(0.25, 0, 0.25);
            pose.scale(0.5f, 0.5f, 0.5f);
        }
    }

    public static BlockBreakingRenderState of(BlockBreakingRenderState breaking, int player) {
        Cell cell = ClientCells.get(breaking.blockPos());
        if (cell == null) {
            return breaking;
        }
        Piece mined = PieceMining.minedBy(player, breaking.blockPos());
        Piece piece = mined == null ? cell.host(breaking.blockState()) : mined;
        BlockBreakingRenderState look = new BlockBreakingRenderState(breaking.blockPos(), piece.state(), breaking.progress());
        look.setData(OFFSET, new Vec3(piece.dx() / 16.0, piece.dy() / 16.0, piece.dz() / 16.0));
        look.setData(HALF_SIZE, Mini.is(piece) && !Mini.isWhole(piece));
        return look;
    }
}

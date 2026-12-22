package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.Piece;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.state.level.BlockBreakingRenderState;
import net.minecraft.world.phys.Vec3;

/** Where the cracks go in a shared space: on the piece that is being mined. */
public final class MiningLook {
    public static final RenderStateDataKey<Vec3> OFFSET = RenderStateDataKey.create(() -> "joinery:piece_offset");

    private MiningLook() {}

    public static BlockBreakingRenderState of(BlockBreakingRenderState breaking, int player) {
        Cell cell = ClientCells.get(breaking.blockPos());
        if (cell == null) {
            return breaking;
        }
        Piece mined = PieceMining.minedBy(player, breaking.blockPos());
        Piece piece = mined == null ? cell.host(breaking.blockState()) : mined;
        BlockBreakingRenderState look = new BlockBreakingRenderState(breaking.blockPos(), piece.state(), breaking.progress());
        look.setData(OFFSET, new Vec3(piece.dx() / 16.0, piece.dy() / 16.0, piece.dz() / 16.0));
        return look;
    }
}

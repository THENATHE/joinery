package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.CellChanges;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.CellNetworking;
import com.thenathe.joinery.cells.Cells;
import com.thenathe.joinery.cells.Piece;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;

/** Mines one piece of a shared space by making it the space's host first, here and on the server. */
public final class PieceMining {
    private PieceMining() {}

    private static Piece aimedPiece(BlockPos pos) {
        Minecraft client = Minecraft.getInstance();
        return client.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(pos)
                ? Cells.pieceAt(client.level, pos, hit.getLocation()) : null;
    }

    public static boolean isAnotherPiece(BlockPos pos) {
        Piece piece = aimedPiece(pos);
        var level = Minecraft.getInstance().level;
        return piece != null && !piece.equals(CellLevel.of(level).get(pos).host(level.getBlockState(pos)));
    }

    public static void focus(BlockPos pos) {
        if (isAnotherPiece(pos)) {
            Piece piece = aimedPiece(pos);
            ClientPlayNetworking.send(new CellNetworking.Focus(pos, piece));
            CellChanges.focus(Minecraft.getInstance().level, pos, piece);
        }
    }

    /** Shows what is left of the space without waiting for the server. */
    public static void hostMined(BlockPos pos) {
        CellChanges.hostRemoved(Minecraft.getInstance().level, pos);
    }
}

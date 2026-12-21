package com.thenathe.joinery.client.jade;

import com.thenathe.joinery.cells.Cells;
import com.thenathe.joinery.cells.Piece;
import net.minecraft.world.phys.HitResult;
import snownee.jade.api.Accessor;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;

/**
 * Only loaded when Jade is installed. Jade reads the block the world stores, which in a shared space is the host;
 * this hands it the piece under the crosshair instead.
 */
public final class JoineryJadePlugin implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.addRayTraceCallback((HitResult hit, Accessor<?> accessor, Accessor<?> original) -> {
            if (!(accessor instanceof BlockAccessor block)) {
                return accessor;
            }
            Piece piece = Cells.pieceAt(block.getLevel(), block.getPosition(), block.getHitResult().getLocation());
            if (piece == null || piece.state() == block.getBlockState()) {
                return accessor;
            }
            return registration.blockAccessor().from(block).blockState(piece.state()).build();
        });
    }
}

package com.thenathe.joinery.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.client.PieceMining;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The sound and the bits that fly off while a piece of a shared space is mined are the piece's. */
@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
    @ModifyExpressionValue(method = "addBreakingBlockEffects", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState joinery$effectsOfPiece(BlockState host, @Local(argsOnly = true) BlockPos pos) {
        Piece piece = PieceMining.minedAt(pos);
        return piece == null ? host : piece.state();
    }

    @ModifyExpressionValue(method = "addBreakingParticles", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape joinery$particlesAtPiece(VoxelShape space, @Local(argsOnly = true) BlockPos pos) {
        Piece piece = PieceMining.minedAt(pos);
        return piece == null || piece.outline().isEmpty() ? space : piece.outline();
    }
}

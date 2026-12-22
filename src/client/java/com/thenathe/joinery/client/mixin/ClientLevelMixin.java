package com.thenathe.joinery.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.client.PieceEffects;
import com.thenathe.joinery.client.PieceMining;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** What is heard and seen flying off in a shared space comes from its pieces: when one is mined, and from torches that burn. */
@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
    @WrapOperation(method = "doAnimateTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;animateTick(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private void joinery$animatePieces(Block block, BlockState state, Level level, BlockPos pos, RandomSource random, Operation<Void> original) {
        PieceEffects.animate(pos, state, piece -> original.call(piece.getBlock(), piece, level, pos, random));
    }

    @WrapMethod(method = "doAddParticle")
    private void joinery$moveParticle(ParticleOptions particle, boolean overrideLimiter, boolean alwaysShow, double x, double y, double z,
            double xd, double yd, double zd, Operation<Void> original) {
        Vec3 moved = PieceEffects.moved();
        original.call(particle, overrideLimiter, alwaysShow, x + moved.x, y + moved.y, z + moved.z, xd, yd, zd);
    }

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

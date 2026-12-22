package com.thenathe.joinery.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.joinery.cells.Cells;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.Posts;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelExtractor.class)
abstract class LevelExtractorMixin {
    @Shadow private ClientLevel level;

    /** Outlines the piece under the crosshair rather than everything in its space. */
    @ModifyExpressionValue(method = "extractBlockOutline", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape joinery$outlinePiece(VoxelShape shape, @Local BlockHitResult hit) {
        Piece piece = Cells.pieceAt(level, hit.getBlockPos(), hit.getLocation());
        return piece == null ? shape : Posts.outline(level, hit.getBlockPos(), piece);
    }
}

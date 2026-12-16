package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thenathe.joinery.cells.CellChanges;
import net.minecraft.core.component.BlockTransformer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;

/** Axes and other tools change the piece that was clicked. */
@Mixin(BlockTransformer.class)
abstract class BlockTransformerMixin {
    @WrapMethod(method = "transformBlock")
    private InteractionResult joinery$changeClickedPiece(UseOnContext context, Operation<InteractionResult> original) {
        return CellChanges.useOnPiece(context, () -> original.call(context));
    }
}

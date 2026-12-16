package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thenathe.joinery.cells.CellChanges;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.HoneycombItem;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;

/** Honeycomb in a hand waxes the piece that was clicked. Only dispensers wax by the block transformers. */
@Mixin(HoneycombItem.class)
abstract class HoneycombItemMixin {
    @WrapMethod(method = "useOn")
    private InteractionResult joinery$waxClickedPiece(UseOnContext context, Operation<InteractionResult> original) {
        return CellChanges.useOnPiece(context, () -> original.call(context));
    }
}

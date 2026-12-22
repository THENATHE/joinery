package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thenathe.joinery.cells.CellChanges;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;

/** Lights the candle that was clicked, also where another piece is the block in the world. */
@Mixin({FlintAndSteelItem.class, FireChargeItem.class})
abstract class FireLightingItemMixin {
    @WrapMethod(method = "useOn")
    private InteractionResult joinery$lightClickedPiece(UseOnContext context, Operation<InteractionResult> original) {
        return CellChanges.useOnPiece(context, () -> original.call(context));
    }
}

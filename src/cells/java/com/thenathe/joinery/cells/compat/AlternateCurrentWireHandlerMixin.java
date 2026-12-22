package com.thenathe.joinery.cells.compat;

import com.thenathe.joinery.cells.CellSignals;
import com.thenathe.joinery.cells.PortBlock;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Alternate Current (Space Walker, MIT) works out the power of full-size dust itself, from the blocks around each
 * piece of dust. A lever, button or torch sharing the dust's own space is not around it, and one that shares a space
 * nearby isn't always seen, so their power is added to what the dust gets from outside. The same place is marked as dust asking, so a small line doesn't power the dust through a
 * solid block. This lives in a mixin file of its own that is allowed to fail: should a later version of
 * that mod be built differently, the only loss is these two cases.
 */
@Pseudo
@Mixin(targets = "alternate.current.wire.WireHandler", remap = false)
abstract class AlternateCurrentWireHandlerMixin {
    @Shadow @Final private ServerLevel level;

    @Inject(method = "getExternalPower", at = @At("HEAD"), remap = false)
    private void joinery$dustStartsAsking(@Coerce Object wire, CallbackInfoReturnable<Integer> callback) {
        PortBlock.dustAsks(true);
    }

    @Inject(method = "getExternalPower", at = @At("RETURN"), cancellable = true, remap = false)
    private void joinery$fromOwnSpace(@Coerce Object wire, CallbackInfoReturnable<Integer> callback) {
        PortBlock.dustAsks(false);
        if (wire instanceof AlternateCurrentNodeAccessor node) {
            int own = CellSignals.intoDust(level, node.joinery$pos());
            if (own > callback.getReturnValue()) {
                callback.setReturnValue(own);
            }
        }
    }
}

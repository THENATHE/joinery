package com.thenathe.joinery.cells.compat;

import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where one of Alternate Current's wires lies. Only applied when that mod is installed. */
@Pseudo
@Mixin(targets = "alternate.current.wire.Node", remap = false)
public interface AlternateCurrentNodeAccessor {
    @Accessor(value = "pos", remap = false)
    BlockPos joinery$pos();
}

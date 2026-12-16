package com.thenathe.joinery.cells.mixin;

import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.CellStore;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Level.class)
abstract class LevelMixin implements CellLevel {
    @Unique private final CellStore joinery$cells = new CellStore();

    @Override
    public CellStore joinery$cells() {
        return joinery$cells;
    }
}

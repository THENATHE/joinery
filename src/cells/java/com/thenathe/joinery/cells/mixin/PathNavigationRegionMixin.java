package com.thenathe.joinery.cells.mixin;

import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.CellStore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(PathNavigationRegion.class)
abstract class PathNavigationRegionMixin implements CellLevel {
    @Shadow @Final protected Level level;

    @Override
    public CellStore joinery$cells() {
        return CellLevel.of(level);
    }
}

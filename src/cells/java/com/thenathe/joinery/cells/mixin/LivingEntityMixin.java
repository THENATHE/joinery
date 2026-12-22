package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.CellLevel;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
    @Shadow private Optional<BlockPos> lastClimbablePos;

    /** A ladder can be climbed when it isn't the block in the world as well. */
    @ModifyReturnValue(method = "onClimbable", at = @At("RETURN"))
    private boolean joinery$climbPieces(boolean climbable) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (climbable || self.isSpectator() || self.isFallFlying()) {
            return climbable;
        }
        BlockPos pos = self.blockPosition();
        Cell cell = CellLevel.find(self.level(), pos);
        if (cell == null || cell.parts().stream().noneMatch(part -> part.state().is(BlockTags.CLIMBABLE))) {
            return false;
        }
        lastClimbablePos = Optional.of(pos);
        return true;
    }
}

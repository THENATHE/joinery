package com.thenathe.joinery.cells.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thenathe.joinery.cells.Posts;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A fence or wall placed beside a space of posts holds out an arm to the posts on its side of that space, and none to a
 * space whose posts all stand on the far side. The game would go by the block the world holds there.
 */
@Mixin(BlockItem.class)
abstract class BlockItemMixin {
    @ModifyReturnValue(method = "getPlacementState", at = @At("RETURN"))
    private BlockState joinery$armsTowardsPosts(BlockState state, BlockPlaceContext context) {
        return state == null ? null : Posts.besidePosts(state, context.getLevel(), context.getClickedPos());
    }
}

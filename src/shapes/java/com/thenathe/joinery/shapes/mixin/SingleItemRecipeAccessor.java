package com.thenathe.joinery.shapes.mixin;

import net.minecraft.world.item.crafting.SingleItemRecipe;
import net.minecraft.world.item.ItemStackTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SingleItemRecipe.class)
public interface SingleItemRecipeAccessor {
    @Accessor("result")
    ItemStackTemplate joinery$result();
}

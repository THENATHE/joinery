package com.thenathe.joinery.shapes.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thenathe.joinery.shapes.ShapeData;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(RecipeMap.class)
abstract class RecipeMapMixin {
    @ModifyExpressionValue(method = "create",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/HolderLookup;listElements()Ljava/util/stream/Stream;"))
    private static Stream<Holder.Reference<Recipe<?>>> joinery$withoutShapeRecipes(Stream<Holder.Reference<Recipe<?>>> recipes) {
        return recipes.filter(recipe -> !ShapeData.isShapeRecipe(recipe.value()));
    }
}

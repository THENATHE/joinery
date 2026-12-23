package com.thenathe.joinery.probe;

import com.mojang.serialization.MapCodec;
import com.thenathe.joinery.config.ServerSettings;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.level.Level;

/** A shapeless recipe that gives nothing while the world rule for the redstone probe is off. */
public record ProbeRecipe(ShapelessRecipe recipe) implements CraftingRecipe {
    private static final MapCodec<ProbeRecipe> CODEC = ShapelessRecipe.MAP_CODEC.xmap(ProbeRecipe::new, ProbeRecipe::recipe);
    private static final StreamCodec<RegistryFriendlyByteBuf, ProbeRecipe> STREAM_CODEC =
            ShapelessRecipe.STREAM_CODEC.map(ProbeRecipe::new, ProbeRecipe::recipe);
    public static final RecipeSerializer<ProbeRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, STREAM_CODEC);

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return ServerSettings.in(level).allowsProbe() && recipe.matches(input, level);
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        return recipe.assemble(input);
    }

    @Override
    public RecipeSerializer<ProbeRecipe> getSerializer() {
        return SERIALIZER;
    }

    @Override
    public CraftingBookCategory category() {
        return recipe.category();
    }

    @Override
    public String group() {
        return recipe.group();
    }

    @Override
    public boolean showNotification() {
        return recipe.showNotification();
    }

    @Override
    public PlacementInfo placementInfo() {
        return recipe.placementInfo();
    }

    @Override
    public List<RecipeDisplay> display() {
        return recipe.display();
    }
}

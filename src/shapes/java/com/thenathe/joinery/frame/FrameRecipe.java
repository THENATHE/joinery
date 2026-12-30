package com.thenathe.joinery.frame;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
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

/** A shapeless recipe whose result keeps what was in the box that went into it. */
public record FrameRecipe(ShapelessRecipe recipe) implements CraftingRecipe {
    private static final MapCodec<FrameRecipe> CODEC = ShapelessRecipe.MAP_CODEC.xmap(FrameRecipe::new, FrameRecipe::recipe);
    private static final StreamCodec<RegistryFriendlyByteBuf, FrameRecipe> STREAM_CODEC =
            ShapelessRecipe.STREAM_CODEC.map(FrameRecipe::new, FrameRecipe::recipe);
    public static final RecipeSerializer<FrameRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, STREAM_CODEC);

    /** What a shulker box keeps when it is broken. Anything else on the item belongs to the box, such as a look of its own. */
    private static final List<DataComponentType<?>> KEPT = List.of(
            DataComponents.CONTAINER, DataComponents.CONTAINER_LOOT, DataComponents.LOCK, DataComponents.CUSTOM_NAME);

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return recipe.matches(input, level);
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        ItemStack result = recipe.assemble(input);
        input.items().stream().filter(stack -> stack.has(DataComponents.CONTAINER)).findFirst()
                .ifPresent(box -> KEPT.forEach(type -> copy(type, box, result)));
        return result;
    }

    private static <T> void copy(DataComponentType<T> type, ItemStack from, ItemStack to) {
        T value = from.get(type);
        if (value != null) {
            to.set(type, value);
        }
    }

    @Override
    public RecipeSerializer<FrameRecipe> getSerializer() {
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

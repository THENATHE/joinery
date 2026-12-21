package com.thenathe.joinery.shapes;

import com.thenathe.joinery.shapes.mixin.IngredientAccessor;
import com.thenathe.joinery.shapes.mixin.ShapedRecipeAccessor;
import com.thenathe.joinery.shapes.mixin.ShapelessRecipeAccessor;
import com.thenathe.joinery.shapes.mixin.SingleItemRecipeAccessor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagEntry;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;

/** What the generated shapes take from the data packs, and the recipes that shape switching replaces. */
public final class ShapeData {
    private ShapeData() {}

    /** Puts each generated shape in every tag that names the block it came from, so tools and fire treat it alike. */
    public static void inheritTags(Map<Identifier, List<TagLoader.EntryWithSource>> tags) {
        Map<Identifier, List<Identifier>> generated = new HashMap<>();
        for (ShapeBlock block : Shapes.generated()) {
            generated.computeIfAbsent(BuiltInRegistries.BLOCK.getKey(block.source()), key -> new ArrayList<>())
                    .add(BuiltInRegistries.BLOCK.getKey(block));
        }
        for (List<TagLoader.EntryWithSource> entries : tags.values()) {
            Set<Identifier> added = new HashSet<>();
            for (TagLoader.EntryWithSource entry : List.copyOf(entries)) {
                // An entry prints as its id, with # in front of a tag and ? behind an optional one.
                String name = entry.entry().toString().replace("?", "");
                Identifier id = name.startsWith("#") ? null : Identifier.tryParse(name);
                for (Identifier shape : generated.getOrDefault(id, List.of())) {
                    if (added.add(shape)) {
                        entries.add(new TagLoader.EntryWithSource(TagEntry.element(shape), entry.source()));
                    }
                }
            }
        }
    }

    /** True for a recipe that only cuts a block into stairs, slabs or walls. Waxing a slab, say, stays. */
    public static boolean isShapeRecipe(Recipe<?> recipe) {
        Item result = resultOf(recipe);
        ShapeFamily family = result == null ? null : Shapes.familyOf(result);
        ShapeKind kind = family == null ? null : family.kindOf(result);
        if (kind == null || kind == ShapeKind.BLOCK || family.get(ShapeKind.BLOCK) == null) {
            return false;
        }
        for (Ingredient ingredient : ingredientsOf(recipe)) {
            Item item = singleItem(((IngredientAccessor) (Object) ingredient).joinery$values());
            ShapeFamily from = item == null ? null : Shapes.familyOf(item);
            if (from != null && from.kindOf(item) == kind) {
                return false;
            }
        }
        return true;
    }

    /**
     * The one item an ingredient names, or null when it names a tag or several items.
     *
     * Recipes are sorted while the data packs load, and on some game versions that is before the tags are filled in.
     * Asking a tag for its items then throws and the world never loads, so a tag is never opened here.
     */
    public static Item singleItem(HolderSet<Item> values) {
        List<Holder<Item>> named = values.unwrap().right().orElse(List.of());
        return named.size() == 1 ? named.get(0).value() : null;
    }

    private static List<Ingredient> ingredientsOf(Recipe<?> recipe) {
        return switch (recipe) {
            case ShapedRecipe shaped -> shaped.getIngredients().stream().flatMap(Optional::stream).toList();
            case ShapelessRecipe shapeless -> ((ShapelessRecipeAccessor) shapeless).joinery$ingredients();
            case StonecutterRecipe cutting -> List.of(cutting.input());
            default -> List.of();
        };
    }

    private static Item resultOf(Recipe<?> recipe) {
        return switch (recipe) {
            case ShapedRecipe shaped -> ((ShapedRecipeAccessor) shaped).joinery$result().item().value();
            case ShapelessRecipe shapeless -> ((ShapelessRecipeAccessor) shapeless).joinery$result().item().value();
            case StonecutterRecipe cutting -> ((SingleItemRecipeAccessor) cutting).joinery$result().item().value();
            default -> null;
        };
    }
}

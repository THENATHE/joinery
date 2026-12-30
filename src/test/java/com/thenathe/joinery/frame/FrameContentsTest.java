package com.thenathe.joinery.frame;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import com.thenathe.joinery.shapes.ShapeKind;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class FrameContentsTest {
    private static final UnaryOperator<Item> BLOCKS = item -> item instanceof BlockItem ? item : null;

    @BeforeAll
    static void startGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // A world does this while it loads. Until then no item can be in a stack.
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(VanillaRegistries.createWorldLookup()).forEach(components -> components.apply());
    }

    private static Map<Item, Integer> draw(ItemContainerContents contents, UnaryOperator<Item> placedAs, int times) {
        Map<Item, Integer> drawn = new HashMap<>();
        long roll = 0;
        for (int time = 0; time < times; time++) {
            drawn.merge(FrameContents.pick(contents, placedAs, roll).stack().getItem(), 1, Integer::sum);
            roll = FrameContents.nextRoll(roll);
        }
        return drawn;
    }

    @Test
    void aBlockComesUpAsOftenAsThereIsOfIt() {
        ItemContainerContents contents = ItemContainerContents.fromItems(List.of(new ItemStack(Items.STONE, 64), ItemStack.EMPTY,
                new ItemStack(Items.STONE, 64), new ItemStack(Items.ANDESITE, 64), new ItemStack(Items.STONE, 64)));
        Map<Item, Integer> drawn = draw(contents, BLOCKS, 8000);
        assertEquals(2, drawn.size());
        assertEquals(6000, drawn.get(Items.STONE), 200);
    }

    @Test
    void whatIsNoBlockIsNeverPicked() {
        ItemContainerContents contents = ItemContainerContents.fromItems(List.of(new ItemStack(Items.STICK, 64), new ItemStack(Items.STONE, 1)));
        assertEquals(Map.of(Items.STONE, 200), draw(contents, BLOCKS, 200));
        assertNull(FrameContents.pick(ItemContainerContents.EMPTY, BLOCKS, 5));
        assertNull(FrameContents.pick(ItemContainerContents.fromItems(List.of(new ItemStack(Items.STICK, 64))), BLOCKS, 5));
    }

    @Test
    void aShapeLeavesOutWhatHasNoneAndTurnsTheRest() {
        Map<Item, Item> stairs = Map.of(Items.STONE, Items.STONE_STAIRS, Items.OAK_SLAB, Items.OAK_STAIRS);
        ItemContainerContents contents = ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIRT, 64), new ItemStack(Items.STONE, 32),
                new ItemStack(Items.OAK_SLAB, 32)));
        Map<Item, Integer> drawn = draw(contents, stairs::get, 4000);
        assertEquals(Set.of(Items.STONE_STAIRS, Items.OAK_STAIRS), drawn.keySet());
        assertEquals(2000, drawn.get(Items.STONE_STAIRS), 150);
    }

    @Test
    void placingEverythingEmptiesTheFrameOneByOne() {
        ItemContainerContents contents = ItemContainerContents.fromItems(List.of(ItemStack.EMPTY, new ItemStack(Items.STONE, 5),
                new ItemStack(Items.STICK, 2), new ItemStack(Items.ANDESITE, 3)));
        Map<Item, Integer> placed = new HashMap<>();
        long roll = 42;
        for (int left = 8; left > 0; left--) {
            FrameContents.Pick pick = FrameContents.pick(contents, BLOCKS, roll);
            assertEquals(1, pick.stack().getCount());
            placed.merge(pick.stack().getItem(), 1, Integer::sum);
            contents = FrameContents.without(contents, pick);
            roll = FrameContents.nextRoll(roll);
        }
        assertEquals(Map.of(Items.STONE, 5, Items.ANDESITE, 3), placed);
        assertNull(FrameContents.pick(contents, BLOCKS, roll));
        List<ItemStack> left = contents.itemCopies().toList();
        assertEquals(3, left.size());
        assertTrue(left.get(2).is(Items.STICK) && left.get(2).getCount() == 2);
    }

    @Test
    void theItemKeepsItsOwnDataInAnotherShape() {
        ItemStack named = new ItemStack(Items.STONE, 9);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Keep"));
        ItemStack placed = FrameContents.pick(ItemContainerContents.fromItems(List.of(named)), item -> Items.STONE_SLAB, 0).stack();
        assertTrue(placed.is(Items.STONE_SLAB) && placed.getCount() == 1);
        assertEquals("Keep", placed.getHoverName().getString());
    }

    @Test
    void theRecipeKeepsWhatWasInTheBox() {
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        ItemContainerContents contents = ItemContainerContents.fromItems(List.of(ItemStack.EMPTY, new ItemStack(Items.STONE, 7)));
        box.set(DataComponents.CONTAINER, contents);
        box.set(DataComponents.CUSTOM_NAME, Component.literal("Walls"));
        box.set(DataComponents.ITEM_NAME, Component.literal("Some other box"));
        // The frame isn't registered here, so another box stands in for it.
        FrameRecipe recipe = new FrameRecipe(new ShapelessRecipe(new Recipe.CommonInfo(true),
                new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.EQUIPMENT, ""), new ItemStackTemplate(Items.DYED_SHULKER_BOX.pick(DyeColor.BROWN)),
                List.of(Ingredient.of(Items.SHULKER_BOX), Ingredient.of(Items.SCAFFOLDING))));
        for (List<ItemStack> grid : List.of(List.of(box, new ItemStack(Items.SCAFFOLDING)), List.of(new ItemStack(Items.SCAFFOLDING), box))) {
            CraftingInput input = CraftingInput.of(2, 1, grid);
            assertTrue(recipe.matches(input, null));
            ItemStack frame = recipe.assemble(input);
            assertEquals(contents, frame.get(DataComponents.CONTAINER));
            assertEquals("Walls", frame.getHoverName().getString());
            assertTrue(frame.is(Items.DYED_SHULKER_BOX.pick(DyeColor.BROWN)));
            frame.remove(DataComponents.CUSTOM_NAME);
            assertNotEquals("Some other box", frame.getHoverName().getString());
        }
    }

    /** Vanilla+ Features makes its Turtle Shell Box this way: a green box told apart by data, a name and a model. */
    @Test
    void aBoxMarkedByAnotherModMakesAPlainFrame() {
        ItemStack box = new ItemStack(Items.DYED_SHULKER_BOX.pick(DyeColor.GREEN));
        ItemContainerContents contents = ItemContainerContents.fromItems(List.of(new ItemStack(Items.MOSS_BLOCK, 3)));
        CompoundTag marker = new CompoundTag();
        marker.put("vanilla_plus_features:turtle_shell_box", new CompoundTag());
        box.set(DataComponents.CONTAINER, contents);
        box.set(DataComponents.CUSTOM_DATA, CustomData.of(marker));
        box.set(DataComponents.ITEM_NAME, Component.literal("Turtle Shell Box"));
        box.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of("vanilla_plus_features:turtle_shell_box"), List.of()));
        ItemStack plain = new ItemStack(Items.DYED_SHULKER_BOX.pick(DyeColor.BROWN));
        FrameRecipe recipe = new FrameRecipe(new ShapelessRecipe(new Recipe.CommonInfo(true),
                new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.EQUIPMENT, ""), ItemStackTemplate.fromNonEmptyStack(plain),
                List.of(Ingredient.of(box.getItem()), Ingredient.of(Items.SCAFFOLDING))));
        CraftingInput input = CraftingInput.of(2, 1, List.of(box, new ItemStack(Items.SCAFFOLDING)));
        assertTrue(recipe.matches(input, null));
        ItemStack frame = recipe.assemble(input);
        assertEquals(contents, frame.get(DataComponents.CONTAINER));
        // Nothing of the other mod's box is left on it, so nothing takes the frame for one.
        plain.set(DataComponents.CONTAINER, contents);
        assertTrue(ItemStack.matches(plain, frame), frame.getComponentsPatch().toString());
    }

    @Test
    void everyShapeSurvivesSaving() {
        for (ShapeKind kind : ShapeKind.values()) {
            var saved = ShapeKind.CODEC.encodeStart(JsonOps.INSTANCE, kind).getOrThrow();
            assertEquals(kind, ShapeKind.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow());
        }
    }
}

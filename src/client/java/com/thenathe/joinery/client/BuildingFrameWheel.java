package com.thenathe.joinery.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.thenathe.joinery.frame.BuildingFrame;
import com.thenathe.joinery.shapes.ShapeKind;
import com.thenathe.joinery.shapes.Shapes;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;

/** The shape wheel and strip for a held building frame: blocks as they are, every shape, and the frame itself. */
final class BuildingFrameWheel {
    private static final int CROSS = 0xFFE03A2F;
    private static final int CROSS_SHADOW = 0xFF3A0B08;
    /** Shown for the shapes that nothing inside comes in. This family has every one of them. */
    private static final Item EXAMPLE = Items.COBBLESTONE;

    private BuildingFrameWheel() {}

    static void open(Minecraft client, InputConstants.Key opener) {
        if (client.gui.screen() != null || client.player.isSpectator()) {
            return;
        }
        ItemStack frame = client.player.getMainHandItem();
        List<Item> inside = new ArrayList<>();
        for (ItemStackTemplate stack : BuildingFrame.contentsOf(frame).nonEmptyItems()) {
            inside.add(stack.item().value());
        }

        List<ShapeKind> kinds = List.of(ShapeKind.values());
        List<ShapeWheelScreen.Option> options = new ArrayList<>();
        options.add(new ShapeWheelScreen.Option(Component.translatable("joinery.frame.as_is"), mixIcon(inside)));
        for (ShapeKind kind : kinds) {
            Item found = inside.stream().map(item -> BuildingFrame.placedAs(item, kind)).filter(Objects::nonNull).findFirst()
                    .orElseGet(() -> Shapes.familyOf(EXAMPLE).get(kind));
            ItemStack icon = new ItemStack(found);
            options.add(new ShapeWheelScreen.Option(Component.translatable(kind.translationKey()),
                    (graphics, x, y) -> graphics.fakeItem(icon, x, y)));
        }
        int itself = options.size();
        ItemStack icon = new ItemStack(BuildingFrame.ITEM);
        options.add(new ShapeWheelScreen.Option(Component.translatable("joinery.frame.itself"), (graphics, x, y) -> {
            graphics.fakeItem(icon, x, y);
            drawCross(graphics, x, y);
        }));

        ShapeKind shape = BuildingFrame.shapeOf(frame);
        int current = BuildingFrame.isPutDown(frame) ? itself : shape == null ? 0 : kinds.indexOf(shape) + 1;
        client.gui.setScreen(new ShapeWheelScreen(Component.translatable("joinery.wheel.title"), options, current, opener,
                chosen -> ClientPlayNetworking.send(new BuildingFrame.Choose(
                        chosen == 0 || chosen == itself ? Optional.empty() : Optional.of(kinds.get(chosen - 1)), chosen == itself))));
    }

    /** Four of the blocks inside at half size, or fewer again and again. */
    private static ShapeWheelScreen.Icon mixIcon(List<Item> inside) {
        List<ItemStack> found = inside.stream().filter(item -> BuildingFrame.placedAs(item, null) != null)
                .distinct().limit(4).map(ItemStack::new).toList();
        List<ItemStack> blocks = !found.isEmpty() ? found
                : Shapes.familyOf(EXAMPLE).items().values().stream().limit(4).map(ItemStack::new).toList();
        return (graphics, x, y) -> {
            graphics.pose().pushMatrix();
            graphics.pose().translate(x, y);
            graphics.pose().scale(0.5f, 0.5f);
            for (int index = 0; index < 4; index++) {
                graphics.fakeItem(blocks.get(index % blocks.size()), index % 2 * 16, index / 2 * 16);
            }
            graphics.pose().popMatrix();
        };
    }

    private static void drawCross(GuiGraphicsExtractor graphics, int x, int y) {
        for (int step = 0; step < 11; step++) {
            graphics.fill(x + 3 + step, y + 3 + step, x + 5 + step, y + 4 + step, CROSS_SHADOW);
            graphics.fill(x + 13 - step, y + 3 + step, x + 15 - step, y + 4 + step, CROSS_SHADOW);
        }
        for (int step = 0; step < 11; step++) {
            graphics.fill(x + 2 + step, y + 2 + step, x + 4 + step, y + 3 + step, CROSS);
            graphics.fill(x + 12 - step, y + 2 + step, x + 14 - step, y + 3 + step, CROSS);
        }
    }
}

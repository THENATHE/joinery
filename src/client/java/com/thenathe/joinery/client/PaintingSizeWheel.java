package com.thenathe.joinery.client;

import static com.thenathe.joinery.client.RadialStyle.GOLD;
import static com.thenathe.joinery.client.RadialStyle.TEXT;

import com.mojang.blaze3d.platform.InputConstants;
import com.thenathe.joinery.mounts.PaintingSize;
import com.thenathe.joinery.mounts.PaintingSizes;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The shape wheel and strip, offering painting sizes while a painting is held. */
final class PaintingSizeWheel {
    private static final int ICON = 16;

    private PaintingSizeWheel() {}

    /** Does nothing unless the player holds a painting that doesn't name its picture. */
    static void open(Minecraft client, InputConstants.Key opener) {
        ItemStack held = client.player.getMainHandItem();
        if (!held.is(Items.PAINTING) || held.has(DataComponents.PAINTING_VARIANT) || client.gui.screen() != null
                || client.player.isSpectator()) {
            return;
        }
        List<PaintingSize> sizes = PaintingSize.all(client.level);
        int largestSide = sizes.stream().mapToInt(size -> Math.max(size.width(), size.height())).max().orElse(1);
        int blockPixels = Math.max(1, ICON / largestSide);

        List<ShapeWheelScreen.Option> options = new ArrayList<>();
        ItemStack painting = new ItemStack(Items.PAINTING);
        options.add(new ShapeWheelScreen.Option(Component.translatable("joinery.sizes.auto"),
                (graphics, x, y) -> graphics.fakeItem(painting, x, y)));
        for (PaintingSize size : sizes) {
            int width = size.width() * blockPixels;
            int height = size.height() * blockPixels;
            options.add(new ShapeWheelScreen.Option(Component.translatable("joinery.sizes.size", size.width(), size.height()),
                    (graphics, x, y) -> {
                        int left = x + (ICON - width) / 2;
                        int top = y + (ICON - height) / 2;
                        graphics.fill(left, top, left + width, top + height, GOLD);
                        graphics.fill(left + 1, top + 1, left + width - 1, top + height - 1, TEXT);
                    }));
        }

        int current = sizes.indexOf(PaintingSizes.chosen(client.player)) + 1;
        client.gui.setScreen(new ShapeWheelScreen(Component.translatable("joinery.sizes.title"), options, current, opener,
                chosen -> ClientPlayNetworking.send(new PaintingSizes.Choose(
                        chosen == 0 ? Optional.empty() : Optional.of(sizes.get(chosen - 1))))));
    }
}

package com.thenathe.joinery.client;

import static com.thenathe.joinery.client.RadialStyle.*;

import com.mojang.blaze3d.platform.InputConstants;
import com.thenathe.joinery.shapes.ShapeFamily;
import com.thenathe.joinery.shapes.ShapeKind;
import com.thenathe.joinery.shapes.ShapeNetworking;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Picks the shape of the held stack while its key is down. It opens as a wheel; the first scroll swaps the wheel for
 * a strip above the hotbar that steps through the shapes. Letting go chooses.
 */
public final class ShapeWheelScreen extends Screen {
    private static final int STRIP_SLOT = 22;
    // Clears the name of the held item, which vanilla shows above the hotbar.
    private static final int STRIP_ABOVE_HUD = 50;

    private final List<ShapeKind> kinds;
    private final List<ItemStack> icons;
    private final ShapeFamily family;
    private final InputConstants.Key opener;
    private final int heldIndex;
    private int centerX;
    private int centerY;
    private int radius;
    private int innerRadius;
    private List<RadialGeometry.Run> ring = List.of();
    private int stripIndex = -1;

    public ShapeWheelScreen(ShapeFamily family, Item held, InputConstants.Key opener) {
        super(Component.translatable("joinery.wheel.title"));
        this.family = family;
        this.opener = opener;
        this.kinds = family.kinds();
        this.icons = kinds.stream().map(kind -> new ItemStack(family.get(kind))).toList();
        this.heldIndex = kinds.indexOf(family.kindOf(held));
        if (ClientConfig.get().openAsStrip) {
            this.stripIndex = Math.max(heldIndex, 0);
        }
    }

    @Override
    protected void init() {
        centerX = width / 2;
        RadialGeometry.Layout layout = RadialGeometry.layout(width, height, 1);
        centerY = layout.centerY();
        radius = layout.radius();
        innerRadius = (int) (radius * INNER_RADIUS_RATIO);
        ring = RadialGeometry.ring(innerRadius, radius, kinds.size());
        centerCursor();
    }

    public void centerCursor() {
        RadialCursor.moveTo(centerX, centerY, width, height);
    }

    private boolean isStrip() {
        return stripIndex >= 0;
    }

    private int wheelSelection(double x, double y) {
        return RadialGeometry.selection(x - centerX, y - centerY, innerRadius, radius + OUTSIDE_MARGIN, kinds.size());
    }

    private int selection() {
        if (isStrip()) {
            return stripIndex;
        }
        return wheelSelection(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()),
                minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
    }

    private void choose() {
        int selected = selection();
        onClose();
        if (selected >= 0 && selected != heldIndex) {
            ClientPlayNetworking.send(new ShapeNetworking.SetShape(family.get(kinds.get(selected))));
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) {
            int from = isStrip() ? stripIndex : Math.max(heldIndex, 0);
            stripIndex = Math.floorMod(from + (scrollY > 0 ? -1 : 1), kinds.size());
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            onClose();
        }
        // Every other key is swallowed, so nothing reaches gameplay while the wheel is open.
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (opener.equals(InputConstants.getKey(event))) {
            choose();
        }
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            choose();
        } else if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            onClose();
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        // The key can be bound to a mouse button.
        if (opener.equals(InputConstants.Type.MOUSE.getOrCreate(event.button()))) {
            choose();
        }
        return true;
    }

    @Override
    public void tick() {
        // A release while the window is in the background never arrives; cancel rather than guess.
        if (!minecraft.isWindowActive()) {
            onClose();
        }
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(null);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        if (!isStrip()) {
            graphics.fill(0, 0, width, height, SCREEN_DIM);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        if (isStrip()) {
            drawStrip(graphics);
        } else {
            drawWheel(graphics);
        }
    }

    private void drawStrip(GuiGraphicsExtractor graphics) {
        int left = centerX - kinds.size() * STRIP_SLOT / 2;
        int top = height - HUD_HEIGHT - STRIP_ABOVE_HUD;
        for (int index = 0; index < kinds.size(); index++) {
            boolean selected = index == stripIndex;
            int x = left + index * STRIP_SLOT;
            if (selected) {
                graphics.fill(x - 1, top - 1, x + STRIP_SLOT, top + STRIP_SLOT, GOLD);
            }
            graphics.fill(x, top, x + STRIP_SLOT - 1, top + STRIP_SLOT - 1, selected ? SECTOR_HOVERED : SECTOR);
            graphics.fakeItem(icons.get(index), x + 2, top + 2);
        }
        graphics.centeredText(font, label(stripIndex), centerX, top - 13, TEXT);
    }

    private void drawWheel(GuiGraphicsExtractor graphics) {
        int selected = selection();
        for (RadialGeometry.Run run : ring) {
            boolean hovered = run.sector() == selected;
            double angle = RadialGeometry.angle(run.sector(), kinds.size());
            int push = hovered ? HOVER_SECTOR_OFFSET : 0;
            int x = centerX + run.x() + (int) Math.round(Math.cos(angle) * push);
            int y = centerY + run.y() + (int) Math.round(Math.sin(angle) * push);
            graphics.fill(x, y, x + run.length(), y + 1, hovered ? SECTOR_HOVERED : SECTOR);
        }
        graphics.centeredText(font, title, centerX, Math.max(8, centerY - radius - TITLE_ABOVE), GOLD);
        for (int index = 0; index < kinds.size(); index++) {
            drawIcon(graphics, index, index == selected);
        }
        graphics.fill(centerX - 2, centerY - 2, centerX + 2, centerY + 2, GOLD);
        graphics.centeredText(font, Component.translatable("joinery.wheel.cancel"), centerX, centerY + 7, selected < 0 ? GOLD : DIM);
        int rim = centerY + radius;
        graphics.fill(0, rim + 13, width, height, TEXT_BAND);
        if (selected >= 0) {
            graphics.centeredText(font, label(selected), centerX, rim + NAME_OFFSET, TEXT);
        }
        graphics.centeredText(font, Component.translatable("joinery.wheel.hint"), centerX, rim + KEY_LINE_OFFSET, DIM);
    }

    private void drawIcon(GuiGraphicsExtractor graphics, int index, boolean hovered) {
        double angle = RadialGeometry.angle(index, kinds.size());
        double distance = radius * ICON_RADIUS_RATIO + (hovered ? HOVER_ICON_OFFSET : 0);
        float scale = hovered ? HOVER_ICON_SCALE : 1;
        graphics.pose().pushMatrix();
        graphics.pose().translate(centerX + Math.round(Math.cos(angle) * distance), centerY + Math.round(Math.sin(angle) * distance));
        graphics.pose().scale(scale, scale);
        graphics.fakeItem(icons.get(index), -8, -8);
        graphics.pose().popMatrix();
    }

    private Component label(int index) {
        return Component.translatable(kinds.get(index).translationKey());
    }
}

package com.thenathe.joinery.client;

import static com.thenathe.joinery.client.RadialStyle.*;

import com.mojang.blaze3d.platform.InputConstants;
import com.thenathe.joinery.shapes.ShapeFamily;
import com.thenathe.joinery.shapes.ShapeKind;
import com.thenathe.joinery.shapes.ShapeNetworking;
import java.util.List;
import java.util.function.IntConsumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Picks the shape of the held stack while its key is down, or one of any other short list of options. It opens as a
 * wheel; the first scroll swaps the wheel for a strip above the hotbar that steps through them. Letting go chooses.
 */
public final class ShapeWheelScreen extends Screen {
    private static final int STRIP_SLOT = 22;
    // Clears the name of the held item, which vanilla shows above the hotbar.
    private static final int STRIP_ABOVE_HUD = 50;

    /** One thing to pick. The icon is drawn in a square of 16 pixels with its corner at the point given. */
    public record Option(Component label, Icon icon) {}

    @FunctionalInterface
    public interface Icon {
        void draw(GuiGraphicsExtractor graphics, int x, int y);
    }

    private final List<Option> options;
    private final InputConstants.Key opener;
    private final int heldIndex;
    private final IntConsumer chosen;
    private int centerX;
    private int centerY;
    private int radius;
    private int innerRadius;
    private List<RadialGeometry.Run> ring = List.of();
    private int stripIndex = -1;

    /**
     * @param heldIndex the option in use now, or -1 when it is none of them
     * @param chosen    told the option picked, unless it is the one in use or the player cancels
     */
    public ShapeWheelScreen(Component title, List<Option> options, int heldIndex, InputConstants.Key opener, IntConsumer chosen) {
        super(title);
        this.options = options;
        this.opener = opener;
        this.heldIndex = heldIndex;
        this.chosen = chosen;
        if (ClientConfig.get().openAsStrip) {
            this.stripIndex = Math.max(heldIndex, 0);
        }
    }

    public static ShapeWheelScreen forShapes(ShapeFamily family, Item held, InputConstants.Key opener) {
        List<ShapeKind> kinds = family.kinds();
        List<Option> options = kinds.stream().map(kind -> {
            ItemStack icon = new ItemStack(family.get(kind));
            return new Option(Component.translatable(kind.translationKey()), (graphics, x, y) -> graphics.fakeItem(icon, x, y));
        }).toList();
        return new ShapeWheelScreen(Component.translatable("joinery.wheel.title"), options, kinds.indexOf(family.kindOf(held)), opener,
                index -> ClientPlayNetworking.send(new ShapeNetworking.SetShape(family.get(kinds.get(index)))));
    }

    @Override
    protected void init() {
        centerX = width / 2;
        RadialGeometry.Layout layout = RadialGeometry.layout(width, height, 1);
        centerY = layout.centerY();
        radius = layout.radius();
        innerRadius = (int) (radius * INNER_RADIUS_RATIO);
        ring = RadialGeometry.ring(innerRadius, radius, options.size());
        centerCursor();
    }

    public void centerCursor() {
        RadialCursor.moveTo(centerX, centerY, width, height);
    }

    private boolean isStrip() {
        return stripIndex >= 0;
    }

    private int wheelSelection(double x, double y) {
        return RadialGeometry.selection(x - centerX, y - centerY, innerRadius, radius + OUTSIDE_MARGIN, options.size());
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
            chosen.accept(selected);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) {
            int from = isStrip() ? stripIndex : Math.max(heldIndex, 0);
            stripIndex = Math.floorMod(from + (scrollY > 0 ? -1 : 1), options.size());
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
        int left = centerX - options.size() * STRIP_SLOT / 2;
        int top = height - HUD_HEIGHT - STRIP_ABOVE_HUD;
        for (int index = 0; index < options.size(); index++) {
            boolean selected = index == stripIndex;
            int x = left + index * STRIP_SLOT;
            if (selected) {
                graphics.fill(x - 1, top - 1, x + STRIP_SLOT, top + STRIP_SLOT, GOLD);
            }
            graphics.fill(x, top, x + STRIP_SLOT - 1, top + STRIP_SLOT - 1, selected ? SECTOR_HOVERED : SECTOR);
            options.get(index).icon().draw(graphics, x + 2, top + 2);
        }
        graphics.centeredText(font, label(stripIndex), centerX, top - 13, TEXT);
    }

    private void drawWheel(GuiGraphicsExtractor graphics) {
        int selected = selection();
        for (RadialGeometry.Run run : ring) {
            boolean hovered = run.sector() == selected;
            double angle = RadialGeometry.angle(run.sector(), options.size());
            int push = hovered ? HOVER_SECTOR_OFFSET : 0;
            int x = centerX + run.x() + (int) Math.round(Math.cos(angle) * push);
            int y = centerY + run.y() + (int) Math.round(Math.sin(angle) * push);
            graphics.fill(x, y, x + run.length(), y + 1, hovered ? SECTOR_HOVERED : SECTOR);
        }
        graphics.centeredText(font, title, centerX, Math.max(8, centerY - radius - TITLE_ABOVE), GOLD);
        for (int index = 0; index < options.size(); index++) {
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
        double angle = RadialGeometry.angle(index, options.size());
        double distance = radius * ICON_RADIUS_RATIO + (hovered ? HOVER_ICON_OFFSET : 0);
        float scale = hovered ? HOVER_ICON_SCALE : 1;
        graphics.pose().pushMatrix();
        graphics.pose().translate(centerX + Math.round(Math.cos(angle) * distance), centerY + Math.round(Math.sin(angle) * distance));
        graphics.pose().scale(scale, scale);
        options.get(index).icon().draw(graphics, -8, -8);
        graphics.pose().popMatrix();
    }

    private Component label(int index) {
        return options.get(index).label();
    }
}

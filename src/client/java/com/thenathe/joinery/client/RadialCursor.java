package com.thenathe.joinery.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;

/** Moves the system cursor to a point given in GUI pixels, so a radial always starts in its centre. */
final class RadialCursor {
    private RadialCursor() {}

    public static void moveTo(int guiX, int guiY, int guiWidth, int guiHeight) {
        if (guiWidth <= 0 || guiHeight <= 0) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        var window = client.getWindow();
        double x = guiX * (double) window.getScreenWidth() / guiWidth;
        double y = guiY * (double) window.getScreenHeight() / guiHeight;
        InputConstants.releaseMouse(window, x, y);
        // Tell Minecraft the cursor moved, so the next frame's hover uses the new position.
        client.mouseHandler.onMove(window.handle(), x, y, 0, 0);
    }
}

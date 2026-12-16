package com.thenathe.joinery.client.mixin;

import com.thenathe.joinery.client.ShapeWheelScreen;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
abstract class GuiMixin {
    // Minecraft reads the desktop cursor position after initialising a screen, which would undo the centring done
    // in init(). Centre again once setScreen has finished.
    @Inject(method = "setScreen", at = @At("RETURN"))
    private void joinery$centerCursor(Screen screen, CallbackInfo callback) {
        if (screen instanceof ShapeWheelScreen wheel && ((Gui) (Object) this).screen() == screen) {
            wheel.centerCursor();
        }
    }
}

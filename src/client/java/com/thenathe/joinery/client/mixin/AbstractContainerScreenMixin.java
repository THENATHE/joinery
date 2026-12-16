package com.thenathe.joinery.client.mixin;

import com.thenathe.joinery.client.JoineryClient;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
abstract class AbstractContainerScreenMixin extends Screen {
    private AbstractContainerScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void joinery$shapesToBlocks(KeyEvent event, CallbackInfoReturnable<Boolean> callback) {
        // Typing a name or a search must not trigger it.
        boolean typing = getFocused() instanceof EditBox box && box.canConsumeInput();
        if (!typing && JoineryClient.keyPressedIn((AbstractContainerScreen<?>) (Object) this, event)) {
            callback.setReturnValue(true);
        }
    }
}

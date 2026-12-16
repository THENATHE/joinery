package com.thenathe.joinery.shapes.mixin;

import com.thenathe.joinery.shapes.ShapeStacks;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Inventory.class)
abstract class InventoryMixin {
    @Shadow @Final public Player player;

    @Inject(method = "add(Lnet/minecraft/world/item/ItemStack;)Z", at = @At("HEAD"), cancellable = true)
    private void joinery$joinFamilyStack(ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        if (stack.isEmpty() || player.level().isClientSide()) {
            return;
        }
        ShapeStacks.joinExisting((Inventory) (Object) this, stack);
        if (stack.isEmpty()) {
            callback.setReturnValue(true);
        }
    }
}

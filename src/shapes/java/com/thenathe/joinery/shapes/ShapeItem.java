package com.thenathe.joinery.shapes;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

/** Named after the block its shape comes from. Vanilla fills in the name component last, so a property can't do it. */
final class ShapeItem extends BlockItem {
    ShapeItem(ShapeBlock block, Properties properties) {
        super(block, properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        return getBlock().getName();
    }
}

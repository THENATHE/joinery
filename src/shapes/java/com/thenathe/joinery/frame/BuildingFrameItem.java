package com.thenathe.joinery.frame;

import com.thenathe.joinery.shapes.ShapeKind;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;

/** The carried frame. A click places a block from inside, or the frame itself when the player has chosen that. */
final class BuildingFrameItem extends BlockItem {
    BuildingFrameItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        ItemStack frame = context.getItemInHand();
        if (BuildingFrame.isPutDown(frame)) {
            return super.useOn(context);
        }
        Player player = context.getPlayer();
        ItemStack stack = BuildingFrame.stackToPlace(frame);
        if (stack.isEmpty()) {
            if (player != null && context.getLevel().isClientSide()) {
                player.sendOverlayMessage(BuildingFrame.whyNothing(frame));
            }
            return InteractionResult.FAIL;
        }
        BlockItem item = (BlockItem) stack.getItem();
        BlockHitResult hit = new BlockHitResult(context.getClickLocation(), context.getClickedFace(), context.getClickedPos(), context.isInside());
        // Straight to placing: what else an item does when used, such as leaving an empty bucket, is meant for the hand it is in.
        InteractionResult result = item.place(new BlockPlaceContext(context.getLevel(), player, context.getHand(), stack, hit));
        if (result.consumesAction()) {
            BuildingFrame.placedOne(player, frame);
            if (player != null) {
                player.awardStat(Stats.ITEM_USED.get(item));
            }
        } else {
            // A flower on bare stone would otherwise stay the next block for as long as the player builds with stone.
            BuildingFrame.rollAgain(frame);
        }
        return result;
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot slot) {
        super.inventoryTick(stack, level, owner, slot);
        if (!stack.has(BuildingFrame.ROLL)) {
            stack.set(BuildingFrame.ROLL, level.getRandom().nextLong());
        }
    }

    /** The contents change with every block, which would have the hand dip each time. */
    @Override
    public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack before, ItemStack after) {
        return false;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, lines, flag);
        ShapeKind shape = BuildingFrame.shapeOf(stack);
        Component places = Component.translatable(BuildingFrame.isPutDown(stack) ? "joinery.frame.itself"
                : shape == null ? "joinery.frame.as_is" : shape.translationKey());
        lines.accept(Component.translatable("joinery.frame.places", places).withStyle(ChatFormatting.GRAY));
    }
}

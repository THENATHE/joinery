package com.thenathe.joinery.frame;

import java.util.function.UnaryOperator;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.levelgen.RandomSupport;

/**
 * Draws one item at random from the contents of a building frame. What is drawn follows from the contents and the roll
 * alone, so the client and the server name the same block before the click without telling each other.
 */
public final class FrameContents {
    private FrameContents() {}

    /** One item as it will be placed, and which stack inside it is from. Empty slots aren't counted. */
    public record Pick(int index, ItemStack stack) {}

    /**
     * Every item inside is as likely as any other, so a kind comes up as often as there is of it.
     *
     * @param placedAs gives the item to place for one that is inside, or null for one that is never picked
     * @return null when nothing inside can be placed
     */
    public static Pick pick(ItemContainerContents contents, UnaryOperator<Item> placedAs, long roll) {
        int total = 0;
        for (ItemStackTemplate inside : contents.nonEmptyItems()) {
            if (placedAs.apply(inside.item().value()) != null) {
                total += inside.count();
            }
        }
        if (total == 0) {
            return null;
        }
        long drawn = Long.remainderUnsigned(RandomSupport.mixStafford13(roll), total);
        int index = 0;
        for (ItemStackTemplate inside : contents.nonEmptyItems()) {
            Item placed = placedAs.apply(inside.item().value());
            if (placed != null) {
                drawn -= inside.count();
                if (drawn < 0) {
                    return new Pick(index, new ItemStack(inside.item(), 1, inside.components()).transmuteCopy(placed));
                }
            }
            index++;
        }
        return null;
    }

    /** The contents without the item that was picked. Every other stack stays in the slot it is in. */
    public static ItemContainerContents without(ItemContainerContents contents, Pick pick) {
        NonNullList<ItemStack> slots = NonNullList.withSize(contents.size(), ItemStack.EMPTY);
        contents.copyInto(slots);
        slots.stream().filter(stack -> !stack.isEmpty()).skip(pick.index()).findFirst().ifPresent(stack -> stack.shrink(1));
        return ItemContainerContents.fromItems(slots);
    }

    public static long nextRoll(long roll) {
        return roll + RandomSupport.GOLDEN_RATIO_64;
    }
}

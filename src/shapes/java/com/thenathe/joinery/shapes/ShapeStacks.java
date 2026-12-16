package com.thenathe.joinery.shapes;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

/** Changes the shape of stacks. Every change swaps one item for one item, so the total never changes. */
public final class ShapeStacks {
    // Boxes inside boxes are followed this deep, which no normal container reaches.
    private static final int MAX_DEPTH = 4;

    private ShapeStacks() {}

    /** Which containers the key for blocks reaches besides the inventory itself. */
    public record Coverage(boolean bundles, boolean boxes, boolean openContainer) {
        public static final Coverage EVERYTHING = new Coverage(true, true, true);
        static final StreamCodec<ByteBuf, Coverage> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Coverage::bundles, ByteBufCodecs.BOOL, Coverage::boxes,
                ByteBufCodecs.BOOL, Coverage::openContainer, Coverage::new);
    }

    /** Stacks with a custom name or other data of their own are left alone. */
    static boolean isPlain(ItemStack stack) {
        return !stack.isEmpty() && stack.getComponentsPatch().isEmpty();
    }

    static void setHeldShape(ServerPlayer player, Item target) {
        ItemStack held = player.getMainHandItem();
        ShapeFamily family = Shapes.familyOf(held.getItem());
        if (held.isEmpty() || held.is(target) || family == null || family.kindOf(target) == null) {
            return;
        }
        player.getInventory().setItem(player.getInventory().getSelectedSlot(), held.transmuteCopy(target));
    }

    /**
     * Moves a picked-up stack onto stacks of the same family the player already has, in those stacks' shape.
     * Whatever doesn't fit stays in {@code incoming}.
     */
    public static void joinExisting(Inventory inventory, ItemStack incoming) {
        ShapeFamily family = Shapes.familyOf(incoming.getItem());
        if (family == null || !isPlain(incoming) || inventory.getSlotWithRemainingSpace(incoming) != -1) {
            return;
        }
        join(inventory, inventory.getSelectedSlot(), family, incoming);
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE && !incoming.isEmpty(); slot++) {
            join(inventory, slot, family, incoming);
        }
    }

    private static void join(Inventory inventory, int slot, ShapeFamily family, ItemStack incoming) {
        ItemStack stack = inventory.getItem(slot);
        if (!isPlain(stack) || Shapes.familyOf(stack.getItem()) != family) {
            return;
        }
        int moved = Math.min(incoming.getCount(), stack.getMaxStackSize() - stack.getCount());
        if (moved > 0) {
            stack.grow(moved);
            stack.setPopTime(5);
            incoming.shrink(moved);
        }
    }

    /** Turns every shape the player carries, and every shape in the container they have open, into full blocks. */
    static int allToBlocks(ServerPlayer player, Coverage coverage) {
        Inventory inventory = player.getInventory();
        List<Integer> slots = new ArrayList<>();
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (slot != inventory.getSelectedSlot()) {
                slots.add(slot);
            }
        }
        List<ItemStack> stacks = new ArrayList<>(slots.stream().map(inventory::getItem).toList());
        int changed = toBlocks(stacks, coverage, 0);
        for (int index = 0; index < stacks.size(); index++) {
            if (inventory.getItem(slots.get(index)) != stacks.get(index)) {
                inventory.setItem(slots.get(index), stacks.get(index));
            }
        }
        if (coverage.openContainer) {
            changed += openContainerToBlocks(player, coverage);
        }
        player.containerMenu.broadcastChanges();
        return changed;
    }

    private static int openContainerToBlocks(ServerPlayer player, Coverage coverage) {
        AbstractContainerMenu menu = player.containerMenu;
        // Crafting grids and furnaces hold a recipe in progress, not storage.
        if (menu == player.inventoryMenu || menu instanceof AbstractFurnaceMenu || menu.slots.stream()
                .anyMatch(slot -> slot.container instanceof CraftingContainer || slot.container instanceof ResultContainer)) {
            return 0;
        }
        List<Slot> slots = menu.slots.stream()
                .filter(slot -> !(slot.container instanceof Inventory) && slot.allowModification(player))
                .filter(slot -> slot.getItem().isEmpty() || slot.mayPlace(asBlock(slot.getItem())))
                .toList();
        List<ItemStack> stacks = new ArrayList<>(slots.stream().map(slot -> slot.getItem().copy()).toList());
        int changed = toBlocks(stacks, coverage, 0);
        if (changed > 0) {
            for (int index = 0; index < slots.size(); index++) {
                if (!ItemStack.matches(slots.get(index).getItem(), stacks.get(index))) {
                    slots.get(index).set(stacks.get(index));
                }
            }
        }
        return changed;
    }

    /** Changes the list in place and returns how many items changed shape. Emptied entries become empty stacks. */
    static int toBlocks(List<ItemStack> stacks, Coverage coverage, int depth) {
        int changed = 0;
        List<Item> touched = new ArrayList<>();
        for (int index = 0; index < stacks.size(); index++) {
            ItemStack stack = stacks.get(index);
            ItemStack block = asBlock(stack);
            if (block != stack) {
                changed += stack.getCount();
                stacks.set(index, block);
                touched.add(block.getItem());
            } else if (depth < MAX_DEPTH) {
                changed += contentsToBlocks(stack, coverage, depth + 1);
            }
        }
        for (Item item : touched) {
            stackTogether(stacks, item);
        }
        return changed;
    }

    private static ItemStack asBlock(ItemStack stack) {
        ShapeFamily family = isPlain(stack) ? Shapes.familyOf(stack.getItem()) : null;
        Item block = family == null ? null : family.get(ShapeKind.BLOCK);
        return block == null || stack.is(block) ? stack : stack.transmuteCopy(block);
    }

    private static void stackTogether(List<ItemStack> stacks, Item item) {
        for (int from = stacks.size() - 1; from > 0; from--) {
            ItemStack source = stacks.get(from);
            if (!source.is(item) || !isPlain(source)) {
                continue;
            }
            for (int to = 0; to < from && !source.isEmpty(); to++) {
                ItemStack target = stacks.get(to);
                if (target.is(item) && isPlain(target)) {
                    int moved = Math.min(source.getCount(), target.getMaxStackSize() - target.getCount());
                    target.grow(moved);
                    source.shrink(moved);
                }
            }
            if (source.isEmpty()) {
                stacks.set(from, ItemStack.EMPTY);
            }
        }
    }

    /** Bundles, shulker boxes, and any other item that keeps its contents in the game's own components. */
    private static int contentsToBlocks(ItemStack holder, Coverage coverage, int depth) {
        if (holder.isEmpty() || holder.getCount() != 1) {
            return 0;
        }
        int changed = 0;
        BundleContents bundle = holder.get(DataComponents.BUNDLE_CONTENTS);
        if (coverage.bundles && bundle != null && !bundle.isEmpty()) {
            List<ItemStack> stacks = new ArrayList<>(bundle.itemCopies().toList());
            int inBundle = toBlocks(stacks, coverage, depth);
            if (inBundle > 0) {
                holder.set(DataComponents.BUNDLE_CONTENTS, bundle.copyWithContents(stacks.stream().filter(stack -> !stack.isEmpty())));
                changed += inBundle;
            }
        }
        ItemContainerContents container = holder.get(DataComponents.CONTAINER);
        if (coverage.boxes && container != null && container.size() > 0) {
            NonNullList<ItemStack> stacks = NonNullList.withSize(container.size(), ItemStack.EMPTY);
            container.copyInto(stacks);
            int inContainer = toBlocks(stacks, coverage, depth);
            if (inContainer > 0) {
                holder.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(stacks));
                changed += inContainer;
            }
        }
        return changed;
    }
}

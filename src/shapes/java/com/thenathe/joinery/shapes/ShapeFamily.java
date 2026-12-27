package com.thenathe.joinery.shapes;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;

/** The items that are the same material in different shapes. One item of any shape is worth one of any other. */
public final class ShapeFamily {
    private final Map<ShapeKind, Item> items = new EnumMap<>(ShapeKind.class);

    void put(ShapeKind kind, Item item) {
        items.putIfAbsent(kind, item);
    }

    public Map<ShapeKind, Item> items() {
        return Collections.unmodifiableMap(items);
    }

    public List<ShapeKind> kinds() {
        return List.copyOf(items.keySet());
    }

    /** The item the family is listed under: its block, or else its first shape in the picker's order. */
    public Item first() {
        return items.values().iterator().next();
    }

    public Item get(ShapeKind kind) {
        return items.get(kind);
    }

    public ShapeKind kindOf(Item item) {
        for (Map.Entry<ShapeKind, Item> entry : items.entrySet()) {
            if (entry.getValue() == item) {
                return entry.getKey();
            }
        }
        return null;
    }
}

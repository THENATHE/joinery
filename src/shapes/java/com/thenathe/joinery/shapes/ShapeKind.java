package com.thenathe.joinery.shapes;

/** Every shape a block family can have, in the order the shape picker shows them. */
public enum ShapeKind {
    BLOCK,
    STAIRS,
    SLAB,
    WALL,
    VERTICAL_SLAB,
    STEP,
    VERTICAL_STAIRS,
    VERTICAL_STEP;

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public String translationKey() {
        return "joinery.shape." + id();
    }
}

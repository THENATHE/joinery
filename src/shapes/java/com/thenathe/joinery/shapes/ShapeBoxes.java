package com.thenathe.joinery.shapes;

import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The boxes that make up each generated shape, and which way a click turns it. Everything is in blocks, 0 to 1. */
public final class ShapeBoxes {
    private ShapeBoxes() {}

    public record Box(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        public float min(Direction.Axis axis) {
            return (float) axis.choose(minX, minY, minZ);
        }

        public float max(Direction.Axis axis) {
            return (float) axis.choose(maxX, maxY, maxZ);
        }

        public double volume() {
            return (maxX - minX) * (maxY - minY) * (maxZ - minZ);
        }
    }

    public static List<Box> boxes(ShapeKind kind, Direction facing, boolean top) {
        return switch (kind) {
            case VERTICAL_SLAB -> List.of(side(facing, 0, 1));
            case STEP -> List.of(side(facing, top ? 0.5f : 0, top ? 1 : 0.5f));
            case VERTICAL_STEP -> List.of(corner(facing));
            // The full side on the corner's left end, and the neighbouring quarter that completes the L.
            case VERTICAL_STAIRS -> List.of(side(facing, 0, 1), corner(facing.getCounterClockWise()));
            default -> throw new IllegalArgumentException(kind + " is not a generated shape");
        };
    }

    private static Box side(Direction facing, float minY, float maxY) {
        return switch (facing) {
            case NORTH -> new Box(0, minY, 0, 1, maxY, 0.5f);
            case SOUTH -> new Box(0, minY, 0.5f, 1, maxY, 1);
            case WEST -> new Box(0, minY, 0, 0.5f, maxY, 1);
            case EAST -> new Box(0.5f, minY, 0, 1, maxY, 1);
            default -> throw new IllegalArgumentException("not horizontal: " + facing);
        };
    }

    private static Box corner(Direction corner) {
        boolean east = corner == Direction.EAST || corner == Direction.SOUTH;
        boolean south = corner == Direction.SOUTH || corner == Direction.WEST;
        return new Box(east ? 0.5f : 0, 0, south ? 0.5f : 0, east ? 1 : 0.5f, 1, south ? 1 : 0.5f);
    }

    static VoxelShape toShape(List<Box> boxes) {
        VoxelShape shape = net.minecraft.world.phys.shapes.Shapes.empty();
        for (Box box : boxes) {
            shape = net.minecraft.world.phys.shapes.Shapes.or(shape, net.minecraft.world.phys.shapes.Shapes.box(
                    box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ));
        }
        return shape;
    }

    /** The side a clicked shape stands against: the clicked block, or the nearest edge of a floor or ceiling. */
    static Direction nearestSide(double x, double z, Direction clickedFace) {
        if (clickedFace.getAxis().isHorizontal()) {
            return clickedFace.getOpposite();
        }
        double fromCenterX = x - 0.5;
        double fromCenterZ = z - 0.5;
        if (Math.abs(fromCenterX) > Math.abs(fromCenterZ)) {
            return fromCenterX > 0 ? Direction.EAST : Direction.WEST;
        }
        return fromCenterZ > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    static Direction nearestCorner(double x, double z, Direction clickedFace) {
        // The hit lies on the face, so step a little way into the block space being filled.
        boolean east = x + clickedFace.getStepX() * 0.1 > 0.5;
        boolean south = z + clickedFace.getStepZ() * 0.1 > 0.5;
        if (south) {
            return east ? Direction.SOUTH : Direction.WEST;
        }
        return east ? Direction.EAST : Direction.NORTH;
    }
}

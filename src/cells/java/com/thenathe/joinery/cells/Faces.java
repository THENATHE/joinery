package com.thenathe.joinery.cells;

import net.minecraft.core.Direction;

/**
 * Turns the floor of a space onto its walls and ceiling. Redstone on a wall is the game's floor redstone turned with
 * that surface about the middle of the space: what is north on the floor is up on every wall.
 */
public final class Faces {
    /** Where east, up and south on the floor end up on each surface, by the side of the space that surface is on. */
    private static final Direction[][] TURNED = new Direction[6][];

    static {
        turn(Direction.DOWN, Direction.EAST, Direction.UP, Direction.SOUTH);
        turn(Direction.UP, Direction.EAST, Direction.DOWN, Direction.NORTH);
        turn(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.DOWN);
        turn(Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.DOWN);
        turn(Direction.WEST, Direction.NORTH, Direction.EAST, Direction.DOWN);
        turn(Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.DOWN);
    }

    private Faces() {}

    private static void turn(Direction surface, Direction east, Direction up, Direction south) {
        TURNED[surface.ordinal()] = new Direction[] {east, up, south};
    }

    /** The direction in the world of one that is given as if the surface were the floor. */
    public static Direction toWorld(Direction surface, Direction onFloor) {
        Direction turned = TURNED[surface.ordinal()][onFloor.getAxis().ordinal()];
        return onFloor.getAxisDirection() == Direction.AxisDirection.POSITIVE ? turned : turned.getOpposite();
    }

    /** The direction a direction in the world would have if the surface were the floor. */
    public static Direction toFloor(Direction surface, Direction inWorld) {
        for (Direction onFloor : Direction.values()) {
            if (toWorld(surface, onFloor) == inWorld) {
                return onFloor;
            }
        }
        throw new IllegalArgumentException(inWorld.toString());
    }

    /** A piece as it would lie if its surface were the floor. */
    public static Piece toFloor(Piece piece) {
        Direction surface = piece.heldFrom();
        return new Piece(piece.state(), along(piece, toWorld(surface, Direction.EAST)), along(piece, toWorld(surface, Direction.UP)),
                along(piece, toWorld(surface, Direction.SOUTH)), piece.data());
    }

    private static int along(Piece piece, Direction direction) {
        return piece.dx() * direction.getStepX() + piece.dy() * direction.getStepY() + piece.dz() * direction.getStepZ();
    }
}

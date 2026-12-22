package com.thenathe.joinery.cells;

import net.minecraft.core.Direction;

/** A small piece or a line on a wall that another one is joined to, and the side of it where the two meet. */
public record Joint(Spot spot, Direction at) {}

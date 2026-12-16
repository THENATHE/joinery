package com.thenathe.joinery.api;

import net.minecraft.world.level.block.state.BlockState;

/**
 * One block of a shared space.
 *
 * @param state the block; it stands exactly where x, y and z put it, without the random shift flowers and grass get
 * @param x     how far it is moved from its normal place in the space, in blocks; so are y and z
 * @param host  whether this is the block the world itself stores there
 */
public record SharedPiece(BlockState state, float x, float y, float z, boolean host) {}

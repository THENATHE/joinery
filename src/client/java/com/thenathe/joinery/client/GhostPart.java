package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Piece;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/** One block of a ghost, and where it goes. */
public record GhostPart(BlockPos pos, Piece piece) {
    /** Everything an ordinary click puts down for a block: a bed, a door or a tall plant is two blocks. */
    static List<GhostPart> placedBy(BlockState state, BlockPos pos) {
        GhostPart clicked = standing(state, pos);
        if (state.getOptionalValue(BlockStateProperties.BED_PART).filter(BedPart.FOOT::equals).isPresent()) {
            BlockPos head = pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
            return List.of(clicked, standing(state.setValue(BlockStateProperties.BED_PART, BedPart.HEAD), head));
        }
        // A pitcher crop has two halves as well, but only grows the upper one later.
        if (state.getOptionalValue(BlockStateProperties.DOUBLE_BLOCK_HALF).filter(DoubleBlockHalf.LOWER::equals).isPresent()
                && !(state.getBlock() instanceof PitcherCropBlock)) {
            BlockState upper = state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER);
            return List.of(clicked, standing(upper, pos.above()));
        }
        return List.of(clicked);
    }

    /** A flower is drawn where the game will shift it to. */
    private static GhostPart standing(BlockState state, BlockPos pos) {
        Vec3 shift = state.getOffset(pos);
        return new GhostPart(pos.immutable(),
                new Piece(state, (int) Math.round(shift.x * 16), (int) Math.round(shift.y * 16), (int) Math.round(shift.z * 16)));
    }
}

package com.thenathe.joinery.cells;

import com.thenathe.joinery.cells.mixin.StandingAndWallBlockItemAccessor;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.BaseCoralWallFanBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.RodBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Which side of its space a block is held from: the floor it stands on, the wall it hangs on, or the ceiling. */
public final class Attachment {
    private Attachment() {}

    public static Direction of(BlockState state) {
        if (state.hasProperty(BlockStateProperties.ATTACH_FACE)) {
            return switch (state.getValue(BlockStateProperties.ATTACH_FACE)) {
                case FLOOR -> Direction.DOWN;
                case CEILING -> Direction.UP;
                case WALL -> state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
            };
        }
        if (onlyHangsOnWalls(state.getBlock())) {
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
        }
        if (growsFromAnySide(state.getBlock())) {
            return state.getValue(BlockStateProperties.FACING).getOpposite();
        }
        return state.getValueOrElse(BlockStateProperties.HANGING, false) ? Direction.UP : Direction.DOWN;
    }

    private static boolean onlyHangsOnWalls(Block block) {
        return block instanceof WallTorchBlock || block instanceof RedstoneWallTorchBlock || block instanceof LadderBlock
                || block instanceof BaseCoralWallFanBlock;
    }

    private static boolean growsFromAnySide(Block block) {
        return block instanceof RodBlock || block instanceof AmethystClusterBlock;
    }

    /**
     * The block as it hangs on a wall or ceiling whose given face was clicked, or null when it has no such form. The
     * game looks for one by where the player looks and what is around the space; here the click alone decides.
     */
    static BlockState on(Direction face, BlockItem item, Player player) {
        if (face == Direction.UP) {
            return null;
        }
        Block block = item instanceof StandingAndWallBlockItem two ? ((StandingAndWallBlockItemAccessor) two).joinery$wallBlock() : item.getBlock();
        BlockState state = block.defaultBlockState();
        boolean wall = face.getAxis().isHorizontal();
        if (onlyHangsOnWalls(block)) {
            return wall ? state.setValue(BlockStateProperties.HORIZONTAL_FACING, face) : null;
        }
        if (growsFromAnySide(block)) {
            return state.setValue(BlockStateProperties.FACING, face);
        }
        if (state.hasProperty(BlockStateProperties.ATTACH_FACE)) {
            return state.setValue(BlockStateProperties.ATTACH_FACE, wall ? AttachFace.WALL : AttachFace.CEILING)
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, wall ? face : player.getDirection());
        }
        return !wall && state.hasProperty(BlockStateProperties.HANGING) ? state.setValue(BlockStateProperties.HANGING, true) : null;
    }

    /** True for a torch on a wall. It leans out from its foot, so one can hang above another in half a block each. */
    static boolean isWallTorch(BlockState state) {
        return state.getBlock() instanceof WallTorchBlock || state.getBlock() instanceof RedstoneWallTorchBlock;
    }
}

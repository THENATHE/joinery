package com.thenathe.joinery.cells;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The shapes of a space with the rails of its fences, panes and walls, and everything around it that they depend on.
 * The game asks for shapes far more often than a fence is built, so these are kept until something there has changed.
 *
 * @param around the cell and the block at each place around the space, in the order they are looked at
 */
record Railed(BlockState host, Object[] around, VoxelShape outline, VoxelShape collision) {
    private static final int ONE_LAYER = 16;
    private static final int TWO_LAYERS = 34;

    static Railed of(MiniLinks.View view, BlockPos pos, BlockState host, List<Piece> pieces) {
        Fencing fencing = Fencing.of(view, pos);
        VoxelShape outline = fencing.shape(false);
        VoxelShape collision = fencing.shape(true);
        boolean hasWalls = false;
        for (Piece piece : pieces) {
            hasWalls |= Posts.isWall(piece.state());
            Piece shown = fencing.shown(piece);
            if (shown != null) {
                outline = Shapes.or(outline, shown.outline());
                collision = Shapes.or(collision, shown.collision());
            }
        }
        // The rails of walls also depend on what lies on them.
        Object[] around = new Object[hasWalls ? TWO_LAYERS : ONE_LAYER];
        look(view, pos, around, true);
        return new Railed(host, around, outline, collision);
    }

    /** Whether nothing has changed since. Asked for every shape query on a space with fences. */
    boolean isCurrent(MiniLinks.View view, BlockPos pos, BlockState hostNow) {
        return host == hostNow && look(view, pos, around, false);
    }

    /** Fills in what is around a space, or compares it with what was there. */
    private static boolean look(MiniLinks.View view, BlockPos pos, Object[] around, boolean fill) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int index = 0;
        for (int y = 0; index < around.length; y++) {
            for (int z = -1; z <= 1; z++) {
                for (int x = -1; x <= 1; x++) {
                    if (x == 0 && y == 0 && z == 0) {
                        continue;
                    }
                    at.setWithOffset(pos, x, y, z);
                    Cell cell = view.cell(at);
                    BlockState block = view.block(at);
                    if (fill) {
                        around[index] = cell;
                        around[index + 1] = block;
                    } else if (around[index] != cell || around[index + 1] != block) {
                        return false;
                    }
                    index += 2;
                }
            }
        }
        return true;
    }
}

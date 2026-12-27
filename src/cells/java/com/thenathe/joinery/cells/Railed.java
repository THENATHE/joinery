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
 * <p>Looking at everything around the space costs far more than the question itself. So the shapes also remember how
 * many changes the worlds had seen when they were last found right, and while that count stands still nothing is
 * looked at.
 */
final class Railed {
    /** For a view of the world whose changes aren't counted. */
    static final int UNCOUNTED = -1;
    private static final int ROW = 2 * Posts.NEAR + 1;
    private static final int ONE_LAYER = 2 * (ROW * ROW - 1);
    private static final int WITH_LAYER_ABOVE = ONE_LAYER + 2 * 9;

    private final BlockState host;
    /** The cell and the block at each place around the space, in the order they are looked at. */
    private final Object[] around;
    private final VoxelShape outline;
    private final VoxelShape collision;
    private volatile int checkedAt = UNCOUNTED;

    private Railed(BlockState host, Object[] around, VoxelShape outline, VoxelShape collision) {
        this.host = host;
        this.around = around;
        this.outline = outline;
        this.collision = collision;
    }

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
        Object[] around = new Object[hasWalls ? WITH_LAYER_ABOVE : ONE_LAYER];
        look(view, pos, around, true);
        return new Railed(host, around, outline, collision);
    }

    VoxelShape outline() {
        return outline;
    }

    VoxelShape collision() {
        return collision;
    }

    /** Whether these were found right for this block when the worlds had seen that many changes. */
    boolean wasCurrentAt(BlockState hostNow, int changes) {
        return host == hostNow && changes == checkedAt && changes != UNCOUNTED;
    }

    /** Whether nothing around the space has changed since. Remembers the count of changes it was asked at. */
    boolean isCurrent(MiniLinks.View view, BlockPos pos, BlockState hostNow, int changes) {
        if (host != hostNow || !look(view, pos, around, false)) {
            return false;
        }
        checkedAt = changes;
        return true;
    }

    /** Fills in what is around a space, or compares it with what was there. */
    private static boolean look(MiniLinks.View view, BlockPos pos, Object[] around, boolean fill) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int index = 0;
        for (int z = -Posts.NEAR; z <= Posts.NEAR; z++) {
            for (int x = -Posts.NEAR; x <= Posts.NEAR; x++) {
                if ((x != 0 || z != 0) && !look(view, at.setWithOffset(pos, x, 0, z), around, index, fill)) {
                    return false;
                }
                index += x != 0 || z != 0 ? 2 : 0;
            }
        }
        for (int z = -1; index < around.length && z <= 1; z++) {
            for (int x = -1; x <= 1; x++) {
                if (!look(view, at.setWithOffset(pos, x, 1, z), around, index, fill)) {
                    return false;
                }
                index += 2;
            }
        }
        return true;
    }

    private static boolean look(MiniLinks.View view, BlockPos at, Object[] around, int index, boolean fill) {
        Cell cell = view.cell(at);
        BlockState block = view.block(at);
        if (fill) {
            around[index] = cell;
            around[index + 1] = block;
            return true;
        }
        return around[index] == cell && around[index + 1] == block;
    }
}

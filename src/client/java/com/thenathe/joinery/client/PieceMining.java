package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.CellChanges;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.CellNetworking;
import com.thenathe.joinery.cells.Cells;
import com.thenathe.joinery.cells.MinedPiece;
import com.thenathe.joinery.cells.Piece;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Mines one piece of a shared space. The game's own mining runs as always; where it asks what block is there, it hears
 * of the piece, and the server is told which one it is.
 */
public final class PieceMining {
    /** The piece being mined, or null while that is an ordinary block or nothing. */
    private static MinedPiece current;
    /** The space the server was last told a piece of, which has to be corrected once an ordinary block is mined there. */
    private static BlockPos told;
    /** The space where a piece was mined last. The next piece there is a new start, though the place is the same. */
    private static BlockPos finished;
    /** What the other players are mining, by their entity id. */
    private static final Map<Integer, MinedPiece> OTHERS = new HashMap<>();

    private PieceMining() {}

    private static Level level() {
        return Minecraft.getInstance().level;
    }

    /** The piece under the crosshair, or the block itself when the space there isn't shared. */
    private static Piece aimedPiece(BlockPos pos) {
        Level level = level();
        Piece piece = Minecraft.getInstance().hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(pos)
                ? Cells.pieceAt(level, pos, hit.getLocation()) : null;
        if (piece != null) {
            return piece;
        }
        Cell cell = CellLevel.of(level).get(pos);
        BlockState host = level.getBlockState(pos);
        return cell == null ? new Piece(host, 0, 0, 0) : cell.host(host);
    }

    private static boolean isShared(BlockPos pos) {
        return CellLevel.of(level()).get(pos) != null;
    }

    /** Mining starts at a place: remembers the piece that is aimed at, and tells the server. */
    public static void start(BlockPos pos) {
        finished = null;
        boolean shared = isShared(pos);
        current = shared ? new MinedPiece(pos.immutable(), aimedPiece(pos)) : null;
        if (shared || pos.equals(told)) {
            ClientPlayNetworking.send(new CellNetworking.Focus(pos, aimedPiece(pos)));
            told = shared ? pos.immutable() : null;
        }
    }

    /** True when going on with mining at a place means another piece than before, which starts over as between two blocks. */
    public static boolean isAnotherPiece(BlockPos pos) {
        if (pos.equals(finished)) {
            return true;
        }
        if (current == null) {
            return isShared(pos);
        }
        return current.pos().equals(pos) && !aimedPiece(pos).equals(current.now(level()));
    }

    /** The block the game should take for the one at a place that the player is mining. */
    public static BlockState mined(BlockPos pos, BlockState host) {
        if (current == null || !current.pos().equals(pos)) {
            return host;
        }
        Piece piece = current.now(level());
        return piece == null ? Blocks.AIR.defaultBlockState() : piece.state();
    }

    /** Takes the mined piece out of its space without waiting for the server. False when it is an ordinary block. */
    public static boolean remove(BlockPos pos) {
        if (current == null || !current.pos().equals(pos) || !isShared(pos)) {
            return false;
        }
        Piece piece = current.now(level());
        if (piece != null) {
            CellChanges.removePiece(level(), pos, piece);
        }
        return true;
    }

    public static void finish(BlockPos pos) {
        finished = current == null ? null : pos.immutable();
        current = null;
        // For a host that was taken in another way than by the mining above.
        if (level().getBlockState(pos).isAir()) {
            CellChanges.hostRemoved(level(), pos);
        }
    }

    static void otherMines(CellNetworking.Mining mining) {
        OTHERS.put(mining.player(), new MinedPiece(mining.pos(), mining.piece()));
    }

    static void disconnected() {
        current = null;
        told = null;
        finished = null;
        OTHERS.clear();
    }

    /** The piece a player is mining at a place, or null when that is the block in the world. */
    public static Piece minedBy(int player, BlockPos pos) {
        boolean self = Minecraft.getInstance().player != null && Minecraft.getInstance().player.getId() == player;
        MinedPiece mined = self ? current : OTHERS.get(player);
        return mined != null && mined.pos().equals(pos) && isShared(pos) ? mined.now(level()) : null;
    }

    /** The piece anyone is mining at a place, the player first, or null when nobody is. */
    public static Piece minedAt(BlockPos pos) {
        if (!isShared(pos)) {
            return null;
        }
        if (current != null && current.pos().equals(pos)) {
            return current.now(level());
        }
        return OTHERS.values().stream().filter(mined -> mined.pos().equals(pos)).map(mined -> mined.now(level()))
                .filter(Objects::nonNull).findFirst().orElse(null);
    }
}

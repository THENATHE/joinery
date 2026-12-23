package com.thenathe.joinery.cells;

import com.thenathe.joinery.config.ServerSettings;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** Compares, after every tick, what small redstone remembers of its connections with working all of them out anew. */
public final class NetWatch {
    private static final int MOST_WRONG = 20;

    private final List<String> wrong = new ArrayList<>();
    private long compared;

    public void start() {
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getAllLevels().forEach(this::compare));
    }

    public List<String> wrong() {
        return List.copyOf(wrong);
    }

    public long compared() {
        return compared;
    }

    private void compare(ServerLevel level) {
        CellStore store = CellLevel.of(level);
        MiniLinks.View remembering = MiniLinks.View.of(level);
        MiniLinks.View working = new MiniLinks.View() {
            @Override
            public Cell cell(BlockPos pos) {
                return store.get(pos);
            }

            @Override
            public BlockState block(BlockPos pos) {
                return remembering.block(pos);
            }

            @Override
            public boolean flows() {
                return ServerSettings.in(level).joinsOverEdges();
            }
        };
        store.chunks().forEach(chunk -> store.forEachIn(chunk, (pos, cell) -> {
            for (Piece piece : cell.pieces(level.getBlockState(pos))) {
                if (Mini.isWire(piece) || Mini.isDiode(piece)) {
                    Spot spot = Spot.of(pos, piece);
                    for (Direction side : spot.sides()) {
                        note(spot + " " + side, MiniLinks.joints(working, spot, side), MiniLinks.joints(remembering, spot, side));
                    }
                    note("piece at " + spot, piece, MiniLinks.at(remembering, spot));
                }
            }
        }));
    }

    private void note(String what, Object expected, Object remembered) {
        compared++;
        if (!expected.equals(remembered) && wrong.size() < MOST_WRONG) {
            wrong.add(what + ": " + remembered + " and not " + expected);
        }
    }
}

package com.thenathe.joinery.cells;

import java.util.HashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** The power that reaches one quarter-size piece, for showing it to a player. */
public final class SmallSignals {
    private SmallSignals() {}

    /** What a line gets from everything but the other small lines of its network. */
    public static int intoLine(ServerLevel level, BlockPos pos, Piece line) {
        Spot spot = Spot.of(pos, line);
        MiniNet.Node node = CellLevel.of(level).net().at(spot);
        return Math.max(MiniPower.intoLine(level, node, new MiniPower.ThroughBlocks(level)), MiniPower.fromDust(level, spot, false, new HashMap<>()));
    }

    public static int intoRear(ServerLevel level, BlockPos pos, Piece diode) {
        return MiniPower.intoRear(level, Spot.of(pos, diode), diode);
    }

    /** The stronger of its two sides. For a repeater that is what locks it. */
    public static int intoSide(ServerLevel level, BlockPos pos, Piece diode) {
        return MiniPower.intoSide(level, Spot.of(pos, diode), diode, Mini.isRepeater(diode));
    }
}

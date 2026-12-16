package com.thenathe.joinery.shapes;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** The checks vanilla makes before a player may change a block, for changes that arrive by Joinery's own packets. */
public final class BuildRights {
    private BuildRights() {}

    public static boolean mayChange(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.level();
        return player.mayBuild() && !player.isSpectator() && level.isLoaded(pos)
                && player.isWithinBlockInteractionRange(pos, 1.0)
                && !level.getServer().isUnderSpawnProtection(level, pos, player)
                && level.mayInteract(player, pos);
    }
}

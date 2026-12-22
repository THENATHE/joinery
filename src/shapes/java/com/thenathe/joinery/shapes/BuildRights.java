package com.thenathe.joinery.shapes;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** What vanilla does around a player's click or change to a block, for those that arrive by Joinery's own packets. */
public final class BuildRights {
    /** How far from the middle of the clicked block, along each axis, vanilla lets a click land. */
    private static final double FARTHEST = 1.0000001;

    private BuildRights() {}

    public static boolean mayChange(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.level();
        return player.mayBuild() && !player.isSpectator() && level.isLoaded(pos)
                && player.isWithinBlockInteractionRange(pos, 1.0)
                && !level.getServer().isUnderSpawnProtection(level, pos, player)
                && level.mayInteract(player, pos);
    }

    /** The same for a click, which also has to land on the block it names. */
    public static boolean mayUse(ServerPlayer player, BlockHitResult hit) {
        return landsOnBlock(hit) && mayChange(player, hit.getBlockPos());
    }

    /** False for a click no game sends, also when a coordinate isn't a number. */
    public static boolean landsOnBlock(BlockHitResult hit) {
        Vec3 fromMiddle = hit.getLocation().subtract(Vec3.atCenterOf(hit.getBlockPos()));
        return Math.abs(fromMiddle.x) < FARTHEST && Math.abs(fromMiddle.y) < FARTHEST && Math.abs(fromMiddle.z) < FARTHEST;
    }

    /** Asks the other mods, such as those that protect land, as Fabric does when a player clicks a block. */
    public static boolean isAllowed(ServerPlayer player, InteractionHand hand, BlockHitResult hit) {
        return UseBlockCallback.EVENT.invoker().interact(player, player.level(), hand, hit) == InteractionResult.PASS;
    }

    /** Counts an item that was used on a block, for the player's statistics and advancements. */
    public static void noteUse(ServerPlayer player, BlockPos clicked, ItemStack used) {
        player.awardStat(Stats.ITEM_USED.get(used.getItem()));
        CriteriaTriggers.ITEM_USED_ON_BLOCK.trigger(player, clicked, used);
    }
}

package com.thenathe.joinery.cells;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A placement that stays in the space it is given, whether or not a block is already there. Once the plan for it is
 * known the block goes through the game's own placing, so that mods which guard land or count placed blocks see it.
 */
public final class SharedPlacement extends BlockPlaceContext {
    private final BlockPos target;
    private final SharePlan plan;

    /** For asking a block how it would stand in a space. */
    SharedPlacement(Player player, InteractionHand hand, ItemStack stack, BlockHitResult hit, BlockPos target) {
        this(player, hand, stack, hit, target, null);
    }

    SharedPlacement(Player player, InteractionHand hand, ItemStack stack, BlockHitResult hit, SharePlan plan) {
        this(player, hand, stack, hit, plan.pos(), plan);
    }

    private SharedPlacement(Player player, InteractionHand hand, ItemStack stack, BlockHitResult hit, BlockPos target, SharePlan plan) {
        super(player, hand, stack, hit);
        this.target = target;
        this.plan = plan;
    }

    /** The plan being carried out, or null when the placement is an ordinary one. */
    public static SharePlan planOf(BlockPlaceContext context) {
        return context instanceof SharedPlacement shared ? shared.plan : null;
    }

    @Override
    public BlockPos getClickedPos() {
        // The parent constructor asks before the field is set.
        return target == null ? super.getClickedPos() : target;
    }

    @Override
    public boolean canPlace() {
        return true;
    }
}

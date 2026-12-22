package com.thenathe.joinery.client;

import com.thenathe.joinery.probe.RedstoneProbe;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;

/** A left click with the redstone probe asks the server for a reading and never starts to mine. */
public final class ProbeClicks implements ClientModInitializer {
    /** The game attacks again every tick while the button is down; only the first of those is a click. */
    private int lastAttack = Integer.MIN_VALUE;

    @Override
    public void onInitializeClient() {
        AttackBlockCallback.EVENT.register((player, level, hand, pos, side) -> {
            if (!level.isClientSide() || !RedstoneProbe.isInUse(player, hand)) {
                return InteractionResult.PASS;
            }
            boolean clicked = player.tickCount < lastAttack || player.tickCount > lastAttack + 1;
            lastAttack = player.tickCount;
            if (clicked && Minecraft.getInstance().hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(pos)) {
                ClientPlayNetworking.send(new RedstoneProbe.Read(hit));
            }
            return InteractionResult.FAIL;
        });
    }
}

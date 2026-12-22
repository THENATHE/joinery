package com.thenathe.joinery.mounts;

import com.thenathe.joinery.shapes.BuildRights;
import com.thenathe.joinery.shapes.Shapes;
import java.util.Set;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;

public final class MountNetworking {
    /** The snap steps a player can choose from, in sixteenths of a block. */
    public static final Set<Integer> STEPS = Set.of(1, 2, 4, 8);

    private MountNetworking() {}

    /** The player hung what is in their hand off the grid. */
    public record Hang(InteractionHand hand, BlockHitResult hit, int step) implements CustomPacketPayload {
        public static final Type<Hang> TYPE = new Type<>(Shapes.id("hang"));
        static final StreamCodec<RegistryFriendlyByteBuf, Hang> CODEC = StreamCodec.composite(
                InteractionHand.STREAM_CODEC, Hang::hand, BlockHitResult.STREAM_CODEC, Hang::hit,
                ByteBufCodecs.VAR_INT, Hang::step, Hang::new);

        @Override
        public Type<Hang> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Hang.TYPE, Hang.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Hang.TYPE, (payload, context) -> hang(context.player(), payload));
    }

    private static void hang(ServerPlayer player, Hang request) {
        ServerLevel level = player.level();
        ItemStack stack = player.getItemInHand(request.hand());
        BlockHitResult hit = request.hit();
        if (!STEPS.contains(request.step()) || !BuildRights.mayUse(player, hit)
                || !stack.isItemEnabled(level.enabledFeatures())) {
            return;
        }
        MountPlan plan = MountPlan.find(level, player, stack, hit, request.step());
        if (plan == null || !BuildRights.mayChange(player, plan.pos())
                || !player.mayUseItemAt(plan.pos(), hit.getDirection(), stack)
                || !BuildRights.isAllowed(player, request.hand(), hit)) {
            return;
        }
        HangingEntity entity = plan.create(level, stack, player);
        if (entity.survives()) {
            entity.playPlacementSound();
            level.gameEvent(player, GameEvent.ENTITY_PLACE, entity.position());
            level.addFreshEntity(entity);
            BuildRights.noteUse(player, hit.getBlockPos(), stack.copy());
            stack.consume(1, player);
        }
    }
}

package com.thenathe.joinery.mounts;

import com.thenathe.joinery.mounts.mixin.ItemFrameAccessor;
import com.thenathe.joinery.shapes.BuildRights;
import com.thenathe.joinery.shapes.Shapes;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.gameevent.GameEvent;

/** Hides an item frame so only what is in it shows, and brings it back. It is vanilla's own flag, saved by vanilla. */
public final class FrameVisibility {
    private FrameVisibility() {}

    /** The player switched a frame between visible and invisible. */
    public record Toggle(int frame) implements CustomPacketPayload {
        public static final Type<Toggle> TYPE = new Type<>(Shapes.id("toggle_frame"));
        static final StreamCodec<RegistryFriendlyByteBuf, Toggle> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Toggle::frame, Toggle::new);

        @Override
        public Type<Toggle> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Toggle.TYPE, Toggle.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Toggle.TYPE, (payload, context) -> toggle(context.player(), payload));
    }

    private static void toggle(ServerPlayer player, Toggle request) {
        if (!(player.level().getEntity(request.frame()) instanceof ItemFrame frame)
                || !player.isWithinEntityInteractionRange(frame, 1.0)
                || !BuildRights.mayChange(player, frame.getPos())
                // A fixed frame is a map maker's, and not for players to change.
                || ((ItemFrameAccessor) frame).joinery$fixed()) {
            return;
        }
        frame.setInvisible(!frame.isInvisible());
        frame.playSound(frame.getRotateItemSound());
        frame.gameEvent(GameEvent.BLOCK_CHANGE, player);
    }
}

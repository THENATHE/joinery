package com.thenathe.joinery.shapes;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.Item;

public final class ShapeNetworking {
    private ShapeNetworking() {}

    /** The player picked a shape for the stack in their main hand. */
    public record SetShape(Item item) implements CustomPacketPayload {
        public static final Type<SetShape> TYPE = new Type<>(Shapes.id("set_shape"));
        static final StreamCodec<RegistryFriendlyByteBuf, SetShape> CODEC =
                ByteBufCodecs.registry(Registries.ITEM).map(SetShape::new, SetShape::item);

        @Override
        public Type<SetShape> type() {
            return TYPE;
        }
    }

    /** The player pressed the key that turns every shape into blocks, with what their own settings have it cover. */
    public record AllToBlocks(ShapeStacks.Coverage coverage) implements CustomPacketPayload {
        public static final Type<AllToBlocks> TYPE = new Type<>(Shapes.id("all_to_blocks"));
        static final StreamCodec<RegistryFriendlyByteBuf, AllToBlocks> CODEC =
                ShapeStacks.Coverage.STREAM_CODEC.<RegistryFriendlyByteBuf>cast().map(AllToBlocks::new, AllToBlocks::coverage);

        @Override
        public Type<AllToBlocks> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(SetShape.TYPE, SetShape.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AllToBlocks.TYPE, AllToBlocks.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(SetShape.TYPE, (payload, context) -> {
            if (!context.player().isSpectator()) {
                ShapeStacks.setHeldShape(context.player(), payload.item());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(AllToBlocks.TYPE, (payload, context) -> {
            if (context.player().isSpectator()) {
                return;
            }
            int changed = ShapeStacks.allToBlocks(context.player(), payload.coverage());
            context.player().sendOverlayMessage(changed > 0
                    ? Component.translatable("joinery.blocks.done", changed) : Component.translatable("joinery.blocks.none"));
        });
    }
}

package com.thenathe.joinery.config;

import com.google.gson.JsonParseException;
import com.thenathe.joinery.shapes.Shapes;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

/** Sends the server's settings to its players, and takes changes from operators. */
public final class SettingsNetworking implements ModInitializer {
    private static final int MAX_JSON_LENGTH = 16384;

    /** The settings in force, and whether this player may change them. */
    public record Sync(String json, boolean mayEdit) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(Shapes.id("settings"));
        static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(MAX_JSON_LENGTH), Sync::json, ByteBufCodecs.BOOL, Sync::mayEdit, Sync::new);

        @Override
        public Type<Sync> type() {
            return TYPE;
        }
    }

    /** An operator saved new settings. */
    public record Update(String json) implements CustomPacketPayload {
        public static final Type<Update> TYPE = new Type<>(Shapes.id("update_settings"));
        static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC =
                ByteBufCodecs.stringUtf8(MAX_JSON_LENGTH).<RegistryFriendlyByteBuf>cast().map(Update::new, Update::json);

        @Override
        public Type<Update> type() {
            return TYPE;
        }
    }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Update.TYPE, Update.CODEC);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> send(server, handler.player));
        ServerPlayNetworking.registerGlobalReceiver(Update.TYPE, (payload, context) -> {
            MinecraftServer server = context.server();
            if (mayEdit(server, context.player())) {
                try {
                    ServerSettings.replace(ServerSettings.fromJson(payload.json()));
                } catch (JsonParseException malformed) {
                    return;
                }
                server.getPlayerList().getPlayers().forEach(player -> send(server, player));
            }
        });
    }

    /** A player became an operator or no longer is one, so they may or may not edit the settings now. */
    public static void permissionsChanged(MinecraftServer server, ServerPlayer player) {
        if (player.connection != null && ServerPlayNetworking.canSend(player, Sync.TYPE)) {
            send(server, player);
        }
    }

    private static void send(MinecraftServer server, ServerPlayer player) {
        ServerPlayNetworking.send(player, new Sync(ServerSettings.get().toJson(), mayEdit(server, player)));
    }

    /** Operators and the host of a singleplayer world. */
    private static boolean mayEdit(MinecraftServer server, ServerPlayer player) {
        return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER) || server.isSingleplayerOwner(player.nameAndId());
    }
}

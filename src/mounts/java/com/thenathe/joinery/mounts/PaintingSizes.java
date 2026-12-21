package com.thenathe.joinery.mounts;

import com.thenathe.joinery.shapes.Shapes;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The painting size each player has picked. Without one, the largest painting that fits is hung, as in vanilla.
 * The server keeps the choice until the player leaves and tells that player's client, so both plan the same painting.
 */
public final class PaintingSizes {
    private static final AttachmentType<PaintingSize> CHOSEN = AttachmentRegistry.create(Shapes.id("painting_size"), builder ->
            builder.copyOnDeath().syncWith(PaintingSize.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

    private PaintingSizes() {}

    /** The player asks for paintings of one size, or for the largest that fits when the size is left out. */
    public record Choose(Optional<PaintingSize> size) implements CustomPacketPayload {
        public static final Type<Choose> TYPE = new Type<>(Shapes.id("painting_size"));
        static final StreamCodec<RegistryFriendlyByteBuf, Choose> CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(PaintingSize.STREAM_CODEC), Choose::size, Choose::new);

        @Override
        public Type<Choose> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Choose.TYPE, Choose.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Choose.TYPE, (payload, context) -> choose(context.player(), payload));
    }

    private static void choose(ServerPlayer player, Choose request) {
        PaintingSize size = request.size().orElse(null);
        if (size == null) {
            player.removeAttached(CHOSEN);
        } else if (PaintingSize.all(player.level()).contains(size)) {
            player.setAttached(CHOSEN, size);
        }
    }

    /** Returns null when the player leaves the size to the game. */
    public static PaintingSize chosen(Player player) {
        return player == null ? null : player.getAttached(CHOSEN);
    }

    /** The size to keep to with this stack. A painting item that names its picture already has its size. */
    static PaintingSize wanted(Player player, ItemStack stack) {
        return stack.has(DataComponents.PAINTING_VARIANT) ? null : chosen(player);
    }

    /** A painting of the wanted size on the grid, picked at random from those that fit the spot. */
    public static Optional<Painting> create(Level level, BlockPos pos, Direction direction, PaintingSize size) {
        List<Holder<PaintingVariant>> fitting = PaintingSize.placeable(level).stream()
                .filter(variant -> size.matches(variant) && new Painting(level, pos, direction, variant).canBePlaced()).toList();
        return Util.getRandomSafe(fitting, level.getRandom()).map(variant -> new Painting(level, pos, direction, variant));
    }
}

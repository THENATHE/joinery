package com.thenathe.joinery.cells;

import com.thenathe.joinery.shapes.BuildRights;
import com.thenathe.joinery.shapes.Shapes;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;

public final class CellNetworking {
    // A chunk packed with shared spaces is far past the normal payload limit.
    private static final int MAX_CHUNK_BYTES = 8 * 1024 * 1024;

    private CellNetworking() {}

    /** One space changed: its host block and its cell, or no cell when it is an ordinary block again. */
    public record Update(BlockPos pos, BlockState host, Optional<Cell> cell) implements CustomPacketPayload {
        public static final Type<Update> TYPE = new Type<>(Shapes.id("cell"));
        static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Update::pos,
                Piece.STATE_CODEC, Update::host,
                ByteBufCodecs.optional(Cell.STREAM_CODEC), Update::cell,
                Update::new);

        @Override
        public Type<Update> type() {
            return TYPE;
        }
    }

    public record Placed(BlockPos pos, Cell cell) {
        static final StreamCodec<RegistryFriendlyByteBuf, Placed> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Placed::pos, Cell.STREAM_CODEC, Placed::cell, Placed::new);
    }

    /** Every cell of a chunk, sent right after the chunk itself. */
    public record ChunkCells(ChunkPos chunk, List<Placed> cells) implements CustomPacketPayload {
        public static final Type<ChunkCells> TYPE = new Type<>(Shapes.id("chunk_cells"));
        static final StreamCodec<RegistryFriendlyByteBuf, ChunkCells> CODEC = StreamCodec.composite(
                ChunkPos.STREAM_CODEC, ChunkCells::chunk,
                Placed.CODEC.apply(ByteBufCodecs.list()), ChunkCells::cells,
                ChunkCells::new);

        @Override
        public Type<ChunkCells> type() {
            return TYPE;
        }
    }

    /**
     * The player placed the block in their hand into a shared space; {@code auto} asks for any free place in it,
     * {@code smallRedstone} for dust, repeaters and comparators at quarter size.
     */
    public record Place(InteractionHand hand, BlockHitResult hit, boolean auto, boolean smallRedstone) implements CustomPacketPayload {
        public static final Type<Place> TYPE = new Type<>(Shapes.id("place"));
        static final StreamCodec<RegistryFriendlyByteBuf, Place> CODEC = StreamCodec.composite(
                InteractionHand.STREAM_CODEC, Place::hand, BlockHitResult.STREAM_CODEC, Place::hit, ByteBufCodecs.BOOL, Place::auto,
                ByteBufCodecs.BOOL, Place::smallRedstone, Place::new);

        @Override
        public Type<Place> type() {
            return TYPE;
        }
    }

    /** The player is about to mine one piece of a shared space. */
    public record Focus(BlockPos pos, Piece piece) implements CustomPacketPayload {
        public static final Type<Focus> TYPE = new Type<>(Shapes.id("focus"));
        static final StreamCodec<RegistryFriendlyByteBuf, Focus> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Focus::pos, Piece.STREAM_CODEC, Focus::piece, Focus::new);

        @Override
        public Type<Focus> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.clientboundPlay().register(Update.TYPE, Update.CODEC);
        PayloadTypeRegistry.clientboundPlay().registerLarge(ChunkCells.TYPE, ChunkCells.CODEC, MAX_CHUNK_BYTES);
        PayloadTypeRegistry.serverboundPlay().register(Place.TYPE, Place.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Focus.TYPE, Focus.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Place.TYPE, (payload, context) ->
                place(context.player(), payload.hand(), payload.hit(), payload.auto(), payload.smallRedstone()));
        ServerPlayNetworking.registerGlobalReceiver(Focus.TYPE, (payload, context) -> {
            if (BuildRights.mayChange(context.player(), payload.pos())) {
                CellChanges.focus(context.player().level(), payload.pos(), payload.piece());
            }
        });
    }

    private static void place(ServerPlayer player, InteractionHand hand, BlockHitResult hit, boolean auto, boolean smallRedstone) {
        ServerLevel level = player.level();
        ItemStack stack = player.getItemInHand(hand);
        if (!BuildRights.mayChange(player, hit.getBlockPos()) || !stack.isItemEnabled(level.enabledFeatures())) {
            return;
        }
        SharePlan plan = SharePlan.find(level, player, hand, stack, hit, auto, smallRedstone);
        if (plan == null || !BuildRights.mayChange(player, plan.pos())) {
            return;
        }
        CellChanges.place(level, plan);
        BlockState placed = plan.piece().state();
        var sounds = placed.getSounds(level);
        sounds.placeSound().ifPresent(sound -> level.playSound(null, plan.pos(), sound, SoundSource.BLOCKS,
                (sounds.volume() + 1) / 2, sounds.pitch() * 0.8f));
        level.gameEvent(GameEvent.BLOCK_PLACE, plan.pos(), GameEvent.Context.of(player, placed));
        stack.consume(1, player);
    }

    static void sendUpdate(ServerLevel level, BlockPos pos, BlockState host, Cell cell) {
        Update update = new Update(pos.immutable(), host, Optional.ofNullable(cell));
        for (ServerPlayer player : PlayerLookup.tracking(level, pos)) {
            ServerPlayNetworking.send(player, update);
        }
    }

    public static void sendChunk(ServerPlayer player, ServerLevel level, ChunkPos chunk) {
        List<Placed> cells = new ArrayList<>();
        CellLevel.of(level).forEachIn(chunk, (pos, cell) -> cells.add(new Placed(pos, cell)));
        if (!cells.isEmpty()) {
            ServerPlayNetworking.send(player, new ChunkCells(chunk, cells));
        }
    }
}

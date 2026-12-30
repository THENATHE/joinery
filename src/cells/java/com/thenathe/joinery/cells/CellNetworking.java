package com.thenathe.joinery.cells;

import com.thenathe.joinery.frame.BuildingFrame;
import com.thenathe.joinery.shapes.BuildRights;
import com.thenathe.joinery.shapes.Shapes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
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

    /** All spaces of a chunk in which a strength or a switch changed during a tick. */
    public record Switched(List<Update> spaces) implements CustomPacketPayload {
        public static final Type<Switched> TYPE = new Type<>(Shapes.id("switched"));
        static final StreamCodec<RegistryFriendlyByteBuf, Switched> CODEC = StreamCodec.composite(
                Update.CODEC.apply(ByteBufCodecs.list()), Switched::spaces, Switched::new);

        @Override
        public Type<Switched> type() {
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

    /** Another player is mining this piece of a shared space, so the cracks are drawn on it. */
    public record Mining(int player, BlockPos pos, Piece piece) implements CustomPacketPayload {
        public static final Type<Mining> TYPE = new Type<>(Shapes.id("mining"));
        static final StreamCodec<RegistryFriendlyByteBuf, Mining> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Mining::player, BlockPos.STREAM_CODEC, Mining::pos, Piece.STREAM_CODEC, Mining::piece, Mining::new);

        @Override
        public Type<Mining> type() {
            return TYPE;
        }
    }

    /**
     * The spaces that go out as {@link Switched} when the tick ends, by their chunks. A pulse running through small redstone changes
     * many of them at once, and some more than once.
     */
    private static final Map<ServerLevel, Map<ChunkPos, Set<BlockPos>>> SWITCHED = new HashMap<>();

    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> sendSwitched());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SWITCHED.clear());
        PayloadTypeRegistry.clientboundPlay().registerLarge(Switched.TYPE, Switched.CODEC, MAX_CHUNK_BYTES);
        PayloadTypeRegistry.clientboundPlay().register(Mining.TYPE, Mining.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Update.TYPE, Update.CODEC);
        PayloadTypeRegistry.clientboundPlay().registerLarge(ChunkCells.TYPE, ChunkCells.CODEC, MAX_CHUNK_BYTES);
        PayloadTypeRegistry.serverboundPlay().register(Place.TYPE, Place.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Focus.TYPE, Focus.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Place.TYPE, (payload, context) ->
                place(context.player(), payload.hand(), payload.hit(), payload.auto(), payload.smallRedstone()));
        ServerPlayNetworking.registerGlobalReceiver(Focus.TYPE, (payload, context) -> {
            // A client that names a block this server doesn't know sends a piece without one.
            if (payload.piece().state() != null && BuildRights.mayChange(context.player(), payload.pos())) {
                mine(context.player(), payload.pos(), payload.piece());
            }
        });
    }

    private static void place(ServerPlayer player, InteractionHand hand, BlockHitResult hit, boolean auto, boolean smallRedstone) {
        ServerLevel level = player.level();
        ItemStack held = player.getItemInHand(hand);
        ItemStack stack = BuildingFrame.stackToPlace(held);
        if (!BuildRights.mayUse(player, hit) || !stack.isItemEnabled(level.enabledFeatures())
                || !BuildRights.mayChange(player, SharePlan.targetOf(hit))) {
            return;
        }
        SharePlan plan = SharePlan.find(level, player, hand, stack, hit, auto, smallRedstone);
        if (plan == null || !BuildRights.mayChange(player, plan.pos()) || !BuildRights.isAllowed(player, hand, hit)) {
            return;
        }
        ItemStack used = stack.copy();
        if (((BlockItem) stack.getItem()).place(new SharedPlacement(player, hand, stack, hit, plan)).consumesAction()) {
            CriteriaTriggers.PLACED_BLOCK.trigger(player, plan.pos(), used);
            BuildRights.noteUse(player, hit.getBlockPos(), used);
            BuildingFrame.placedOne(player, held);
        }
    }

    private static void mine(ServerPlayer player, BlockPos pos, Piece piece) {
        PieceMiner.of(player).joinery$mine(pos, piece);
        Mining mining = new Mining(player.getId(), pos, piece);
        for (ServerPlayer other : PlayerLookup.tracking(player.level(), pos)) {
            if (other != player && ServerPlayNetworking.canSend(other, Mining.TYPE)) {
                ServerPlayNetworking.send(other, mining);
            }
        }
    }

    /** Shows one player a shared space as it is, after something they did to it was refused. */
    public static void sendSpace(ServerPlayer player, BlockPos pos) {
        Cell cell = CellLevel.of(player.level()).get(pos);
        if (cell != null) {
            ServerPlayNetworking.send(player, new Update(pos.immutable(), player.level().getBlockState(pos), Optional.of(cell)));
        }
    }

    /** A strength or a switch in a space changed, and nothing else. */
    static void switched(ServerLevel level, BlockPos pos) {
        SWITCHED.computeIfAbsent(level, key -> new HashMap<>()).computeIfAbsent(ChunkPos.containing(pos), key -> new LinkedHashSet<>())
                .add(pos.immutable());
    }

    private static void sendSwitched() {
        SWITCHED.forEach((level, chunks) -> chunks.forEach((chunk, positions) -> {
            Collection<ServerPlayer> players = PlayerLookup.tracking(level, chunk);
            if (players.isEmpty()) {
                return;
            }
            List<Update> updates = new ArrayList<>(positions.size());
            for (BlockPos pos : positions) {
                Cell cell = CellLevel.of(level).get(pos);
                if (cell != null) {
                    updates.add(new Update(pos, level.getBlockState(pos), Optional.of(cell)));
                }
            }
            Switched switched = new Switched(updates);
            for (ServerPlayer player : players) {
                if (ServerPlayNetworking.canSend(player, Switched.TYPE)) {
                    ServerPlayNetworking.send(player, switched);
                } else {
                    // A client with an older version takes them one by one.
                    updates.forEach(update -> ServerPlayNetworking.send(player, update));
                }
            }
        }));
        SWITCHED.clear();
    }

    /** A space got other pieces. This goes out at once, ahead of what the game itself sends about the block there. */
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

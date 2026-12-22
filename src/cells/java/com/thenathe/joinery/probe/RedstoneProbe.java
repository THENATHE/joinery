package com.thenathe.joinery.probe;

import com.thenathe.joinery.cells.Pulses;
import com.thenathe.joinery.config.ServerSettings;
import com.thenathe.joinery.shapes.BuildRights;
import com.thenathe.joinery.shapes.Shapes;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The redstone probe: a use gives a spot one tick of power, an attack shows what the redstone there is doing. */
public final class RedstoneProbe implements ModInitializer {
    private static final Identifier ID = Shapes.id("redstone_probe");
    /** After the mods that protect land, which say no in the phase before. */
    private static final Identifier LATE = Shapes.id("late");

    public static final Item ITEM = new Item(new Item.Properties().stacksTo(1).setId(ResourceKey.create(Registries.ITEM, ID)));

    /** The player left-clicked with the probe. The game's own packet doesn't say where on the block. */
    public record Read(BlockHitResult hit) implements CustomPacketPayload {
        public static final Type<Read> TYPE = new Type<>(Shapes.id("read_redstone"));
        static final StreamCodec<RegistryFriendlyByteBuf, Read> CODEC =
                BlockHitResult.STREAM_CODEC.<RegistryFriendlyByteBuf>cast().map(Read::new, Read::hit);

        @Override
        public Type<Read> type() {
            return TYPE;
        }
    }

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.ITEM, ID, ITEM);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, ID, ProbeRecipe.SERIALIZER);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES)
                .register(output -> output.insertAfter(Items.FLINT_AND_STEEL, ITEM));
        Pulses.register();

        UseBlockCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, LATE);
        UseBlockCallback.EVENT.register(LATE, (player, level, hand, hit) -> {
            if (!isInUse(player, hand) || !player.mayBuild()) {
                return InteractionResult.PASS;
            }
            if (player instanceof ServerPlayer serverPlayer) {
                pulse(serverPlayer, hand, hit);
            }
            return InteractionResult.SUCCESS;
        });
        // The client sends its own packet and never starts to mine. This stops one that does.
        AttackBlockCallback.EVENT.register((player, level, hand, pos, side) ->
                !level.isClientSide() && isInUse(player, hand) ? InteractionResult.FAIL : InteractionResult.PASS);

        PayloadTypeRegistry.serverboundPlay().register(Read.TYPE, Read.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Read.TYPE, (payload, context) -> read(context.player(), payload.hit()));
    }

    /** Whether clicks with this hand are the probe's: it is held there, and the world has it switched on. */
    public static boolean isInUse(Player player, InteractionHand hand) {
        return player.getItemInHand(hand).is(ITEM) && !player.isSpectator() && ServerSettings.in(player.level()).redstoneProbe;
    }

    private static void pulse(ServerPlayer player, InteractionHand hand, BlockHitResult hit) {
        ServerLevel level = player.level();
        Pulses.start(level, hit);
        Vec3 at = hit.getLocation();
        level.sendParticles(DustParticleOptions.REDSTONE, at.x, at.y, at.z, 4, 0.05, 0.05, 0.05, 0);
        level.playSound(null, hit.getBlockPos(), SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.3f, 0.9f);
        BuildRights.noteUse(player, hit.getBlockPos(), player.getItemInHand(hand));
    }

    private static void read(ServerPlayer player, BlockHitResult hit) {
        if (isInUse(player, InteractionHand.MAIN_HAND) && BuildRights.landsOnBlock(hit) && player.level().isLoaded(hit.getBlockPos())
                && player.isWithinBlockInteractionRange(hit.getBlockPos(), 1.0)) {
            player.sendSystemMessage(ProbeReading.of(player.level(), hit));
        }
    }
}

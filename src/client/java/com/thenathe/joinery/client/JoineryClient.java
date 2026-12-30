package com.thenathe.joinery.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.thenathe.joinery.cells.CellNetworking;
import com.thenathe.joinery.cells.CellStore;
import com.thenathe.joinery.config.SettingsNetworking;
import com.thenathe.joinery.frame.BuildingFrame;
import com.thenathe.joinery.shapes.CopperShapes;
import com.thenathe.joinery.shapes.ShapeFamily;
import com.thenathe.joinery.shapes.ShapeNetworking;
import com.thenathe.joinery.shapes.Shapes;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

public final class JoineryClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Shapes.id("main"));
    private static final KeyMapping SHARE_HOLD = key("share_hold", InputConstants.KEY_LALT);
    private static final KeyMapping SHARE_TOGGLE = key("share_toggle", InputConstants.KEY_J);
    private static final KeyMapping SHAPE = key("shape", InputConstants.KEY_V);
    private static final KeyMapping TO_BLOCKS = key("to_blocks", InputConstants.KEY_B);
    private static final KeyMapping VISUAL_HELPER = key("visual_helper", InputConstants.UNKNOWN.getValue());
    private static final KeyMapping SETTINGS = key("settings", InputConstants.UNKNOWN.getValue());

    private static boolean shareToggled;

    private static KeyMapping key(String name, int defaultKey) {
        return new KeyMapping("key.joinery." + name, InputConstants.Type.KEYBOARD, defaultKey, CATEGORY);
    }

    @Override
    public void onInitializeClient() {
        KeyMappingHelper.registerKeyMapping(SHARE_HOLD);
        KeyMappingHelper.registerKeyMapping(SHARE_TOGGLE);
        KeyMappingHelper.registerKeyMapping(SHAPE);
        KeyMappingHelper.registerKeyMapping(TO_BLOCKS);
        KeyMappingHelper.registerKeyMapping(VISUAL_HELPER);
        KeyMappingHelper.registerKeyMapping(SETTINGS);
        ClientTickEvents.END_CLIENT_TICK.register(JoineryClient::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            shareToggled &= ClientConfig.get().keepToggle;
            JoinerySettings.disconnected();
            PieceMining.disconnected();
        });
        // Copper from mods that load after this one.
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> CopperShapes.link());

        ClientPlayNetworking.registerGlobalReceiver(CellNetworking.Update.TYPE, (payload, context) -> ClientCells.update(payload));
        ClientPlayNetworking.registerGlobalReceiver(CellNetworking.Switched.TYPE, (payload, context) -> payload.spaces().forEach(ClientCells::update));
        ClientPlayNetworking.registerGlobalReceiver(CellNetworking.ChunkCells.TYPE, (payload, context) -> ClientCells.load(payload));
        ClientPlayNetworking.registerGlobalReceiver(CellNetworking.Mining.TYPE, (payload, context) -> PieceMining.otherMines(payload));
        ClientPlayNetworking.registerGlobalReceiver(SettingsNetworking.Sync.TYPE, (payload, context) -> JoinerySettings.received(payload));
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> ClientCells.unload(level, chunk.getPos()));
        // Chunks arrive whole, without any one block changing.
        ClientTickEvents.START_CLIENT_TICK.register(client -> CellStore.changed());

        ModelLoadingPlugin.register(new JoineryModels());
        LevelRenderEvents.COLLECT_SUBMITS.register(PlacementGhost::submit);
        LevelRenderEvents.COLLECT_SUBMITS.register(MountGhost::submit);
        ClientTickEvents.END_CLIENT_TICK.register(MountGhost::tick);
        LevelRenderEvents.COLLECT_SUBMITS.register(FrameOutlines::submit);
        ClientTickEvents.END_CLIENT_TICK.register(FrameOutlines::tick);
    }

    /** True while clicks should place into shared spaces. */
    public static boolean isSharing() {
        return shareToggled || SHARE_HOLD.isDown();
    }

    private static void tick(Minecraft client) {
        if (client.player == null) {
            return;
        }
        while (SHARE_TOGGLE.consumeClick()) {
            shareToggled = !shareToggled;
            client.player.sendOverlayMessage(Component.translatable(shareToggled ? "joinery.placing.on" : "joinery.placing.off"));
        }
        while (VISUAL_HELPER.consumeClick()) {
            ClientConfig config = ClientConfig.get();
            config.visualHelper = !config.visualHelper;
            ClientConfig.save();
            client.player.sendOverlayMessage(Component.translatable(config.visualHelper ? "joinery.visual_helper.on" : "joinery.visual_helper.off"));
        }
        while (TO_BLOCKS.consumeClick()) {
            ClientPlayNetworking.send(new ShapeNetworking.AllToBlocks(ClientConfig.get().toBlocksCoverage()));
        }
        while (SETTINGS.consumeClick()) {
            client.gui.setScreen(JoinerySettings.create(null));
        }
        while (SHAPE.consumeClick()) {
            if (client.player.getMainHandItem().is(BuildingFrame.ITEM)) {
                BuildingFrameWheel.open(client, KeyMappingHelper.getBoundKeyOf(SHAPE));
                continue;
            }
            ShapeFamily family = Shapes.familyOf(client.player.getMainHandItem().getItem());
            if (family != null && client.gui.screen() == null && !client.player.isSpectator()) {
                client.gui.setScreen(ShapeWheelScreen.forShapes(family, client.player.getMainHandItem().getItem(),
                        KeyMappingHelper.getBoundKeyOf(SHAPE)));
            } else if (family == null) {
                PaintingSizeWheel.open(client, KeyMappingHelper.getBoundKeyOf(SHAPE));
            }
        }
    }

    /** Key mappings don't fire while a screen is open, so container screens pass their key presses here. */
    public static boolean keyPressedIn(AbstractContainerScreen<?> screen, KeyEvent event) {
        if (!TO_BLOCKS.matches(event)) {
            return false;
        }
        ClientPlayNetworking.send(new ShapeNetworking.AllToBlocks(ClientConfig.get().toBlocksCoverage()));
        return true;
    }
}

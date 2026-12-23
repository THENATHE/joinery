package com.thenathe.joinery.client;

import com.thenathe.joinery.client.settings.Accent;
import com.thenathe.joinery.client.settings.KitSettingsScreen;
import com.thenathe.joinery.client.settings.LookPreferences;
import com.thenathe.joinery.client.settings.Setting;
import com.thenathe.joinery.client.settings.SettingsPage;
import com.thenathe.joinery.client.settings.SettingsStyle;
import com.thenathe.joinery.config.ServerSettings;
import com.thenathe.joinery.config.SettingsNetworking;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The settings screen: this client's own choices, and the world's rules for those who may change them. */
public final class JoinerySettings {
    private static final List<Integer> MOUNT_STEPS = List.of(1, 2, 4, 8);

    private static boolean mayEditServer;

    private JoinerySettings() {}

    static void received(SettingsNetworking.Sync payload) {
        ServerSettings before = ServerSettings.received();
        ServerSettings settings = ServerSettings.fromJson(payload.json());
        ServerSettings.setReceived(settings);
        mayEditServer = payload.mayEdit();
        if (before != null && (before.joinsOverEdges() != settings.joinsOverEdges() || before.redstonePieces != settings.redstonePieces)) {
            // Lines everywhere are joined another way now, or go dark, though no block has changed.
            Minecraft.getInstance().levelExtractor.allChanged();
        }
    }

    static void disconnected() {
        ServerSettings.setReceived(null);
        mayEditServer = false;
    }

    public static Screen create(Screen parent) {
        ClientConfig client = ClientConfig.get();
        // Outside a world this edits the file the next singleplayer world uses.
        boolean inWorld = Minecraft.getInstance().getConnection() != null;
        ServerSettings inForce = inWorld ? ServerSettings.received() : ServerSettings.get();
        boolean editable = inForce != null && (!inWorld || mayEditServer);
        ServerSettings edited = editable ? ServerSettings.fromJson(inForce.toJson()) : null;

        boolean drawnOverEdges = client.redstoneDrawnOverEdges;
        Runnable save = () -> {
            ClientConfig.save();
            if (client.redstoneDrawnOverEdges != drawnOverEdges && Minecraft.getInstance().level != null) {
                Minecraft.getInstance().levelExtractor.allChanged();
            }
            if (!editable || edited.toJson().equals(inForce.toJson())) {
                return;
            }
            if (!inWorld) {
                ServerSettings.replace(edited);
            } else if (ClientPlayNetworking.canSend(SettingsNetworking.Update.TYPE)) {
                ClientPlayNetworking.send(new SettingsNetworking.Update(edited.toJson()));
            }
        };
        return new KitSettingsScreen(Component.translatable("joinery.title"), parent,
                List.of(placing(client), shapes(client), world(edited, inForce != null)), new ConfigLook(client), save);
    }

    private static SettingsPage placing(ClientConfig config) {
        ClientConfig defaults = new ClientConfig();
        return new SettingsPage(Component.translatable("joinery.page.placing"))
                .caption("ghost")
                .add(toggle("ghost", defaults.ghost, () -> config.ghost, value -> config.ghost = value))
                .add(Setting.slider("ghost_strength", defaults.ghostStrength, ClientConfig.LEAST_GHOST_STRENGTH, 100, 5,
                        value -> Component.literal(value + "%"), () -> config.ghostStrength, value -> config.ghostStrength = value))
                .add(toggle("visual_helper", defaults.visualHelper, () -> config.visualHelper, value -> config.visualHelper = value))
                .note("ghost_when")
                .add(ghostWhen("ghost_small", defaults.ghostSmall, () -> config.ghostSmall, value -> config.ghostSmall = value))
                .add(ghostWhen("ghost_shapes", defaults.ghostShapes, () -> config.ghostShapes, value -> config.ghostShapes = value))
                .add(ghostWhen("ghost_blocks", defaults.ghostBlocks, () -> config.ghostBlocks, value -> config.ghostBlocks = value))
                .add(ghostWhen("ghost_mounts", defaults.ghostMounts, () -> config.ghostMounts, value -> config.ghostMounts = value))
                .caption("keys")
                .add(toggle("keep_toggle", defaults.keepToggle, () -> config.keepToggle, value -> config.keepToggle = value))
                .add(toggle("auto_place", defaults.autoPlace, () -> config.autoPlace, value -> config.autoPlace = value))
                .add(Setting.choice("small_redstone", defaults.smallRedstone ? 0 : 1,
                        List.of(Component.translatable("joinery.small_redstone.small"), Component.translatable("joinery.small_redstone.full")),
                        () -> config.smallRedstone ? 0 : 1, value -> config.smallRedstone = value == 0))
                .add(toggle("redstone_drawn_over_edges", defaults.redstoneDrawnOverEdges, () -> config.redstoneDrawnOverEdges,
                        value -> config.redstoneDrawnOverEdges = value))
                .caption("mounts")
                .add(Setting.choice("mount_step", MOUNT_STEPS.indexOf(defaults.mountStep),
                        MOUNT_STEPS.stream().<Component>map(step -> Component.translatable("joinery.mount_step." + step)).toList(),
                        () -> MOUNT_STEPS.indexOf(config.mountStep), value -> config.mountStep = MOUNT_STEPS.get(value)));
    }

    private static SettingsPage shapes(ClientConfig config) {
        ClientConfig defaults = new ClientConfig();
        return new SettingsPage(Component.translatable("joinery.page.shapes"))
                .caption("picker")
                .add(Setting.choice("picker", defaults.openAsStrip ? 1 : 0,
                        List.of(Component.translatable("joinery.picker.wheel"), Component.translatable("joinery.picker.strip")),
                        () -> config.openAsStrip ? 1 : 0, value -> config.openAsStrip = value == 1))
                .caption("to_blocks")
                .note("to_blocks")
                .add(toggle("blocks_in_bundles", defaults.blocksInBundles, () -> config.blocksInBundles, value -> config.blocksInBundles = value))
                .add(toggle("blocks_in_boxes", defaults.blocksInBoxes, () -> config.blocksInBoxes, value -> config.blocksInBoxes = value))
                .add(toggle("blocks_in_open_container", defaults.blocksInOpenContainer, () -> config.blocksInOpenContainer,
                        value -> config.blocksInOpenContainer = value));
    }

    private static SettingsPage world(ServerSettings settings, boolean known) {
        SettingsPage page = new SettingsPage(Component.translatable("joinery.page.world")).caption("world");
        if (settings == null) {
            return page.note(known ? "server_read_only" : "server_without_mod");
        }
        ServerSettings defaults = new ServerSettings();
        return page.note("world")
                .add(toggle("shared_spaces", defaults.sharedSpaces, () -> settings.sharedSpaces, value -> settings.sharedSpaces = value))
                .add(Setting.slider("pieces_per_space", defaults.piecesPerSpace, 2, ServerSettings.MOST_PIECES, 1,
                        value -> Component.literal(Integer.toString(value)), () -> settings.piecesPerSpace, value -> settings.piecesPerSpace = value))
                .add(toggle("redstone_pieces", defaults.redstonePieces, () -> settings.redstonePieces, value -> settings.redstonePieces = value))
                .add(toggle("redstone_probe", defaults.redstoneProbe, () -> settings.redstoneProbe, value -> settings.redstoneProbe = value))
                .add(toggle("wall_redstone", defaults.wallRedstone, () -> settings.wallRedstone, value -> settings.wallRedstone = value))
                .add(toggle("flowing_redstone", defaults.flowingRedstone, () -> settings.flowingRedstone, value -> settings.flowingRedstone = value))
                .add(toggle("off_grid_mounts", defaults.offGridMounts, () -> settings.offGridMounts, value -> settings.offGridMounts = value));
    }

    private static Setting ghostWhen(String key, GhostWhen defaultValue, Supplier<GhostWhen> getter, Consumer<GhostWhen> setter) {
        return Setting.choice(key, defaultValue.ordinal(),
                List.of(Component.translatable("joinery.ghost_when.placing"), Component.translatable("joinery.ghost_when.always")),
                () -> getter.get().ordinal(), value -> setter.accept(GhostWhen.values()[value]));
    }

    private static Setting toggle(String key, boolean defaultValue, BooleanSupplier getter, Consumer<Boolean> setter) {
        return Setting.toggle(key, defaultValue, () -> getter.getAsBoolean() ? 1 : 0, value -> setter.accept(value != 0));
    }

    /** Keeps the look of the screen in this mod's own client file. */
    private record ConfigLook(ClientConfig config) implements LookPreferences {
        @Override
        public SettingsStyle style() {
            return config.style;
        }

        @Override
        public void setStyle(SettingsStyle style) {
            config.style = style;
            ClientConfig.save();
        }

        @Override
        public boolean light() {
            return config.lightMode;
        }

        @Override
        public void setLight(boolean light) {
            config.lightMode = light;
            ClientConfig.save();
        }

        @Override
        public Accent accent() {
            return config.accent;
        }

        @Override
        public void setAccent(Accent accent) {
            config.accent = accent;
            ClientConfig.save();
        }
    }
}

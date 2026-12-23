package com.thenathe.joinery.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.thenathe.joinery.client.settings.Accent;
import com.thenathe.joinery.client.settings.SettingsStyle;
import com.thenathe.joinery.mounts.MountNetworking;
import com.thenathe.joinery.shapes.ShapeStacks;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** This client's own choices, in {@code config/joinery-client.json}. */
public final class ClientConfig {
    public static final int LEAST_GHOST_STRENGTH = 20;

    private static final Logger LOGGER = LoggerFactory.getLogger("joinery");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("joinery-client.json");
    private static ClientConfig current;

    public SettingsStyle style = SettingsStyle.HOUSE;
    public boolean lightMode = false;
    public Accent accent = Accent.BLUE;

    public boolean ghost = true;
    /** In percent. */
    public int ghostStrength = 60;
    public GhostWhen ghostSmall = GhostWhen.PLACING;
    public GhostWhen ghostShapes = GhostWhen.PLACING;
    public GhostWhen ghostBlocks = GhostWhen.PLACING;
    public GhostWhen ghostMounts = GhostWhen.PLACING;
    /** Shows the ghost of everything that is held, with shared placing on or off. Clicks do what they always do. */
    public boolean visualHelper = false;
    public boolean keepToggle = false;
    /** Puts a block anywhere there is room in the space that was clicked, without aiming at a quarter of it. */
    public boolean autoPlace = false;
    /** With shared placing on, dust, repeaters and comparators go into a quarter at half size. */
    public boolean smallRedstone = true;
    /** Looks only: dust is drawn running up steps the game leaves bare, and small lines over to full-size dust. */
    public boolean redstoneDrawnOverEdges = true;
    /** In sixteenths of a block. */
    public int mountStep = 4;

    public boolean openAsStrip = false;

    public boolean blocksInBundles = true;
    public boolean blocksInBoxes = true;
    public boolean blocksInOpenContainer = true;

    public static ClientConfig get() {
        if (current == null) {
            current = load();
        }
        return current;
    }

    float ghostAlpha() {
        return ghostStrength / 100f;
    }

    boolean showsGhosts() {
        return ghost || visualHelper;
    }

    /** The choice for one kind of thing as it counts now: the visual building helper goes before all of them. */
    GhostWhen inForce(GhostWhen chosen) {
        return visualHelper ? GhostWhen.ALWAYS : chosen;
    }

    ShapeStacks.Coverage toBlocksCoverage() {
        return new ShapeStacks.Coverage(blocksInBundles, blocksInBoxes, blocksInOpenContainer);
    }

    private static ClientConfig load() {
        if (Files.isRegularFile(FILE)) {
            try {
                ClientConfig read = GSON.fromJson(Files.readString(FILE), ClientConfig.class);
                if (read != null) {
                    return read.repaired();
                }
            } catch (IOException | RuntimeException failure) {
                LOGGER.warn("Couldn't read {}; using defaults", FILE, failure);
            }
        }
        return new ClientConfig();
    }

    /** Gson leaves a value it doesn't know null, and a file edited by hand can hold any number. */
    private ClientConfig repaired() {
        ClientConfig defaults = new ClientConfig();
        if (style == null) {
            style = defaults.style;
        }
        if (accent == null) {
            accent = defaults.accent;
        }
        ghostSmall = ghostSmall == null ? defaults.ghostSmall : ghostSmall;
        ghostShapes = ghostShapes == null ? defaults.ghostShapes : ghostShapes;
        ghostBlocks = ghostBlocks == null ? defaults.ghostBlocks : ghostBlocks;
        ghostMounts = ghostMounts == null ? defaults.ghostMounts : ghostMounts;
        if (!MountNetworking.STEPS.contains(mountStep)) {
            mountStep = defaults.mountStep;
        }
        ghostStrength = Math.clamp(ghostStrength, LEAST_GHOST_STRENGTH, 100);
        return this;
    }

    public static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            // Written beside the real file first, so a crash can't leave it half written.
            Path temporary = FILE.resolveSibling(FILE.getFileName() + ".tmp");
            Files.writeString(temporary, GSON.toJson(get()));
            Files.move(temporary, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failure) {
            LOGGER.warn("Couldn't save {}", FILE, failure);
        }
    }
}

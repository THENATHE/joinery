package com.thenathe.joinery.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The rules everyone on a server shares, in {@code config/joinery-server.json}. Operators can change them in play. */
public final class ServerSettings {
    public static final int MOST_PIECES = 8;

    private static final Logger LOGGER = LoggerFactory.getLogger("joinery");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile ServerSettings current;
    /** What the server this client is on has sent; null outside a world. */
    private static volatile ServerSettings received;
    private static Runnable whenRedstoneChanges = () -> {};

    public boolean sharedSpaces = true;
    public int piecesPerSpace = MOST_PIECES;
    public boolean offGridMounts = true;
    /**
     * The master rule for redstone: levers, buttons, torches and dust in shared spaces, quarter-size dust, repeaters,
     * comparators and observers, and the three rules below. Off, every redstone part only places as in
     * vanilla, and what is already built rests.
     */
    public boolean redstonePieces = true;
    /** The redstone probe. Off, its recipe gives nothing and the item does nothing. */
    public boolean redstoneProbe = true;
    /** Dust of either size and quarter-size repeaters and comparators on walls and ceilings. */
    public boolean wallRedstone = true;
    /**
     * Lines join over the edge of a whole block. Off by default, because lines that lie near each other in a world
     * that is already built would be joined by it.
     */
    public boolean flowingRedstone = false;

    public boolean allowsProbe() {
        return redstonePieces && redstoneProbe;
    }

    public boolean allowsWallRedstone() {
        return redstonePieces && wallRedstone;
    }

    public boolean joinsOverEdges() {
        return redstonePieces && flowingRedstone;
    }

    public static ServerSettings get() {
        if (current == null) {
            current = load();
        }
        return current;
    }

    /** The settings that count in a level: the server's own there, and the ones it sent on a client. */
    public static ServerSettings in(Level level) {
        ServerSettings sent = received;
        return level.isClientSide() && sent != null ? sent : get();
    }

    public static ServerSettings received() {
        return received;
    }

    public static void setReceived(ServerSettings settings) {
        received = settings;
    }

    public static void replace(ServerSettings settings) {
        boolean redstoneChanges = get().redstonePieces != settings.redstonePieces || get().joinsOverEdges() != settings.joinsOverEdges();
        current = settings;
        save(settings);
        if (redstoneChanges) {
            whenRedstoneChanges.run();
        }
    }

    /** What is already built rests or runs again, or is joined another way, once a rule for that is changed. */
    public static void whenRedstoneChanges(Runnable action) {
        whenRedstoneChanges = action;
    }

    public String toJson() {
        return GSON.toJson(this);
    }

    /** Reads settings, with anything out of range brought back into it. Throws on text that isn't JSON. */
    public static ServerSettings fromJson(String json) {
        ServerSettings settings = GSON.fromJson(json, ServerSettings.class);
        if (settings == null) {
            throw new JsonParseException("empty settings");
        }
        settings.piecesPerSpace = Math.clamp(settings.piecesPerSpace, 2, MOST_PIECES);
        return settings;
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("joinery-server.json");
    }

    private static ServerSettings load() {
        Path file = file();
        if (Files.isRegularFile(file)) {
            try {
                return fromJson(Files.readString(file));
            } catch (IOException | JsonParseException failure) {
                LOGGER.warn("Couldn't read {}; using defaults", file, failure);
            }
        }
        return new ServerSettings();
    }

    private static void save(ServerSettings settings) {
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            // Written beside the real file first, so a crash can't leave it half written.
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temporary, settings.toJson());
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failure) {
            LOGGER.warn("Couldn't save {}", file, failure);
        }
    }
}

package com.thenathe.joinery.cells;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thenathe.joinery.shapes.Shapes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Keeps a chunk's cells in the chunk's own save data. The world's blocks stay ordinary blocks. */
public final class CellStorage {
    private record Entry(BlockPos pos, Cell cell) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Entry::pos),
                Cell.CODEC.fieldOf("cell").forGetter(Entry::cell)).apply(instance, Entry::new));
    }

    private static final AttachmentType<List<Entry>> CELLS =
            AttachmentRegistry.createPersistent(Shapes.id("cells"), Entry.CODEC.listOf());

    /** A quarter-size repeater or comparator that is waiting, and the game time its wait ends. */
    record Wait(Spot spot, long until) {
        static final Codec<Wait> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(wait -> wait.spot.pos()),
                Codec.INT.fieldOf("dx").forGetter(wait -> wait.spot.dx()),
                Codec.INT.optionalFieldOf("dy", 0).forGetter(wait -> wait.spot.dy()),
                Codec.INT.fieldOf("dz").forGetter(wait -> wait.spot.dz()),
                Codec.LONG.fieldOf("until").forGetter(Wait::until),
                Direction.CODEC.optionalFieldOf("on", Direction.DOWN).forGetter(wait -> wait.spot.on()))
                .apply(instance, (pos, dx, dy, dz, until, on) -> new Wait(new Spot(pos, dx, dy, dz, on), until)));
    }

    private static final AttachmentType<List<Wait>> WAITS =
            AttachmentRegistry.createPersistent(Shapes.id("small_redstone_waits"), Wait.CODEC.listOf());

    /** On a chunk where the redstone in shared spaces rests, as its surroundings were last told. */
    private static final AttachmentType<Boolean> RESTING = AttachmentRegistry.createPersistent(Shapes.id("redstone_rests"), Codec.BOOL);

    /** Chunks whose spaces have changed since they were last written into the chunk. */
    private static final Map<ServerLevel, Set<ChunkPos>> UNWRITTEN = new WeakHashMap<>();

    private CellStorage() {}

    /** Loads the class, which registers the attachment before any chunk is read. */
    static void register() {}

    static void load(ServerLevel level, LevelChunk chunk) {
        List<Entry> entries = chunk.getAttached(CELLS);
        if (entries != null) {
            entries.forEach(entry -> {
                CellLevel.of(level).put(entry.pos.asLong(), entry.cell);
                Cells.loaded(level, entry.pos);
                if (chunk.getBlockState(entry.pos).isAir()) {
                    // The mod that the block in the world came from may be gone.
                    Cells.orphan(level, entry.pos);
                }
            });
        }
        findStrayPorts(level, chunk);
    }

    /** A port without a space behind it, left by a copy of the blocks alone, is in the way of everything and does nothing. */
    private static void findStrayPorts(ServerLevel level, LevelChunk chunk) {
        for (int index = 0; index < chunk.getSectionsCount(); index++) {
            LevelChunkSection section = chunk.getSection(index);
            if (section.hasOnlyAir() || !section.maybeHas(Mini::isPort)) {
                continue;
            }
            BlockPos corner = new BlockPos(chunk.getPos().getMinBlockX(), chunk.getSectionYFromSectionIndex(index) << 4,
                    chunk.getPos().getMinBlockZ());
            for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(15, 15, 15))) {
                if (Mini.isPort(section.getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15))) {
                    Cells.portPlaced(level, pos);
                }
            }
        }
    }

    static void unload(ServerLevel level, LevelChunk chunk) {
        Set<ChunkPos> unwritten = UNWRITTEN.get(level);
        if (unwritten != null && unwritten.remove(chunk.getPos())) {
            write(level, chunk);
        }
        CellLevel.of(level).removeChunk(chunk.getPos());
    }

    static boolean isResting(LevelChunk chunk) {
        return chunk.getAttachedOrElse(RESTING, false);
    }

    static void setResting(LevelChunk chunk, boolean resting) {
        chunk.setAttached(RESTING, resting ? true : null);
    }

    static List<Wait> waits(LevelChunk chunk) {
        return chunk.getAttachedOrElse(WAITS, List.of());
    }

    static void saveWaits(LevelChunk chunk, List<Wait> waits) {
        chunk.setAttached(WAITS, waits.isEmpty() ? null : List.copyOf(waits));
    }

    /**
     * Notes that the spaces of a chunk have changed. A pulse running through small redstone changes many of them each
     * tick, so the chunk's list is only made once, before the chunk can be saved.
     */
    static void save(ServerLevel level, BlockPos pos) {
        UNWRITTEN.computeIfAbsent(level, key -> new HashSet<>()).add(ChunkPos.containing(pos));
    }

    /** Writes the changed chunks. Called at the end of a tick, before the world is saved and before chunks unload. */
    public static void write(ServerLevel level) {
        Set<ChunkPos> unwritten = UNWRITTEN.remove(level);
        if (unwritten != null) {
            for (ChunkPos pos : unwritten) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
                if (chunk != null) {
                    write(level, chunk);
                }
            }
        }
    }

    private static void write(ServerLevel level, LevelChunk chunk) {
        List<Entry> entries = new ArrayList<>();
        CellLevel.of(level).forEachIn(chunk.getPos(), (pos, cell) -> entries.add(new Entry(pos, cell)));
        chunk.setAttached(CELLS, entries.isEmpty() ? null : List.copyOf(entries));
    }
}

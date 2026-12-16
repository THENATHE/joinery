package com.thenathe.joinery.cells;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thenathe.joinery.shapes.Shapes;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

/** Keeps a chunk's cells in the chunk's own save data. The world's blocks stay ordinary blocks. */
final class CellStorage {
    private record Entry(BlockPos pos, Cell cell) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Entry::pos),
                Cell.CODEC.fieldOf("cell").forGetter(Entry::cell)).apply(instance, Entry::new));
    }

    private static final AttachmentType<List<Entry>> CELLS =
            AttachmentRegistry.createPersistent(Shapes.id("cells"), Entry.CODEC.listOf());

    private CellStorage() {}

    /** Loads the class, which registers the attachment before any chunk is read. */
    static void register() {}

    static void load(ServerLevel level, LevelChunk chunk) {
        List<Entry> entries = chunk.getAttached(CELLS);
        if (entries != null) {
            entries.forEach(entry -> CellLevel.of(level).put(entry.pos.asLong(), entry.cell));
        }
    }

    static void save(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunkAt(pos);
        List<Entry> entries = new ArrayList<>(chunk.getAttachedOrElse(CELLS, List.of()));
        entries.removeIf(entry -> entry.pos.equals(pos));
        Cell cell = CellLevel.of(level).get(pos);
        if (cell != null) {
            entries.add(new Entry(pos.immutable(), cell));
        }
        chunk.setAttached(CELLS, entries.isEmpty() ? null : List.copyOf(entries));
    }
}

package com.thenathe.joinery.cells;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thenathe.joinery.config.ServerSettings;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What a shared block space holds besides its host, the ordinary block the world stores there: how far the host is
 * moved, and the other pieces. Never changed once made, so the render and light threads can read it freely.
 */
public final class Cell {
    public static final int MAX_PIECES = ServerSettings.MOST_PIECES;

    public static final Codec<Cell> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("hx", 0).forGetter(cell -> cell.hostX),
            Codec.INT.optionalFieldOf("hy", 0).forGetter(cell -> cell.hostY),
            Codec.INT.optionalFieldOf("hz", 0).forGetter(cell -> cell.hostZ),
            Piece.CODEC.listOf().optionalFieldOf("parts", List.of()).forGetter(Cell::parts)).apply(instance, Cell::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, Cell> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, cell -> cell.hostX,
            ByteBufCodecs.VAR_INT, cell -> cell.hostY,
            ByteBufCodecs.VAR_INT, cell -> cell.hostZ,
            Piece.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_PIECES)), Cell::parts,
            Cell::new);

    private final int hostX;
    private final int hostY;
    private final int hostZ;
    private final List<Piece> parts;
    private volatile Geometry geometry;

    public Cell(int hostX, int hostY, int hostZ, List<Piece> parts) {
        this.hostX = hostX;
        this.hostY = hostY;
        this.hostZ = hostZ;
        this.parts = List.copyOf(parts);
    }

    private record Geometry(BlockState host, VoxelShape outline, VoxelShape collision) {}

    public List<Piece> parts() {
        return parts;
    }

    public Piece host(BlockState state) {
        return new Piece(state, hostX, hostY, hostZ);
    }

    /** The host first, then the parts. */
    public List<Piece> pieces(BlockState hostState) {
        List<Piece> pieces = new ArrayList<>(parts.size() + 1);
        pieces.add(host(hostState));
        pieces.addAll(parts);
        return pieces;
    }

    /** True when there is nothing to remember: the host alone, in its normal place. */
    public boolean isPlain() {
        return parts.isEmpty() && hostX == 0 && hostY == 0 && hostZ == 0;
    }

    public VoxelShape outline(BlockState host) {
        return geometry(host).outline;
    }

    public VoxelShape collision(BlockState host) {
        return geometry(host).collision;
    }

    private Geometry geometry(BlockState host) {
        Geometry known = geometry;
        if (known == null || known.host != host) {
            VoxelShape outline = Shapes.empty();
            VoxelShape collision = Shapes.empty();
            for (Piece piece : pieces(host)) {
                outline = Shapes.or(outline, piece.outline());
                collision = Shapes.or(collision, piece.collision());
            }
            known = new Geometry(host, outline, collision);
            geometry = known;
        }
        return known;
    }

    public int lightEmission(BlockState host) {
        int light = host.getLightEmission();
        for (Piece part : parts) {
            light = Math.max(light, part.state().getLightEmission());
        }
        return light;
    }

    /** The piece a hit on this space landed on. The position is relative to the block's corner. */
    public Piece pieceAt(BlockState host, Vec3 hit) {
        Piece nearest = host(host);
        double nearestDistance = Double.MAX_VALUE;
        for (Piece piece : pieces(host)) {
            VoxelShape shape = piece.outline();
            double distance = shape.closestPointTo(hit).map(point -> point.distanceToSqr(hit)).orElse(Double.MAX_VALUE);
            // Where two pieces touch, the host wins by being first.
            if (distance < nearestDistance - 1.0E-6) {
                nearest = piece;
                nearestDistance = distance;
            }
        }
        return nearest;
    }
}

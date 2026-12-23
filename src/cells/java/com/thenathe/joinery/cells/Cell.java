package com.thenathe.joinery.cells;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thenathe.joinery.config.ServerSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What a shared block space holds besides its host, the ordinary block the world stores there: how far the host is
 * moved, and the other pieces. Never changed once made, so the render and light threads can read it freely.
 */
public final class Cell {
    public static final int MAX_PIECES = ServerSettings.MOST_PIECES;
    private static final int SIDES = Direction.values().length;

    public static final Codec<Cell> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("hx", 0).forGetter(cell -> cell.hostX),
            Codec.INT.optionalFieldOf("hy", 0).forGetter(cell -> cell.hostY),
            Codec.INT.optionalFieldOf("hz", 0).forGetter(cell -> cell.hostZ),
            Piece.CODEC.listOf().optionalFieldOf("parts", List.of()).forGetter(Cell::parts),
            Codec.BOOL.optionalFieldOf("wet", false).forGetter(Cell::isWet)).apply(instance, Cell::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, Cell> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, cell -> cell.hostX,
            ByteBufCodecs.VAR_INT, cell -> cell.hostY,
            ByteBufCodecs.VAR_INT, cell -> cell.hostZ,
            Piece.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_PIECES)), Cell::parts,
            Cell::new);

    /**
     * The shapes of spaces met lately, by their pieces. A cell is made anew whenever a button or torch in it switches,
     * and joining shapes is slow, while the same few spaces keep coming back.
     */
    private static final Map<List<Piece>, Joined> SHAPES = new ConcurrentHashMap<>();
    private static final int MOST_SHAPES = 4096;

    private final int hostX;
    private final int hostY;
    private final int hostZ;
    private final List<Piece> parts;
    private final boolean wet;
    private volatile Geometry geometry;

    public Cell(int hostX, int hostY, int hostZ, List<Piece> parts) {
        this(hostX, hostY, hostZ, parts, false);
    }

    public Cell(int hostX, int hostY, int hostZ, List<Piece> parts, boolean wet) {
        this.hostX = hostX;
        this.hostY = hostY;
        this.hostZ = hostZ;
        this.parts = List.copyOf(parts);
        this.wet = wet;
    }

    private volatile Railed railed;
    private volatile Crossed crossed;

    /**
     * The shape of a space on its own. {@code support} is what the game asks when it wants to know whether something
     * may stand on or hang from the space; {@code sturdy} remembers its answers, as the game does for single blocks.
     */
    private record Geometry(BlockState host, VoxelShape outline, VoxelShape collision, VoxelShape support, byte[] sturdy, List<Piece> posts) {}

    /** The shapes of some pieces put together. */
    private record Joined(VoxelShape outline, VoxelShape collision, VoxelShape support) {
        static Joined of(List<Piece> pieces) {
            VoxelShape outline = Shapes.empty();
            VoxelShape collision = Shapes.empty();
            VoxelShape support = Shapes.empty();
            for (Piece piece : pieces) {
                outline = Shapes.or(outline, piece.outline());
                collision = Shapes.or(collision, piece.collision());
                support = Shapes.or(support, piece.support());
            }
            return new Joined(outline, collision, support);
        }
    }

    /** The shape of a space with the rails of its posts, which also depend on what is beside the space. */
    private record Railed(BlockState host, List<Object> around, VoxelShape outline, VoxelShape collision) {}

    /** The flat pieces that others stand in, which only drawing asks about. */
    private record Crossed(BlockState host, List<Piece> pieces) {}

    public List<Piece> parts() {
        return parts;
    }

    /** True while the space has water in it that its host can't hold. The next host that can takes it up again. */
    boolean isWet() {
        return wet;
    }

    public Piece host(BlockState state) {
        return new Piece(state, hostX, hostY, hostZ);
    }

    /** True when the block in the world stands in a quarter, as a small piece does while it is being mined. */
    boolean hasHostInQuarter() {
        return hostX != 0 && hostZ != 0;
    }

    /** Where the host lies if it is a small piece, which on a wall or ceiling never is the block in the world. */
    Spot hostSpot(BlockPos pos) {
        return new Spot(pos.immutable(), hostX, hostY, hostZ);
    }

    /** Whether the host of another cell is moved just as far. */
    boolean hasHostWhere(Cell other) {
        return hostX == other.hostX && hostY == other.hostY && hostZ == other.hostZ;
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

    private Geometry geometry(BlockState given) {
        // Dust has the same shape at every strength, and changes that often.
        BlockState host = given.getBlock() instanceof RedstoneWireBlock ? given.setValue(RedstoneWireBlock.POWER, 0) : given;
        Geometry known = geometry;
        if (known == null || known.host != host) {
            if (SHAPES.size() >= MOST_SHAPES) {
                SHAPES.clear();
            }
            Joined joined = SHAPES.computeIfAbsent(pieces(host), Joined::of);
            known = new Geometry(host, joined.outline, joined.collision, joined.support, new byte[SIDES * SupportType.values().length], Posts.in(this, host));
            geometry = known;
        }
        return known;
    }

    /** What the pieces together offer to whatever stands on or hangs from the space. */
    public VoxelShape support(BlockState host) {
        return geometry(host).support;
    }

    /** Whether a side of the space holds what needs that kind of footing, whichever pieces make up that side. */
    public boolean isSturdy(BlockState host, BlockGetter level, BlockPos pos, Direction side, SupportType type) {
        byte[] sturdy = geometry(host).sturdy;
        int index = side.ordinal() * SupportType.values().length + type.ordinal();
        if (sturdy[index] == 0) {
            sturdy[index] = (byte) (type.isSupporting(host, level, pos, side) ? 1 : -1);
        }
        return sturdy[index] > 0;
    }

    /** The outline as it is in the world: the pieces, and the rails between fence posts. */
    public VoxelShape outline(BlockState host, BlockGetter level, BlockPos pos) {
        Geometry pieces = geometry(host);
        return pieces.posts.isEmpty() ? pieces.outline : railed(pieces, level, pos).outline;
    }

    public VoxelShape collision(BlockState host, BlockGetter level, BlockPos pos) {
        Geometry pieces = geometry(host);
        return pieces.posts.isEmpty() ? pieces.collision : railed(pieces, level, pos).collision;
    }

    private Railed railed(Geometry pieces, BlockGetter level, BlockPos pos) {
        MiniLinks.View view = MiniLinks.View.of(level);
        Railed known = railed;
        if (known == null || known.host != pieces.host || !Posts.isAround(known.around, view, pos)) {
            VoxelShape outline = Posts.rails(view, pos, this, pieces.host, false);
            VoxelShape collision = Posts.rails(view, pos, this, pieces.host, true);
            for (Piece piece : pieces(pieces.host)) {
                if (!Posts.isPost(piece) || !Posts.hidesPost(view, pos, piece, pieces.posts)) {
                    outline = Shapes.or(outline, piece.outline());
                    collision = Shapes.or(collision, piece.collision());
                }
            }
            known = new Railed(pieces.host, Posts.around(view, pos, pieces.posts), outline, collision);
            railed = known;
        }
        return known;
    }

    /** True for a carpet that runs under or through another piece of its space: stairs, a bed's feet, an end rod. */
    public boolean runsThroughAnotherPiece(BlockState host, Piece piece) {
        Crossed known = crossed;
        if (known == null || known.host != host) {
            List<Piece> pieces = pieces(host);
            known = new Crossed(host, pieces.stream().filter(one -> isCrossed(one, pieces)).toList());
            crossed = known;
        }
        return known.pieces.contains(piece);
    }

    private static boolean isCrossed(Piece piece, List<Piece> pieces) {
        VoxelShape shape = piece.outline();
        return SharePlan.isFlat(shape) && pieces.stream()
                .anyMatch(other -> other != piece && Shapes.joinIsNotEmpty(shape, other.outline(), BooleanOp.AND));
    }

    /** How bright the brightest piece besides the host is. */
    public int partsLight() {
        int light = 0;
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

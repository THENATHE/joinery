package com.thenathe.joinery.cells;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * One block in a shared space and how far it sits from its normal place, in sixteenths of a block. {@code data} is
 * what a quarter-size redstone piece remembers beyond its block state: a line's strength in half steps, a
 * comparator's output.
 *
 * @param on for redstone of Joinery's own that isn't simply a quarter of the floor, the side of the space it lies
 *         against: on a wall or ceiling, or full-size dust on the floor of a space whose walls have lines too. Null
 *         for everything else.
 */
public record Piece(BlockState state, int dx, int dy, int dz, int data, @Nullable Direction on) {
    public static final Codec<Piece> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BlockState.CODEC.fieldOf("state").forGetter(Piece::state),
            Codec.INT.optionalFieldOf("dx", 0).forGetter(Piece::dx),
            Codec.INT.optionalFieldOf("dy", 0).forGetter(Piece::dy),
            Codec.INT.optionalFieldOf("dz", 0).forGetter(Piece::dz),
            Codec.INT.optionalFieldOf("data", 0).forGetter(Piece::data),
            Direction.CODEC.optionalFieldOf("on").forGetter(piece -> Optional.ofNullable(piece.on)))
            .apply(instance, (state, dx, dy, dz, data, on) -> new Piece(state, dx, dy, dz, data, on.orElse(null))));
    public static final StreamCodec<ByteBuf, BlockState> STATE_CODEC = 
            ByteBufCodecs.idMapper(Block.BLOCK_STATE_REGISTRY::byId, Block.BLOCK_STATE_REGISTRY::getId);
    public static final StreamCodec<RegistryFriendlyByteBuf, Piece> STREAM_CODEC = StreamCodec.composite(
            STATE_CODEC, Piece::state,
            ByteBufCodecs.VAR_INT, Piece::dx,
            ByteBufCodecs.VAR_INT, Piece::dy,
            ByteBufCodecs.VAR_INT, Piece::dz,
            ByteBufCodecs.VAR_INT, Piece::data,
            ByteBufCodecs.optional(Direction.STREAM_CODEC), piece -> Optional.ofNullable(piece.on),
            (state, dx, dy, dz, data, on) -> new Piece(state, dx, dy, dz, data, on.orElse(null)));

    private static final VoxelShape LOWER_HALF = Block.box(0, 0, 0, 16, 8, 16);
    private static final VoxelShape UPPER_HALF = Block.box(0, 8, 0, 16, 32, 16);

    public Piece(BlockState state, int dx, int dy, int dz) {
        this(state, dx, dy, dz, 0);
    }

    public Piece(BlockState state, int dx, int dy, int dz, int data) {
        this(state, dx, dy, dz, data, null);
    }

    /** The side of its space the piece is held from. */
    public Direction heldFrom() {
        return on != null ? on : Attachment.of(state);
    }

    /** How far from that side the piece is, in sixteenths: 0 against the block beside the space, more on another piece. */
    public int depth() {
        Direction from = heldFrom();
        return -(dx * from.getStepX() + dy * from.getStepY() + dz * from.getStepZ());
    }

    /** True for a piece that is held by the block beside its space rather than by another piece in it. */
    public boolean isHeldByNeighbour() {
        return depth() == 0;
    }

    public boolean isMoved() {
        return dx != 0 || dy != 0 || dz != 0;
    }

    public Piece withState(BlockState newState) {
        return new Piece(newState, dx, dy, dz, data, on);
    }

    public Piece withData(int newData) {
        return new Piece(state, dx, dy, dz, newData, on);
    }

    public VoxelShape outline() {
        if (Mini.is(this)) {
            return Mini.shape(this);
        }
        VoxelShape shape = place(state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty()));
        // One of two torches above each other on a wall leans past the other; each is aimed at in its own quarter.
        boolean inWallQuarter = (dx != 0 || dz != 0) && dy != 0 && Attachment.isWallTorch(state);
        return inWallQuarter ? Shapes.join(shape, dy < 0 ? LOWER_HALF : UPPER_HALF, BooleanOp.AND) : shape;
    }

    /**
     * What blocks the way. Of small redstone only the observer does; the rest is as flat as dust and is walked through.
     * The port has a shape outside any level, for the game to look for tall pieces in its space, but is none itself.
     */
    public VoxelShape collision() {
        if (Mini.isPort(state)) {
            return Shapes.empty();
        }
        if (Mini.is(this)) {
            return Mini.isObserver(this) ? Mini.shape(this) : Shapes.empty();
        }
        return place(state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty()));
    }

    /** What the piece offers to something that stands on or hangs from its space. Small redstone holds nothing. */
    VoxelShape support() {
        return Mini.is(this) ? Shapes.empty() : place(state.getBlockSupportShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
    }

    private VoxelShape place(VoxelShape shape) {
        if (shape.isEmpty()) {
            return shape;
        }
        // Flowers and grass are shifted at random by position; a piece stands exactly in its slot instead.
        Vec3 random = state.getOffset(BlockPos.ZERO);
        return shape.move(dx / 16.0 - random.x, dy / 16.0 - random.y, dz / 16.0 - random.z);
    }
}

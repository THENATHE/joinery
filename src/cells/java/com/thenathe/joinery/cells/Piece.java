package com.thenathe.joinery.cells;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One block in a shared space and how far it sits from its normal place, in sixteenths of a block. {@code data} is
 * what a quarter-size redstone piece remembers beyond its block state: a line's strength in half steps, a
 * comparator's output.
 */
public record Piece(BlockState state, int dx, int dy, int dz, int data) {
    public static final Codec<Piece> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BlockState.CODEC.fieldOf("state").forGetter(Piece::state),
            Codec.INT.optionalFieldOf("dx", 0).forGetter(Piece::dx),
            Codec.INT.optionalFieldOf("dy", 0).forGetter(Piece::dy),
            Codec.INT.optionalFieldOf("dz", 0).forGetter(Piece::dz),
            Codec.INT.optionalFieldOf("data", 0).forGetter(Piece::data)).apply(instance, Piece::new));
    public static final StreamCodec<ByteBuf, BlockState> STATE_CODEC = 
            ByteBufCodecs.idMapper(Block.BLOCK_STATE_REGISTRY::byId, Block.BLOCK_STATE_REGISTRY::getId);
    public static final StreamCodec<RegistryFriendlyByteBuf, Piece> STREAM_CODEC = StreamCodec.composite(
            STATE_CODEC, Piece::state,
            ByteBufCodecs.VAR_INT, Piece::dx,
            ByteBufCodecs.VAR_INT, Piece::dy,
            ByteBufCodecs.VAR_INT, Piece::dz,
            ByteBufCodecs.VAR_INT, Piece::data,
            Piece::new);

    public Piece(BlockState state, int dx, int dy, int dz) {
        this(state, dx, dy, dz, 0);
    }

    public boolean isMoved() {
        return dx != 0 || dy != 0 || dz != 0;
    }

    public Piece withState(BlockState newState) {
        return new Piece(newState, dx, dy, dz, data);
    }

    public Piece withData(int newData) {
        return new Piece(state, dx, dy, dz, newData);
    }

    public VoxelShape outline() {
        if (Mini.is(this)) {
            return Mini.shape(this);
        }
        return place(state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty()));
    }

    public VoxelShape collision() {
        if (Mini.is(this)) {
            return Mini.isWire(this) ? Shapes.empty() : Mini.shape(this);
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

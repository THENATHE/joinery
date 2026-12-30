package com.thenathe.joinery.shapes;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Arrays;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Every shape a block family can have, in the order the shape picker shows them. */
public enum ShapeKind {
    BLOCK,
    STAIRS,
    SLAB,
    WALL,
    VERTICAL_SLAB,
    STEP,
    VERTICAL_STAIRS,
    VERTICAL_STEP;

    public static final Codec<ShapeKind> CODEC = Codec.stringResolver(ShapeKind::id, ShapeKind::byId);
    public static final StreamCodec<ByteBuf, ShapeKind> STREAM_CODEC = ByteBufCodecs.STRING_UTF8.map(ShapeKind::byId, ShapeKind::id);

    private static ShapeKind byId(String id) {
        return Arrays.stream(values()).filter(kind -> kind.id().equals(id)).findFirst().orElse(null);
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public String translationKey() {
        return "joinery.shape." + id();
    }
}

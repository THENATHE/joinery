package com.thenathe.joinery.mounts;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.PaintingVariantTags;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.level.Level;

/** How many blocks wide and high a painting is. */
public record PaintingSize(int width, int height) {
    public static final StreamCodec<ByteBuf, PaintingSize> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PaintingSize::width, ByteBufCodecs.VAR_INT, PaintingSize::height, PaintingSize::new);

    /** Largest first, as vanilla tries them, and the wider of two with the same area first. */
    public static final Comparator<PaintingSize> LARGEST_FIRST = Comparator.comparingInt(PaintingSize::area).reversed()
            .thenComparing(Comparator.comparingInt(PaintingSize::width).reversed());

    public static PaintingSize of(Holder<PaintingVariant> variant) {
        return new PaintingSize(variant.value().width(), variant.value().height());
    }

    /** The paintings a player can hang. Data packs can add to them. */
    public static List<Holder<PaintingVariant>> placeable(Level level) {
        List<Holder<PaintingVariant>> variants = new ArrayList<>();
        level.registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT).getTagOrEmpty(PaintingVariantTags.PLACEABLE).forEach(variants::add);
        return variants;
    }

    /** Every size those paintings come in, smallest first. */
    public static List<PaintingSize> all(Level level) {
        return placeable(level).stream().map(PaintingSize::of).distinct().sorted(LARGEST_FIRST.reversed()).toList();
    }

    public int area() {
        return width * height;
    }

    public boolean matches(Holder<PaintingVariant> variant) {
        return variant.value().width() == width && variant.value().height() == height;
    }
}

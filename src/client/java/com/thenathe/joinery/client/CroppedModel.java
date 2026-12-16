package com.thenathe.joinery.client;

import com.thenathe.joinery.shapes.ShapeBlock;
import com.thenathe.joinery.shapes.ShapeBoxes;
import com.thenathe.joinery.shapes.ShapeKind;
import com.thenathe.joinery.shapes.Shapes;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * A generated shape drawn by cutting the source block's own full-block model down to the shape's boxes. Nothing is
 * shipped per material, so modded blocks and resource packs work as they are.
 */
final class CroppedModel implements BlockStateModel {
    private final ShapeBlock block;
    private final BlockState state;
    private volatile Cut cut;

    CroppedModel(ShapeBlock block, BlockState state) {
        this.block = block;
        this.state = state;
    }

    /** The finished geometry, and the loaded models it was cut from: after a resource reload it is cut again. */
    private record Cut(BlockStateModelSet models, Part part, BlockStateModel source) {}

    private record Part(Map<Direction, List<BakedQuad>> culled, List<BakedQuad> inner, Material.Baked particleMaterial, int materialFlags)
            implements BlockStateModelPart {
        @Override
        public List<BakedQuad> getQuads(Direction direction) {
            return direction == null ? inner : culled.getOrDefault(direction, List.of());
        }

        @Override
        public boolean useAmbientOcclusion() {
            return true;
        }
    }

    private Cut cut() {
        BlockStateModelSet models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        Cut known = cut;
        if (known == null || known.models != models) {
            BlockStateModel source = models.get(sourceState());
            known = new Cut(models, crop(source), source);
            cut = known;
        }
        return known;
    }

    private BlockState sourceState() {
        return block.kind() == ShapeKind.VERTICAL_SLAB
                ? block.source().defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE)
                : Shapes.baseOfStairs(block.source());
    }

    private Part crop(BlockStateModel source) {
        List<BlockStateModelPart> sourceParts = new ArrayList<>();
        // One fixed variant, so a block whose faces turn at random doesn't show a seam down its middle.
        source.collectParts(RandomSource.create(42), sourceParts);
        Map<Direction, List<BakedQuad>> culled = new EnumMap<>(Direction.class);
        List<BakedQuad> inner = new ArrayList<>();
        for (ShapeBoxes.Box box : block.boxes(state)) {
            for (BlockStateModelPart part : sourceParts) {
                for (Direction side : Direction.values()) {
                    for (BakedQuad quad : part.getQuads(side)) {
                        BakedQuad cropped = QuadCropper.crop(quad, box);
                        if (cropped != null) {
                            boolean onEdge = QuadCropper.isOnBlockEdge(side, box);
                            (onEdge ? culled.computeIfAbsent(side, key -> new ArrayList<>()) : inner).add(cropped);
                        }
                    }
                }
            }
        }
        return new Part(culled, inner, source.particleMaterial(), source.materialFlags());
    }

    /** All faces, for the item. */
    List<BakedQuad> allQuads() {
        Part part = cut().part;
        List<BakedQuad> quads = new ArrayList<>(part.inner);
        part.culled.values().forEach(quads::addAll);
        return quads;
    }

    @Override
    public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
        output.add(cut().part);
    }

    @Override
    public Material.Baked particleMaterial() {
        return cut().source.particleMaterial();
    }

    @Override
    public int materialFlags() {
        return cut().source.materialFlags();
    }
}

package com.thenathe.joinery.client;

import com.google.common.base.Suppliers;
import com.mojang.serialization.MapCodec;
import com.thenathe.joinery.shapes.ShapeBlock;
import com.thenathe.joinery.shapes.Shapes;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.item.ClientItem;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;

/** A generated shape in the inventory or a hand: the block's own model, held the way vanilla holds stairs. */
final class ShapeItemModel implements ItemModel {
    private static final Identifier HELD_LIKE = Identifier.withDefaultNamespace("block/stairs");

    private final ShapeBlock block;
    private final ModelRenderProperties properties;
    private final Matrix4fc transformation;
    private volatile Geometry geometry;

    private ShapeItemModel(ShapeBlock block, ModelRenderProperties properties, Matrix4fc transformation) {
        this.block = block;
        this.properties = properties;
        this.transformation = transformation;
    }

    private record Geometry(BlockStateModelSet models, ItemQuads quads, Supplier<Vector3fc[]> extents, ModelRenderProperties properties) {}

    /** Adds an item definition for every generated shape, since no files are shipped for them. */
    static Map<Identifier, ClientItem> withGeneratedItems(Map<Identifier, ClientItem> items) {
        Map<Identifier, ClientItem> all = new HashMap<>(items);
        for (ShapeBlock block : Shapes.generated()) {
            all.putIfAbsent(BuiltInRegistries.BLOCK.getKey(block), new ClientItem(new Unbaked(block), ClientItem.Properties.DEFAULT));
        }
        return all;
    }

    private Geometry geometry() {
        BlockStateModelSet models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        Geometry known = geometry;
        if (known == null || known.models != models) {
            CroppedModel model = new CroppedModel(block, block.defaultBlockState());
            List<BakedQuad> quads = model.allQuads();
            known = new Geometry(models, ItemQuads.split(quads), Suppliers.memoize(() -> CuboidItemModelWrapper.computeExtents(quads)),
                    new ModelRenderProperties(properties.usesBlockLight(), model.particleMaterial(), properties.transforms()));
            geometry = known;
        }
        return known;
    }

    @Override
    public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext context,
            ClientLevel level, ItemOwner owner, int seed) {
        Geometry current = geometry();
        output.appendModelIdentityElement(this);
        ItemStackRenderState.LayerRenderState layer = output.newLayer();
        if (stack.hasFoil()) {
            layer.setFoilType(ItemStackRenderState.FoilType.STANDARD);
            output.setAnimated();
            output.appendModelIdentityElement(ItemStackRenderState.FoilType.STANDARD);
        }
        layer.setExtents(current.extents);
        layer.setLocalTransform(transformation);
        current.properties.applyToLayer(layer, context);
        layer.setQuads(current.quads);
    }

    private record Unbaked(ShapeBlock block) implements ItemModel.Unbaked {
        @Override
        public MapCodec<? extends ItemModel.Unbaked> type() {
            // Only used to write a definition back to a file, which never happens to these.
            return MapCodec.unit(this);
        }

        @Override
        public ItemModel bake(BakingContext context, Matrix4fc transformation) {
            var baker = context.blockModelBaker();
            var model = baker.getModel(HELD_LIKE);
            return new ShapeItemModel(block, ModelRenderProperties.fromResolvedModel(baker, model, model.getTopTextureSlots()), transformation);
        }

        @Override
        public void resolveDependencies(ResolvableModel.Resolver resolver) {
            resolver.markDependency(HELD_LIKE);
        }
    }
}

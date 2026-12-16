package com.thenathe.joinery.client;

import com.thenathe.joinery.cells.Sharing;
import com.thenathe.joinery.shapes.ShapeBlock;
import com.thenathe.joinery.shapes.Shapes;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.world.level.block.state.BlockState;

/** Gives the generated shapes their models, and lets every block that can share a space draw the whole space. */
final class JoineryModels implements ModelLoadingPlugin {
    @Override
    public void initialize(Context context) {
        for (ShapeBlock block : Shapes.generated()) {
            context.registerBlockStateResolver(block, resolver -> {
                for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                    resolver.setModel(state, new UnbakedShape(new CroppedModel(block, state)));
                }
            });
        }
        context.modifyBlockModelAfterBake().register((model, bake) ->
                Sharing.couldShare(bake.state()) ? new SharedCellModel(model) : model);
    }

    private record UnbakedShape(CroppedModel model) implements BlockStateModel.UnbakedRoot {
        @Override
        public BlockStateModel bake(BlockState state, ModelBaker baker) {
            return model;
        }

        @Override
        public Object visualEqualityGroup(BlockState state) {
            return model;
        }

        @Override
        public void resolveDependencies(ResolvableModel.Resolver resolver) {
            // The source block's model is loaded for that block anyway and is only read once drawing starts.
        }
    }
}

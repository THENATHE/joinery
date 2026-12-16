package com.thenathe.joinery.shapes;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.registry.OxidizableBlocksRegistry;
import net.minecraft.core.component.BlockTransformer;
import net.minecraft.world.item.HoneycombItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;

/** Ties the copper shapes together the way their slabs and stairs are: each age to the next, and bare to waxed. */
public final class CopperShapes {
    private static final Set<Block> AGING = new HashSet<>();
    private static final Set<Block> WAXABLE = new HashSet<>();

    private CopperShapes() {}

    static void register() {
        link();
        // Copper from mods that load after this one.
        ServerLifecycleEvents.SERVER_STARTING.register(server -> link());
    }

    /** Safe to repeat: pairs already known are skipped. */
    public static synchronized void link() {
        linkPairs(WeatheringCopper.NEXT_BY_BLOCK.get(), AGING, OxidizableBlocksRegistry::registerNextStage);
        linkPairs(HoneycombItem.WAXABLES.get(), WAXABLE, OxidizableBlocksRegistry::registerWaxable);
    }

    private static void linkPairs(Map<Block, Block> pairs, Set<Block> done, BiConsumer<Block, Block> register) {
        // Copied, because registering adds to the same map.
        Map.copyOf(pairs).forEach((from, to) -> {
            for (ShapeBlock shape : Shapes.generatedFrom(from)) {
                ShapeBlock partner = Shapes.generatedFrom(to).stream()
                        .filter(other -> other.kind() == shape.kind()).findFirst().orElse(null);
                if (partner != null && done.add(shape)) {
                    register.accept(shape, partner);
                }
            }
        });
    }

    /**
     * What an axe or honeycomb makes of a shape. The tools' own lists are data files naming vanilla's blocks, so the
     * kind of change is told from the particles that go with it.
     */
    public static Optional<BlockState> transformed(BlockState state, BlockTransformer.TransformParticle particle) {
        if (!(state.getBlock() instanceof ShapeBlock shape)) {
            return Optional.empty();
        }
        Block changed = switch (particle) {
            case SCRAPE -> WeatheringCopper.NEXT_BY_BLOCK.get().inverse().get(shape);
            case WAX_ON -> HoneycombItem.WAXABLES.get().get(shape);
            case WAX_OFF -> HoneycombItem.WAXABLES.get().inverse().get(shape);
            case NONE -> null;
        };
        return Optional.ofNullable(changed).map(block -> block.withPropertiesOf(state));
    }
}

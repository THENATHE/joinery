package com.thenathe.joinery.shapes;

import com.thenathe.joinery.shapes.mixin.StairBlockAccessor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/** Generates the upright shapes from every slab and stairs block, and knows which items form a family. */
public final class Shapes implements ModInitializer {
    public static final String MOD_ID = "joinery";

    private static final List<ShapeBlock> GENERATED = new ArrayList<>();
    private static final Map<Block, List<ShapeBlock>> GENERATED_BY_SOURCE = new IdentityHashMap<>();
    private static volatile Map<Item, ShapeFamily> families;

    private static final Identifier AFTER_OTHER_MODS = id("after_other_mods");

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        // Copied first: generating registers more blocks.
        for (Block block : List.copyOf(BuiltInRegistries.BLOCK.stream().toList())) {
            generateFor(BuiltInRegistries.BLOCK.getKey(block), block);
        }
        // Mods that load later register their slabs and stairs after this one has run.
        RegistryEntryAddedCallback.event(BuiltInRegistries.BLOCK).register((rawId, id, block) -> generateFor(id, block));

        CreativeModeTabEvents.MODIFY_OUTPUT_ALL.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER_OTHER_MODS);
        CreativeModeTabEvents.MODIFY_OUTPUT_ALL.register(AFTER_OTHER_MODS, (tab, output) -> {
            output.getDisplayStacks().removeIf(stack -> isReachedFromAnother(stack.getItem()));
            output.getSearchTabStacks().removeIf(stack -> isReachedFromAnother(stack.getItem()));
        });
        CopperShapes.register();
        ShapeNetworking.register();
        // By now every mod has said how its blocks burn.
        ServerLifecycleEvents.SERVER_STARTING.register(server -> copyFlammability());
    }

    private static void copyFlammability() {
        FlammableBlockRegistry flammable = FlammableBlockRegistry.getDefaultInstance();
        for (ShapeBlock shape : GENERATED) {
            FlammableBlockRegistry.Entry source = flammable.get(shape.source());
            if (source != null && source.getBurnOdds() > 0) {
                flammable.add(shape, source);
            }
        }
    }

    private static void generateFor(Identifier id, Block block) {
        if (block instanceof SlabBlock) {
            generate(ShapeKind.VERTICAL_SLAB, id, block);
        } else if (block instanceof StairBlock) {
            generate(ShapeKind.STEP, id, block);
            generate(ShapeKind.VERTICAL_STAIRS, id, block);
            generate(ShapeKind.VERTICAL_STEP, id, block);
        }
    }

    private static void generate(ShapeKind kind, Identifier sourceId, Block source) {
        Identifier id = id(kind.id() + "/" + sourceId.getNamespace() + "/" + sourceId.getPath());
        // The source may look at properties of its own here, such as which half a slab is, that the shape doesn't have.
        int light = source.defaultBlockState().getLightEmission();
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.ofFullCopy(source)
                .mapColor(source.defaultMapColor()).lightLevel(state -> light)
                .setId(ResourceKey.create(Registries.BLOCK, id));
        ShapeBlock block = createShape(kind, source, properties);
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        BlockItem item = new ShapeItem(block, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)));
        Registry.register(BuiltInRegistries.ITEM, id, item);
        item.registerBlocks(Item.BY_BLOCK, item);
        GENERATED.add(block);
        GENERATED_BY_SOURCE.computeIfAbsent(source, key -> new ArrayList<>()).add(block);
        families = null;
    }

    private static ShapeBlock createShape(ShapeKind kind, Block source, BlockBehaviour.Properties properties) {
        if (source instanceof WeatheringCopper) {
            return kind == ShapeKind.STEP ? new WeatheringStepBlock(source, properties) : new WeatheringShapeBlock(kind, source, properties);
        }
        return kind == ShapeKind.STEP ? new StepBlock(source, properties) : new ShapeBlock(kind, source, properties);
    }

    public static List<ShapeBlock> generated() {
        return GENERATED;
    }

    public static List<ShapeBlock> generatedFrom(Block source) {
        return GENERATED_BY_SOURCE.getOrDefault(source, List.of());
    }

    public static BlockState baseOfStairs(Block stairs) {
        return ((StairBlockAccessor) stairs).joinery$baseState();
    }

    /** The family an item belongs to, or null. A family always has at least two shapes. */
    public static ShapeFamily familyOf(Item item) {
        Map<Item, ShapeFamily> known = families;
        if (known == null) {
            known = findFamilies();
            families = known;
        }
        return known.get(item);
    }

    /**
     * Whether the creative inventory leaves an item out: a family is listed once, as its block,
     * or as its first shape when it has no block. The other shapes are a key press away.
     */
    public static boolean isReachedFromAnother(Item item) {
        ShapeFamily family = familyOf(item);
        return family != null && family.first() != item;
    }

    private static Map<Item, ShapeFamily> findFamilies() {
        Map<Block, ShapeFamily> byBase = new HashMap<>();
        Map<Identifier, ShapeFamily> byStairsId = new HashMap<>();
        List<ShapeFamily> all = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block instanceof StairBlock && hasItem(block)) {
                Block base = baseOfStairs(block).getBlock();
                ShapeFamily family = byBase.get(base);
                // Two kinds of stairs can share a base block; the second gets a family without that base.
                if (family == null || family.get(ShapeKind.STAIRS) != null) {
                    family = new ShapeFamily();
                    all.add(family);
                    if (byBase.putIfAbsent(base, family) == null && hasItem(base)) {
                        family.put(ShapeKind.BLOCK, base.asItem());
                    }
                }
                family.put(ShapeKind.STAIRS, block.asItem());
                addGenerated(family, block);
                byStairsId.put(BuiltInRegistries.BLOCK.getKey(block), family);
            }
        }
        for (Block block : BuiltInRegistries.BLOCK) {
            boolean slab = block instanceof SlabBlock;
            if (!slab && !(block instanceof WallBlock) || !hasItem(block)) {
                continue;
            }
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);
            String stem = ShapeNames.stem(id.getPath(), slab ? "_slab" : "_wall");
            ShapeFamily family = stem == null ? null : byStairsId.get(id.withPath(stem + "_stairs"));
            if (family == null) {
                Block base = stem == null ? null : findBase(id, stem);
                family = base == null ? new ShapeFamily() : byBase.computeIfAbsent(base, key -> new ShapeFamily());
                if (base != null) {
                    family.put(ShapeKind.BLOCK, base.asItem());
                }
                if (!all.contains(family)) {
                    all.add(family);
                }
            }
            family.put(slab ? ShapeKind.SLAB : ShapeKind.WALL, block.asItem());
            addGenerated(family, block);
        }
        Map<Item, ShapeFamily> byItem = new IdentityHashMap<>();
        for (ShapeFamily family : all) {
            if (family.items().size() > 1) {
                family.items().values().forEach(item -> byItem.putIfAbsent(item, family));
            }
        }
        return byItem;
    }

    private static void addGenerated(ShapeFamily family, Block source) {
        for (ShapeBlock block : generatedFrom(source)) {
            family.put(block.kind(), block.asItem());
        }
    }

    private static Block findBase(Identifier id, String stem) {
        for (String name : ShapeNames.baseCandidates(stem)) {
            Block block = BuiltInRegistries.BLOCK.getOptional(id.withPath(name)).orElse(null);
            if (block != null && hasItem(block)) {
                return block;
            }
        }
        return null;
    }

    private static boolean hasItem(Block block) {
        return block.asItem() != Items.AIR;
    }
}

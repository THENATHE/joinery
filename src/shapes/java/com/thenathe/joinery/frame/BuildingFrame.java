package com.thenathe.joinery.frame;

import com.mojang.serialization.Codec;
import com.thenathe.joinery.shapes.ShapeFamily;
import com.thenathe.joinery.shapes.ShapeKind;
import com.thenathe.joinery.shapes.Shapes;
import java.util.Optional;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.DispenseBehaviorIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SolidBucketItem;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** The building frame: a shulker box that builds with what is in it, a block picked at random with every click. */
public final class BuildingFrame implements ModInitializer {
    private static final Identifier ID = Shapes.id("building_frame");

    public static final Block BLOCK = new BuildingFrameBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.SHULKER_BOX)
            .mapColor(MapColor.WOOD).setId(ResourceKey.create(Registries.BLOCK, ID)));
    public static final BlockItem ITEM = new BuildingFrameItem(BLOCK, new Item.Properties().stacksTo(1)
            .component(DataComponents.CONTAINER, ItemContainerContents.EMPTY).dispensed(DispenseBehaviorIds.SHULKER_BOX)
            .useBlockDescriptionPrefix().setId(ResourceKey.create(Registries.ITEM, ID)));

    /** The shape everything is placed in. Without it, blocks are placed as they are inside. */
    public static final DataComponentType<ShapeKind> SHAPE = DataComponentType.<ShapeKind>builder()
            .persistent(ShapeKind.CODEC).networkSynchronized(ShapeKind.STREAM_CODEC).build();
    /** There while a click puts the frame itself down. The shape is kept for when it is picked up again. */
    public static final DataComponentType<Unit> PUT_DOWN = DataComponentType.<Unit>builder()
            .persistent(Unit.CODEC).networkSynchronized(Unit.STREAM_CODEC).build();
    /** Decides, together with the contents, which block comes next. */
    static final DataComponentType<Long> ROLL = DataComponentType.<Long>builder()
            .persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.LONG).build();

    /** The player chose what the frame in their main hand places. The shape is left out for blocks as they are inside. */
    public record Choose(Optional<ShapeKind> shape, boolean putDown) implements CustomPacketPayload {
        public static final Type<Choose> TYPE = new Type<>(Shapes.id("building_frame"));
        static final StreamCodec<RegistryFriendlyByteBuf, Choose> CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(ShapeKind.STREAM_CODEC), Choose::shape, ByteBufCodecs.BOOL, Choose::putDown, Choose::new);

        @Override
        public Type<Choose> type() {
            return TYPE;
        }
    }

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.BLOCK, ID, BLOCK);
        Registry.register(BuiltInRegistries.ITEM, ID, ITEM);
        ITEM.registerBlocks(Item.BY_BLOCK, ITEM);
        BlockEntityTypes.SHULKER_BOX.addValidBlock(BLOCK);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Shapes.id("frame_shape"), SHAPE);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Shapes.id("frame_put_down"), PUT_DOWN);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Shapes.id("frame_roll"), ROLL);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, ID, FrameRecipe.SERIALIZER);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES)
                .register(output -> output.insertAfter(Items.FLINT_AND_STEEL, ITEM));

        PayloadTypeRegistry.serverboundPlay().register(Choose.TYPE, Choose.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Choose.TYPE, (payload, context) -> choose(context.player(), payload));
    }

    private static void choose(ServerPlayer player, Choose choice) {
        ItemStack frame = player.getMainHandItem();
        if (!frame.is(ITEM) || player.isSpectator()) {
            return;
        }
        if (choice.putDown) {
            frame.set(PUT_DOWN, Unit.INSTANCE);
        } else {
            frame.remove(PUT_DOWN);
            frame.set(SHAPE, choice.shape.orElse(null));
        }
    }

    /** Null while blocks are placed as they are inside. */
    public static ShapeKind shapeOf(ItemStack frame) {
        return frame.get(SHAPE);
    }

    public static boolean isPutDown(ItemStack frame) {
        return frame.has(PUT_DOWN);
    }

    public static ItemContainerContents contentsOf(ItemStack frame) {
        return frame.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
    }

    /**
     * What a click with this stack places: the stack itself, or for a frame the one block that comes next. Empty when a
     * frame has nothing to place.
     */
    public static ItemStack stackToPlace(ItemStack held) {
        if (!held.is(ITEM) || isPutDown(held)) {
            return held;
        }
        FrameContents.Pick next = next(held);
        return next == null ? ItemStack.EMPTY : next.stack();
    }

    private static FrameContents.Pick next(ItemStack frame) {
        ShapeKind shape = shapeOf(frame);
        return FrameContents.pick(contentsOf(frame), item -> placedAs(item, shape), frame.getOrDefault(ROLL, 0L));
    }

    /** Takes the block that {@link #stackToPlace} named out of the frame, now that it is placed. Does nothing to any other stack. */
    public static void placedOne(Player player, ItemStack held) {
        if (!held.is(ITEM) || isPutDown(held)) {
            return;
        }
        FrameContents.Pick placed = next(held);
        if (placed != null && (player == null || !player.hasInfiniteMaterials())) {
            held.set(DataComponents.CONTAINER, FrameContents.without(contentsOf(held), placed));
        }
        rollAgain(held);
    }

    static void rollAgain(ItemStack frame) {
        frame.set(ROLL, FrameContents.nextRoll(frame.getOrDefault(ROLL, 0L)));
    }

    /**
     * The item that is placed for one inside the frame, or null when it is left out: it is no block, or there is none like
     * it in that shape. A whole block without any other shape counts as a block of its own family.
     */
    public static Item placedAs(Item item, ShapeKind shape) {
        // Powder snow is placed from a bucket, which would have to go somewhere. Boxes don't hold frames, but commands do.
        if (!(item instanceof BlockItem blockItem) || item instanceof SolidBucketItem || item == ITEM) {
            return null;
        }
        if (shape == null) {
            return item;
        }
        ShapeFamily family = Shapes.familyOf(item);
        if (family != null) {
            return family.get(shape);
        }
        boolean whole = blockItem.getBlock().defaultBlockState().isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        return shape == ShapeKind.BLOCK && whole ? item : null;
    }

    static Component whyNothing(ItemStack frame) {
        ItemContainerContents contents = contentsOf(frame);
        if (!contents.nonEmptyItems().iterator().hasNext()) {
            return Component.translatable("joinery.frame.empty");
        }
        ShapeKind shape = shapeOf(frame);
        return shape == null || FrameContents.pick(contents, item -> placedAs(item, null), 0) == null
                ? Component.translatable("joinery.frame.no_blocks")
                : Component.translatable("joinery.frame.no_such_shape", Component.translatable(shape.translationKey()));
    }
}

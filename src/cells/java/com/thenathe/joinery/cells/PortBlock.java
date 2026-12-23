package com.thenathe.joinery.cells;

import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The block the world holds where a space has quarter-size redstone in it. It has no shape and draws nothing; the
 * pieces of the space do that. It is there because the game, and mods that speed up redstone, only ask the block in
 * the world about power: this one answers for the small pieces, and hears when something beside the space changes.
 * It is deliberately not redstone dust, which those mods would take into their own wiring.
 */
public final class PortBlock extends Block {
    /** How bright the brightest piece of the space is. */
    public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 15);

    private static final VoxelShape TALL_SLIVER = Shapes.box(0.5, 0, 0.5, 0.501, 1.5, 0.501);

    /** Set while full-size dust works out its own strength, where a mod has taken that over from the game. */
    private static final ThreadLocal<Boolean> DUST_ASKS = ThreadLocal.withInitial(() -> false);
    /** Set while this mod asks what full-size dust would get if no small line were there. */
    private static final ThreadLocal<Boolean> LINES_SILENT = ThreadLocal.withInitial(() -> false);

    PortBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LIGHT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIGHT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    /**
     * The game asks a block once, outside any level, whether it reaches into the space above, and then looks no
     * further. Pieces such as fences do, so the port says yes. In a level the pieces answer for their own shape.
     */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return level == EmptyBlockGetter.INSTANCE ? TALL_SLIVER : Shapes.empty();
    }

    /** One without pieces, from a copy of the blocks alone, isn't in the way of a block that is placed. */
    @Override
    protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        return true;
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (RedstoneRule.rests(level)) {
            return 0;
        }
        boolean lines = !LINES_SILENT.get();
        return MiniLinks.emitted(MiniLinks.View.of(level), pos, direction.getOpposite(), lines, lines && !dustIsAsking());
    }

    /**
     * What the space gives a solid block beside it. Full-size dust on the other side of that block gets nothing
     * from a small line this way, just as it gets nothing from other dust through a block.
     */
    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (RedstoneRule.rests(level)) {
            return 0;
        }
        boolean lines = !LINES_SILENT.get() && !dustIsAsking();
        return MiniLinks.emitted(MiniLinks.View.of(level), pos, direction.getOpposite(), lines);
    }

    /** Dust beside the space lies on the floor, so it turns to what lies on the floor in here and not to lines on walls. */
    @Override
    protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos, @Nullable Direction direction) {
        return direction != null && !RedstoneRule.rests(level) && MiniLinks.takesDust(MiniLinks.View.of(level), pos, direction);
    }

    /** The game's own dust stops giving signals while it asks what powers it; that is how it is known to be asking. */
    private static boolean dustIsAsking() {
        return DUST_ASKS.get() || !Blocks.REDSTONE_WIRE.defaultBlockState().isSignalSource();
    }

    /** Asks something on behalf of full-size dust that is working out its strength. */
    public static <T> T whileDustAsks(Supplier<T> question) {
        boolean before = DUST_ASKS.get();
        DUST_ASKS.set(true);
        try {
            return question.get();
        } finally {
            DUST_ASKS.set(before);
        }
    }

    /** For a mod whose own wiring can only be marked where it starts and ends asking. */
    public static void dustAsks(boolean asking) {
        DUST_ASKS.set(asking);
    }

    static boolean areLinesSilent() {
        return LINES_SILENT.get();
    }

    /** Asks something as if no small line gave any power. */
    static int withoutLines(IntSupplier question) {
        boolean before = LINES_SILENT.get();
        LINES_SILENT.set(true);
        try {
            return question.getAsInt();
        } finally {
            LINES_SILENT.set(before);
        }
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side,
            BlockPos besidePos, BlockState beside, RandomSource random) {
        if (level instanceof ServerLevel serverLevel) {
            MiniObservers.blockChanged(serverLevel, pos, side);
        }
        return state;
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation,
            boolean movedByPiston) {
        if (level instanceof ServerLevel serverLevel) {
            if (block instanceof RedstoneWireBlock) {
                MiniRedstone.dustChanged(serverLevel, pos);
            } else {
                MiniRedstone.touched(serverLevel, pos);
            }
        }
    }
}

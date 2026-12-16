package com.thenathe.joinery.shapes;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;

/** An upright shape of unwaxed copper, which ages like the copper it was cut from. */
public final class WeatheringShapeBlock extends ShapeBlock implements WeatheringCopper {
    public WeatheringShapeBlock(ShapeKind kind, Block source, Properties properties) {
        super(kind, source, properties);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        changeOverTime(state, level, pos, random);
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return WeatheringCopper.getNext(source()).isPresent();
    }

    @Override
    public WeatherState getAge() {
        return ((WeatheringCopper) source()).getAge();
    }
}

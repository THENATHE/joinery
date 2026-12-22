package com.thenathe.joinery.probe;

import com.thenathe.joinery.cells.CellSignals;
import com.thenathe.joinery.cells.Cells;
import com.thenathe.joinery.cells.Mini;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.PortBlock;
import com.thenathe.joinery.cells.SmallSignals;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;

/** What the redstone probe says about a block, or about one piece of a shared space: a few short lines for the chat. */
public final class ProbeReading {
    private ProbeReading() {}

    public static Component of(ServerLevel level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        BlockState host = level.getBlockState(pos);
        Piece piece = Cells.pieceAt(level, pos, hit.getLocation());
        if (piece != null && Mini.is(piece)) {
            return small(level, pos, piece);
        }
        BlockState state = piece == null ? host : piece.state();
        List<Component> facts = facts(state);
        if (state.getBlock() instanceof ComparatorBlock) {
            facts.add(text("output", level.getBlockEntity(pos) instanceof ComparatorBlockEntity comparator ? comparator.getOutputSignal() : 0));
        }
        if (piece == null) {
            if (state.isRedstoneConductor(level, pos)) {
                facts.add(throughBlock(level, pos));
            }
            if (state.hasAnalogOutputSignal()) {
                facts.add(text("measured", state.getAnalogOutputSignal(level, pos, hit.getDirection())));
            }
        }
        String of = piece == null ? "" : "space_";
        boolean dust = state.getBlock() instanceof RedstoneWireBlock;
        return lines(title(name(state), facts), sides(of + "gets", side -> into(level, pos.relative(side), side, dust)),
                sides(of + "gives", side -> level.getSignal(pos, side.getOpposite())));
    }

    private static Component small(ServerLevel level, BlockPos pos, Piece piece) {
        List<Component> facts = facts(piece.state());
        if (Mini.isWire(piece)) {
            facts.add(text("line", piece.data(), Mini.MOST));
            facts.add(text("into_line", SmallSignals.intoLine(level, pos, piece)));
        } else {
            if (Mini.isComparator(piece)) {
                facts.add(text("output", Mini.outputPower(piece)));
            }
            facts.add(text("back", SmallSignals.intoRear(level, pos, piece)));
            facts.add(text("side", SmallSignals.intoSide(level, pos, piece)));
        }
        return lines(title(text("small", name(piece.state())), facts),
                sides("space_gives", side -> level.getSignal(pos, side.getOpposite())));
    }

    /** What the block itself shows: strength, delay, mode, on or off. */
    private static List<Component> facts(BlockState state) {
        List<Component> facts = new ArrayList<>();
        if (state.getBlock() instanceof RedstoneWireBlock) {
            facts.add(text("power", state.getValue(RedstoneWireBlock.POWER)));
        }
        state.getOptionalValue(BlockStateProperties.POWERED).or(() -> state.getOptionalValue(BlockStateProperties.LIT))
                .ifPresent(on -> facts.add(text(on ? "on" : "off")));
        if (state.getBlock() instanceof RepeaterBlock) {
            facts.add(text("delay", state.getValue(RepeaterBlock.DELAY)));
            facts.add(text(state.getValue(RepeaterBlock.LOCKED) ? "locked" : "not_locked"));
        }
        if (state.getBlock() instanceof ComparatorBlock) {
            facts.add(text(state.getValue(ComparatorBlock.MODE).getSerializedName()));
        }
        return facts;
    }

    /** The game calls the block Redstone Wire. Players know it by its item. */
    private static Component name(BlockState state) {
        return state.getBlock() instanceof RedstoneWireBlock ? state.getBlock().asItem().getDefaultInstance().getHoverName()
                : state.getBlock().getName();
    }

    /** Whether a solid block is powered so that dust beside it lights up, or only by dust, which other dust doesn't take. */
    private static Component throughBlock(ServerLevel level, BlockPos pos) {
        int strong = strongInto(level, pos);
        if (strong > 0) {
            return text("strong", strong);
        }
        int weak = level.getDirectSignalTo(pos);
        return weak > 0 ? text("weak", weak) : text("unpowered");
    }

    /** The power a solid block has from anything but dust. */
    private static int strongInto(ServerLevel level, BlockPos pos) {
        int strong = 0;
        for (Direction side : Direction.values()) {
            BlockPos beside = pos.relative(side);
            if (level.isLoaded(beside)) {
                boolean dust = level.getBlockState(beside).getBlock() instanceof RedstoneWireBlock;
                strong = Math.max(strong, dust ? CellSignals.ofParts(level, beside, side, true)
                        : PortBlock.whileDustAsks(() -> level.getDirectSignal(beside, side)));
            }
        }
        return strong;
    }

    /** What the block at a place gives a block beside it. Dust takes nothing through a solid block that only dust powers. */
    private static int into(ServerLevel level, BlockPos from, Direction side, boolean dust) {
        if (!level.isLoaded(from)) {
            return 0;
        }
        boolean solid = level.getBlockState(from).isRedstoneConductor(level, from);
        return dust && solid ? strongInto(level, from) : level.getSignal(from, side);
    }

    /** The sides that have a signal, with how strong it is, or that none has. */
    private static Component sides(String what, ToIntFunction<Direction> signal) {
        List<Component> sides = new ArrayList<>();
        int first = signal.applyAsInt(Direction.DOWN);
        boolean same = true;
        for (Direction side : Direction.values()) {
            int strength = signal.applyAsInt(side);
            same &= strength == first;
            if (strength > 0) {
                sides.add(text("side." + side.getSerializedName(), strength));
            }
        }
        Component list = sides.isEmpty() ? text("nothing") : same ? text("every_side", first) : joined(sides);
        return text(what, list.copy().withStyle(sides.isEmpty() ? ChatFormatting.DARK_GRAY : ChatFormatting.WHITE)).withStyle(ChatFormatting.GRAY);
    }

    private static Component title(Component name, List<Component> facts) {
        MutableComponent title = Component.empty().append(name.copy().withStyle(ChatFormatting.RED));
        return facts.isEmpty() ? title : title.append(": ").append(joined(facts));
    }

    private static Component joined(List<Component> parts) {
        MutableComponent all = Component.empty();
        for (int part = 0; part < parts.size(); part++) {
            all.append(part == 0 ? "" : ", ").append(parts.get(part));
        }
        return all;
    }

    private static Component lines(Component... lines) {
        MutableComponent all = Component.empty();
        for (int line = 0; line < lines.length; line++) {
            all.append(line == 0 ? "" : "\n").append(lines[line]);
        }
        return all;
    }

    private static MutableComponent text(String key, Object... arguments) {
        return Component.translatable("joinery.probe." + key, arguments);
    }
}

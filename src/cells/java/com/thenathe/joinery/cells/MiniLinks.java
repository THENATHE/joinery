package com.thenathe.joinery.cells;

import com.thenathe.joinery.config.ServerSettings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * What a line of Joinery's own joins and where it points: quarter-size ones, and full-size ones on walls. The server
 * uses this for the power a space gives its neighbours, the client for drawing the lines, so both always agree.
 */
public final class MiniLinks {
    /** The most a line climbs or drops to join the one beside it: half a block. */
    public static final int STEP = 8;
    /** The same where the world lets redstone travel more easily, and always between full-size lines, as in the game. */
    public static final int WHOLE_STEP = 16;
    /** What may lie between a floor and the foot of a wall without parting the lines on them: a carpet. */
    private static final int THIN = 2;

    private MiniLinks() {}

    /** The blocks and cells of a level, or of the part of one that is being drawn. */
    public interface View {
        Cell cell(BlockPos pos);

        BlockState block(BlockPos pos);

        /** Whether lines join over the edge of a whole block. */
        default boolean flows() {
            return false;
        }

        /** Whether a small observer may be in or beside a space. May say yes too often. */
        default boolean mayHaveObserversNear(BlockPos pos) {
            return true;
        }

        /** What is remembered of the connections in this level, or null where they have to be worked out. */
        default MiniNet net() {
            return null;
        }

        static View of(BlockGetter level) {
            return new View() {
                @Override
                public Cell cell(BlockPos pos) {
                    return CellLevel.find(level, pos);
                }

                @Override
                public BlockState block(BlockPos pos) {
                    if (isServersOwn()) {
                        BlockState state = CellLevel.loadedBlock((ServerLevel) level, pos);
                        return state == null ? Blocks.AIR.defaultBlockState() : state;
                    }
                    // Asking a level for a block outside what is loaded would load it; a line must never do that.
                    return level instanceof Level loaded && !loaded.isLoaded(pos) ? Blocks.AIR.defaultBlockState()
                            : level.getBlockState(pos);
                }

                @Override
                public boolean flows() {
                    return level instanceof Level loaded && ServerSettings.in(loaded).joinsOverEdges();
                }

                @Override
                public boolean mayHaveObserversNear(BlockPos pos) {
                    return !(level instanceof CellLevel cells) || cells.joinery$cells().mayHaveObserversNear(pos);
                }

                @Override
                public MiniNet net() {
                    return isServersOwn() ? CellLevel.of(level).net() : null;
                }

                /** Whether the server's thread asks about a level of its own, and not a chunk that is being drawn or the like. */
                private boolean isServersOwn() {
                    return level instanceof ServerLevel server && server.getServer().isSameThread();
                }
            };
        }

        /**
         * A look at one place and what is right around it, for a question asked very often: it keeps the chunk it last
         * looked in. Only for one piece of work, as chunks come and go.
         */
        static View near(BlockGetter level) {
            View view = of(level);
            if (!(level instanceof ServerLevel server) || !server.getServer().isSameThread()) {
                return view;
            }
            CellStore store = CellLevel.of(level);
            return new View() {
                private LevelChunk chunk;
                private long chunkPos;

                @Override
                public Cell cell(BlockPos pos) {
                    return store.get(pos);
                }

                @Override
                public BlockState block(BlockPos pos) {
                    long wanted = ChunkPos.pack(pos);
                    if (chunk == null || chunkPos != wanted) {
                        chunk = server.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
                        chunkPos = wanted;
                    }
                    return chunk == null || server.isOutsideBuildHeight(pos) ? Blocks.AIR.defaultBlockState() : chunk.getBlockState(pos);
                }
            };
        }

        /**
         * The same view with each space looked at once. Chunks are drawn while the world goes on changing, so a line
         * found by one question could be gone by the next. For one thread and one piece of work.
         */
        static View steady(View view) {
            Map<BlockPos, Optional<Cell>> cells = new HashMap<>();
            return new View() {
                @Override
                public Cell cell(BlockPos pos) {
                    return cells.computeIfAbsent(pos.immutable(), key -> Optional.ofNullable(view.cell(key))).orElse(null);
                }

                @Override
                public BlockState block(BlockPos pos) {
                    return view.block(pos);
                }

                @Override
                public boolean flows() {
                    return view.flows();
                }

                @Override
                public boolean mayHaveObserversNear(BlockPos pos) {
                    return view.mayHaveObserversNear(pos);
                }
            };
        }
    }

    /** The piece of Joinery's own redstone lying at a spot, or null. */
    public static Piece at(View view, Spot spot) {
        MiniNet net = view.net();
        Piece remembered = net == null ? null : net.pieceAt(spot);
        if (remembered != null) {
            return remembered;
        }
        Cell cell = view.cell(spot.pos());
        if (cell == null) {
            return null;
        }
        for (Piece piece : cell.parts()) {
            if (spot.holds(piece) && Mini.is(piece)) {
                return piece;
            }
        }
        // A piece that is being mined is the block in the world for that long.
        Piece host = cell.host(view.block(spot.pos()));
        return spot.holds(host) && Mini.is(host) ? host : null;
    }

    /**
     * The side on which another spot meets this one, or null when the two don't meet on the given side of this
     * one. Two lines meet where their edges lie together: straight on, over a step of at most a block, into the corner
     * of a floor and a wall or two walls, or around the edge of a block. Whether they are joined there also depends on
     * {@link #isOverEdge} and {@link #passing}.
     */
    static Direction meets(Spot spot, Direction side, Spot other) {
        BlockPos from = spot.pos();
        Direction surface = spot.on();
        Direction off = surface.getOpposite();
        if (other.on() == off) {
            return null;
        }
        for (Direction.Axis axis : Direction.Axis.VALUES) {
            boolean across = axis != surface.getAxis() && axis != side.getAxis();
            if (across && Math.abs(spot.middle(axis, from) - other.middle(axis, from)) >= spot.reach() + other.reach()) {
                return null;
            }
        }
        if (other.on() == surface) {
            boolean adjoining = spot.edge(side, from) == other.edge(side.getOpposite(), from);
            return adjoining && Math.abs(other.heightAbove(spot)) <= WHOLE_STEP ? side.getOpposite() : null;
        }
        // How far the end of this line is from the other surface, and the end of the other from this surface.
        int beyond = (other.middle(side.getAxis(), from) - spot.edge(side, from)) * side.getAxisDirection().getStep();
        if (other.on() == side) {
            int raised = (spot.middle(off.getAxis(), from) - other.edge(surface, from)) * off.getAxisDirection().getStep();
            return Math.abs(beyond) <= THIN && Math.abs(raised) <= THIN ? surface : null;
        }
        int above = (spot.middle(off.getAxis(), from) - other.edge(off, from)) * off.getAxisDirection().getStep();
        // On top of a block a line may lie on a slab, and the line up that block runs on to it.
        int most = off == Direction.UP && other.isAtBorder(off) ? STEP : THIN;
        int mostBeyond = side == Direction.UP && spot.isAtBorder(side) ? STEP : THIN;
        return above >= 0 && above <= most && beyond >= 0 && beyond <= mostBeyond ? off : null;
    }

    /**
     * The place where two spots that meet would have to pass over an edge, or null where they don't. A solid block
     * there parts them, as it parts the game's dust.
     */
    static BlockPos passing(Spot spot, Direction side, Spot other) {
        if (other.on() == spot.on()) {
            int rise = other.heightAbove(spot);
            Spot lower = rise > 0 ? spot : other;
            return Math.abs(rise) <= STEP ? null : lower.pos().relative(spot.on().getOpposite());
        }
        return other.on() == side.getOpposite() ? spot.pos().relative(side) : null;
    }

    /** Whether two spots that meet are only joined where the world lets lines join over the edge of a whole block. */
    static boolean isOverEdge(Spot spot, Spot other) {
        return other.on() == spot.on() && Math.abs(other.heightAbove(spot)) > STEP && !(spot.isWhole() && other.isWhole());
    }

    /** Whether what could part two spots that meet lets them be joined. */
    static boolean isOpen(View view, BlockPos passing, boolean overEdge) {
        return (!overEdge || view.flows()) && (passing == null || !view.block(passing).isRedstoneConductor(EmptyBlockGetter.INSTANCE, passing));
    }

    /** The side of another spot that is joined to the given side of this one, or null. */
    private static Direction joined(View view, Spot spot, Direction side, Spot other) {
        Direction at = meets(spot, side, other);
        return at != null && isOpen(view, passing(spot, side, other), isOverEdge(spot, other)) ? at : null;
    }

    /** The spaces in which something can lie that is joined on one side, apart from the one straight on. */
    private static List<BlockPos> overTheEdge(Spot spot, Direction side) {
        BlockPos next = spot.isAtBorder(side) ? spot.pos().relative(side) : spot.pos();
        return List.of(next.relative(spot.on()), next.relative(spot.on().getOpposite()));
    }

    /** All spaces in which something can lie that is joined on one side. */
    static List<BlockPos> reach(Spot spot, Direction side) {
        List<BlockPos> reach = new ArrayList<>(4);
        reach.add(spot.pos());
        if (spot.isAtBorder(side)) {
            reach.add(spot.pos().relative(side));
        }
        reach.addAll(overTheEdge(spot, side));
        return reach;
    }

    /** How far a line climbs or drops to something it is joined to, by which joined pieces are sorted. */
    static int climbTo(Spot spot, Joint joint) {
        return joint.spot().on() == spot.on() ? Math.abs(joint.spot().heightAbove(spot)) : 0;
    }

    /**
     * The pieces a spot is joined to on one side, the nearest in height first. They lie further on along the same
     * surface, at most half a block higher or lower, or where the surface ends against a wall or at an edge, on the
     * next surface.
     */
    public static List<Joint> joints(View view, Spot spot, Direction side) {
        MiniNet net = view.net();
        if (net != null) {
            return net.joints(view, spot, side);
        }
        List<Joint> joints = new ArrayList<>(2);
        for (BlockPos pos : reach(spot, side)) {
            collect(view, spot, side, pos, joints);
        }
        if (joints.size() > 1) {
            joints.sort(Comparator.comparingInt(joint -> climbTo(spot, joint)));
        }
        return joints;
    }

    private static void collect(View view, Spot spot, Direction side, BlockPos pos, List<Joint> joints) {
        Cell cell = view.cell(pos);
        if (cell == null) {
            return;
        }
        for (Piece piece : cell.parts()) {
            collect(view, spot, side, pos, piece, joints);
        }
        // A piece that is being mined is the block in the world for that long.
        collect(view, spot, side, pos, cell.host(view.block(pos)), joints);
    }

    private static void collect(View view, Spot spot, Direction side, BlockPos pos, Piece piece, List<Joint> joints) {
        if (!Mini.isWire(piece) && !Mini.isDiode(piece)) {
            return;
        }
        Spot other = Spot.of(pos, piece);
        Direction at = joined(view, spot, side, other);
        if (at != null) {
            joints.add(new Joint(other, at));
        }
    }

    /** The spots of {@link #joints}. */
    public static List<Spot> beside(View view, Spot spot, Direction side) {
        return joints(view, spot, side).stream().map(Joint::spot).toList();
    }

    /**
     * The game's own dust that a line is joined to over an edge: on top of the block its wall belongs to, or a block
     * higher or lower. Dust straight on is beside the line's space and meets it there.
     */
    static List<Spot> dustOverTheEdge(View view, Spot spot, Direction side) {
        List<Spot> dust = List.of();
        if (!spot.isAtBorder(side)) {
            return dust;
        }
        for (BlockPos pos : overTheEdge(spot, side)) {
            Spot lying = dustAt(view, pos);
            if (lying != null && joined(view, spot, side, lying) != null) {
                dust = new ArrayList<>(dust);
                dust.add(lying);
            }
        }
        return dust;
    }

    private static Spot dustAt(View view, BlockPos pos) {
        BlockState state = view.block(pos);
        if (!Sharing.mustBeHost(state)) {
            return null;
        }
        Cell cell = view.cell(pos);
        Piece dust = cell == null ? new Piece(state, 0, 0, 0) : cell.host(state);
        return Mini.is(dust) ? null : Spot.of(pos, dust);
    }

    /** What the lines over the edges around the game's own dust give it: one less than they have. */
    static int intoDust(View view, BlockPos pos) {
        Spot dust = dustAt(view, pos);
        int power = 0;
        if (dust != null) {
            for (Direction side : dust.sides()) {
                for (BlockPos over : overTheEdge(dust, side)) {
                    power = Math.max(power, fromLines(view, dust, side, over) - 1);
                }
            }
        }
        return power;
    }

    private static int fromLines(View view, Spot dust, Direction side, BlockPos pos) {
        int power = 0;
        for (Joint joint : linesOverTheEdge(view, dust, side, pos)) {
            power = Math.max(power, Mini.power(at(view, joint.spot())));
        }
        return power;
    }

    private static List<Joint> linesOverTheEdge(View view, Spot dust, Direction side, BlockPos pos) {
        if (view.cell(pos) == null) {
            return List.of();
        }
        List<Joint> joints = new ArrayList<>(1);
        collect(view, dust, side, pos, joints);
        joints.removeIf(joint -> !Mini.isWire(at(view, joint.spot())));
        return joints;
    }

    /** How the game's own dust is joined on one side to a line over an edge, which the game doesn't know of. */
    public static RedstoneSide sideOfDust(View view, BlockPos pos, Direction side) {
        Spot dust = dustAt(view, pos);
        if (dust == null) {
            return RedstoneSide.NONE;
        }
        for (BlockPos over : overTheEdge(dust, side)) {
            if (!linesOverTheEdge(view, dust, side, over).isEmpty()) {
                BlockPos beside = pos.relative(side);
                boolean climbs = over.getY() > pos.getY()
                        && view.block(beside).isFaceSturdy(EmptyBlockGetter.INSTANCE, beside, side.getOpposite());
                return climbs ? RedstoneSide.UP : RedstoneSide.SIDE;
            }
        }
        return RedstoneSide.NONE;
    }

    /**
     * The sides a line is joined on: to another line, to a small repeater or comparator that faces along it, to dust
     * over an edge or, at the edge of its space, to whatever full-size dust would join there.
     */
    public static Set<Direction> links(View view, Spot spot) {
        Set<Direction> links = EnumSet.noneOf(Direction.class);
        for (Direction side : spot.sides()) {
            List<Joint> joints = joints(view, spot, side);
            if (!joints.isEmpty()) {
                // A repeater only takes a line that runs along it.
                if (joints.stream().anyMatch(joint -> isAlong(at(view, joint.spot()), joint.at()))) {
                    links.add(side);
                }
            } else if (!dustOverTheEdge(view, spot, side).isEmpty() || view.mayHaveObserversNear(spot.pos()) && MiniObservers.joins(view, spot, side)
                    || spot.isAtBorder(side) && joinsBlock(view, spot, side)) {
                links.add(side);
            }
        }
        return links;
    }

    private static boolean isAlong(Piece piece, Direction at) {
        return !Mini.isRepeater(piece) || Mini.output(piece).getAxis() == at.getAxis();
    }

    private static boolean joinsBlock(View view, Spot spot, Direction side) {
        BlockPos pos = spot.pos().relative(side);
        BlockState beside = view.block(pos);
        // Dust in the next space lies on its floor, which a line on a wall doesn't touch.
        boolean outOfReach = Mini.isPort(beside) || spot.on() != Direction.DOWN && Sharing.mustBeHost(beside);
        return !outOfReach && beside.shouldRedstoneWireConnectTo(EmptyBlockGetter.INSTANCE, pos, side);
    }

    /** Whether the game's own dust beside a space is joined to what lies in it. */
    static boolean takesDust(View view, BlockPos pos, Direction side) {
        Cell cell = view.cell(pos);
        return cell == null || cell.parts().stream().anyMatch(piece -> takesDust(piece, side));
    }

    private static boolean takesDust(Piece piece, Direction side) {
        if (Mini.isObserver(piece)) {
            return Mini.output(piece) == side.getOpposite();
        }
        return Mini.is(piece) && (piece.heldFrom() == Direction.DOWN || Mini.isDiode(piece) && Mini.output(piece).getAxis() == side.getAxis());
    }

    /**
     * True when the line runs towards that side, so it powers what lies beyond: a line on its own is a cross, a line
     * joined on one side runs straight on, a corner or a T only goes where it is joined.
     */
    public static boolean pointsAt(Set<Direction> links, Direction side) {
        return links.contains(side) || links.isEmpty() || links.size() == 1 && links.contains(side.getOpposite());
    }

    /**
     * How far a line has to climb on each side to reach what it joins there, in sixteenths. The lower of two pieces
     * draws the riser between them, so only sides with something higher are named.
     */
    public static Map<Direction, Integer> climbs(View view, Spot spot) {
        Map<Direction, Integer> climbs = new EnumMap<>(Direction.class);
        for (Direction side : spot.sides()) {
            List<Joint> joints = joints(view, spot, side);
            // A line on the wall there already shows the way up.
            boolean onWall = joints.stream().anyMatch(joint -> joint.spot().on() == side);
            for (Joint joined : joints) {
                climb(climbs, side, spot, joined.spot(), onWall);
            }
            for (Spot dust : dustOverTheEdge(view, spot, side)) {
                climb(climbs, side, spot, dust, onWall);
            }
        }
        return climbs;
    }

    /** The sides on which a small line, off the middle of its space, meets full-size dust, which runs in the middle. */
    public static Set<Direction> meetsMiddle(View view, Spot spot) {
        Set<Direction> sides = EnumSet.noneOf(Direction.class);
        for (Direction side : spot.sides()) {
            if (!spot.isAtBorder(side)) {
                continue;
            }
            List<Spot> joined = new ArrayList<>(beside(view, spot, side));
            joined.addAll(dustOverTheEdge(view, spot, side));
            Spot straightOn = spot.on() == Direction.DOWN ? dustAt(view, spot.pos().relative(side)) : null;
            if (straightOn != null) {
                joined.add(straightOn);
            }
            if (joined.stream().anyMatch(other -> other.isWhole() && (other.on() != spot.on() || other.heightAbove(spot) == 0))) {
                sides.add(side);
            }
        }
        return sides;
    }

    private static void climb(Map<Direction, Integer> climbs, Direction side, Spot spot, Spot other, boolean onWall) {
        int rise = other.on() == spot.on() ? other.heightAbove(spot) : 0;
        if (rise > 0 && !(onWall && rise > STEP)) {
            climbs.merge(side, rise, Math::max);
        }
    }

    /**
     * How far a line up a wall has to run on past the top of it, in sixteenths, to reach a line or dust that lies on
     * a slab up there.
     */
    public static int gapAbove(View view, Spot spot) {
        if (spot.on().getAxis().isVertical()) {
            return 0;
        }
        int gap = 0;
        List<Spot> above = new ArrayList<>(beside(view, spot, Direction.UP));
        above.addAll(dustOverTheEdge(view, spot, Direction.UP));
        for (Spot other : above) {
            if (other.on() == Direction.DOWN) {
                gap = Math.max(gap, other.middle(Direction.Axis.Y, spot.pos()) - spot.edge(Direction.UP, spot.pos()));
            }
        }
        return gap;
    }

    /** The line's block state with its arms set as it is drawn, as if its surface were the floor. */
    public static BlockState drawn(View view, BlockPos pos, Piece wire) {
        Spot spot = Spot.of(pos, wire);
        Set<Direction> links = links(view, spot);
        BlockState state = wire.state();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            EnumProperty<RedstoneSide> arm = RedstoneWireBlock.PROPERTY_BY_DIRECTION.get(side);
            state = state.setValue(arm, pointsAt(links, Faces.toWorld(spot.on(), side)) ? RedstoneSide.SIDE : RedstoneSide.NONE);
        }
        return state;
    }

    /**
     * The power the small pieces of a space give out of one side of it. Lines power what they run towards and the
     * block they lie on; a repeater or comparator powers what is in front of it.
     *
     * @param lines whether lines count
     * @param wallLines whether lines on walls count, which the game's own dust beside the space doesn't touch
     */
    public static int emitted(View view, BlockPos pos, Direction side, boolean lines, boolean wallLines) {
        Cell cell = view.cell(pos);
        if (cell == null) {
            return 0;
        }
        int power = 0;
        for (Piece piece : cell.parts()) {
            if (Mini.isWire(piece)) {
                if (!lines || Mini.power(piece) <= power || !wallLines && piece.heldFrom() != Direction.DOWN) {
                    continue;
                }
                Spot spot = Spot.of(pos, piece);
                boolean gives = side == spot.on() ? piece.isHeldByNeighbour()
                        : spot.isAtBorder(side) && pointsAt(links(view, spot), side);
                if (gives) {
                    power = Mini.power(piece);
                }
            } else if (Mini.isDiode(piece) && Mini.output(piece) == side && Spot.of(pos, piece).isAtBorder(side)) {
                power = Math.max(power, Mini.outputPower(piece));
            } else if (Mini.isObserver(piece) && Mini.output(piece) == side && MiniObservers.givesOutOfSpace(piece)) {
                power = Math.max(power, Mini.outputPower(piece));
            }
        }
        return power;
    }

    public static int emitted(View view, BlockPos pos, Direction side, boolean lines) {
        return emitted(view, pos, side, lines, lines);
    }
}

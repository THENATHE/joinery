package com.thenathe.joinery.cells;

import com.thenathe.joinery.cells.MiniLinks.View;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * The lines, repeaters and comparators of a level that lie in shared spaces, each as a node that remembers which others it
 * is joined to. Alternate Current by Space Walker (MIT) links the game's dust in the same way while it works on a
 * network. Here the nodes are kept from one change to the next, because joining small pieces takes far more comparing.
 *
 * <p>What is remembered follows from the pieces alone. {@link CellStore} is the only place where those are kept, and
 * it tells this class of every space that gets other pieces; the spaces around it then forget what they were joined
 * to. A connection that also depends on a block or on a world rule carries that as a condition, which is looked at
 * each time, so nothing here goes by a block that has changed since.
 *
 * <p>Only the server's thread uses this. Anything else that asks what lines are joined to works it out for itself.
 */
final class MiniNet {
    private final CellStore cells;
    private final Long2ObjectMap<Space> spaces = new Long2ObjectOpenHashMap<>();

    MiniNet(CellStore cells) {
        this.cells = cells;
    }

    /** The nodes of one shared space. The cell is a newer one whenever a strength or a switch in it changes. */
    private static final class Space {
        Cell cell;
        final List<Node> nodes = new ArrayList<>();

        Space(BlockPos pos, Cell cell) {
            this.cell = cell;
            for (int index = 0; index < cell.parts().size(); index++) {
                Piece piece = cell.parts().get(index);
                if (Mini.isWire(piece) || Mini.isDiode(piece)) {
                    nodes.add(new Node(Spot.of(pos, piece), this, index, Mini.isWire(piece)));
                }
            }
            if (cell.hasHostInQuarter()) {
                nodes.add(new Node(cell.hostSpot(pos), this, Node.HOST, false));
            }
        }
    }

    /**
     * A joined piece and how.
     *
     * @param passing where a solid block would part the two, or null when none can
     * @param overEdge whether they are only joined where the world lets lines join over the edge of a whole block
     */
    record Link(Node node, Joint joint, BlockPos passing, boolean overEdge) {
        private boolean isSure() {
            return passing == null && !overEdge && node.index != Node.HOST;
        }

        private boolean holds(View view) {
            return (node.index != Node.HOST || node.isWire(view) || node.isDiode(view)) && MiniLinks.isOpen(view, passing, overEdge);
        }
    }

    /** The connections of a node on one side, the nearest in height first. */
    private static final class Links {
        final List<Link> all;
        /** The same as the rest of the mod asks for them, or null when some of them depend on more than the pieces. */
        final List<Joint> sure;

        Links(List<Link> all) {
            this.all = List.copyOf(all);
            this.sure = all.stream().allMatch(Link::isSure) ? all.stream().map(Link::joint).toList() : null;
        }
    }

    /** One line, repeater or comparator. */
    static final class Node {
        /** In place of an index: the block in the world, which a piece is while it is being mined. */
        private static final int HOST = -1;

        final Spot spot;
        private final Space space;
        private final int index;
        /** For a part of its cell: whether that is a line. What the block in the world is, is looked at each time. */
        private final boolean wire;
        private final Links[] links = new Links[Direction.values().length];
        /** The lines among all connections, or null when that isn't known or depends on more than the pieces. */
        private List<Node> lines;

        private Node(Spot spot, Space space, int index, boolean wire) {
            this.spot = spot;
            this.space = space;
            this.index = index;
            this.wire = wire;
        }

        BlockPos pos() {
            return spot.pos();
        }

        /** The place of the piece among the parts of its cell, or less than zero when it is the block in the world. */
        int index() {
            return index;
        }

        Piece piece(View view) {
            return index == HOST ? space.cell.host(view.block(pos())) : space.cell.parts().get(index);
        }

        boolean isWire(View view) {
            return index == HOST ? Mini.isWire(piece(view)) : wire;
        }

        boolean isDiode(View view) {
            return index == HOST ? Mini.isDiode(piece(view)) : !wire;
        }

        private void forget() {
            Arrays.fill(links, null);
            lines = null;
        }
    }

    private Space space(BlockPos pos) {
        long key = pos.asLong();
        Space space = spaces.get(key);
        if (space == null) {
            Cell cell = cells.get(key);
            if (cell == null) {
                return null;
            }
            space = new Space(pos, cell);
            if (!space.nodes.isEmpty()) {
                spaces.put(key, space);
            }
        }
        return space;
    }

    /** The lines that are pieces of a space, in their order in it. */
    List<Node> linesIn(View view, BlockPos pos) {
        Space space = space(pos);
        List<Node> lines = new ArrayList<>();
        if (space != null) {
            for (Node node : space.nodes) {
                if (node.index != Node.HOST && node.isWire(view)) {
                    lines.add(node);
                }
            }
        }
        return lines;
    }

    /** The line, repeater or comparator at a spot, or null when there is none among the parts of the space. */
    Piece pieceAt(Spot spot) {
        Node node = find(spot);
        return node == null || node.index == Node.HOST ? null : node.space.cell.parts().get(node.index);
    }

    /** The node at a spot. Where nothing lies, one that isn't remembered, for what a piece there would be joined to. */
    Node at(Spot spot) {
        Node node = find(spot);
        return node == null ? new Node(spot, null, Node.HOST, false) : node;
    }

    private Node find(Spot spot) {
        Space space = space(spot.pos());
        if (space != null) {
            for (Node node : space.nodes) {
                if (node.spot.equals(spot)) {
                    return node;
                }
            }
        }
        return null;
    }

    /** What {@link MiniLinks#joints} answers. */
    List<Joint> joints(View view, Spot spot, Direction side) {
        Links links = links(at(spot), side);
        if (links.sure != null) {
            return links.sure;
        }
        List<Joint> joints = new ArrayList<>(links.all.size());
        for (Link link : links.all) {
            if (link.holds(view)) {
                joints.add(link.joint);
            }
        }
        return joints;
    }

    /** The lines a line is joined to on all its sides. */
    List<Node> linesBeside(View view, Node line) {
        if (line.lines != null) {
            return line.lines;
        }
        List<Node> lines = new ArrayList<>(4);
        boolean sure = true;
        for (Direction side : line.spot.sides()) {
            Links links = links(line, side);
            sure &= links.sure != null;
            for (Link link : links.all) {
                if (link.node.isWire(view) && (links.sure != null || link.holds(view))) {
                    lines.add(link.node);
                }
            }
        }
        if (sure) {
            line.lines = lines;
        }
        return lines;
    }

    /** The repeaters and comparators that give their signal to a line from one side: the strongest of them. */
    int fromDiodes(View view, Node line, Direction side) {
        int power = 0;
        for (Link link : links(line, side).all) {
            if (link.node.isDiode(view) && link.holds(view)) {
                Piece diode = link.node.piece(view);
                if (Mini.output(diode) == link.joint.at()) {
                    power = Math.max(power, Mini.outputPower(diode));
                }
            }
        }
        return power;
    }

    private Links links(Node node, Direction side) {
        Links known = node.links[side.ordinal()];
        if (known == null) {
            List<Link> found = new ArrayList<>(2);
            for (BlockPos pos : MiniLinks.reach(node.spot, side)) {
                Space space = space(pos);
                for (Node other : space == null ? List.<Node>of() : space.nodes) {
                    Link link = link(node.spot, side, other);
                    if (link != null) {
                        found.add(link);
                    }
                }
            }
            if (found.size() > 1) {
                found.sort(Comparator.comparingInt(link -> MiniLinks.climbTo(node.spot, link.joint)));
            }
            known = new Links(found);
            node.links[side.ordinal()] = known;
        }
        return known;
    }

    private static Link link(Spot spot, Direction side, Node other) {
        Direction at = MiniLinks.meets(spot, side, other.spot);
        if (at == null) {
            return null;
        }
        return new Link(other, new Joint(other.spot, at), MiniLinks.passing(spot, side, other.spot), MiniLinks.isOverEdge(spot, other.spot));
    }

    /** A space has other pieces than before, or none any more. */
    void changed(long pos) {
        if (spaces.isEmpty()) {
            return;
        }
        spaces.remove(pos);
        // A piece is joined at most over one edge, so the corners of the cube around it are out of reach.
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    Space space = Math.abs(x) + Math.abs(y) + Math.abs(z) == 3 ? null : spaces.get(BlockPos.offset(pos, x, y, z));
                    if (space != null) {
                        space.nodes.forEach(Node::forget);
                    }
                }
            }
        }
    }

    /** The pieces of a space are the same, but a strength or a switch isn't. */
    void switched(long pos, Cell cell) {
        Space space = spaces.get(pos);
        if (space != null) {
            space.cell = cell;
        }
    }
}

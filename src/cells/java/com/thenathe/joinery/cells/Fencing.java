package com.thenathe.joinery.cells;

import com.thenathe.joinery.cells.Posts.Post;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * How the fences, panes and walls of one space stand with what is around them: their rails, and what has to change about
 * the posts themselves. Worked out anew from the world, for shapes on both sides and for drawing alike.
 *
 * @param middle the look of a fence in the middle of the space, or null when there is none. Where it is joined to a post
 *         by a rail at an angle, that rail takes the place of the arm the game would draw.
 * @param hidden the walls that run straight on, of which only the rails show
 */
public record Fencing(BlockState middle, Set<Piece> hidden, List<Rail> rails) {
    public static final Fencing NONE = new Fencing(null, Set.of(), List.of());

    public static Fencing of(MiniLinks.View view, BlockPos pos) {
        List<Post> own = Posts.standingIn(view, pos);
        List<Post> near = own.isEmpty() ? own : Posts.near(view, pos);
        if (near.stream().allMatch(Post::isInMiddle)) {
            return NONE;
        }
        BlockState middle = null;
        Set<Piece> hidden = new HashSet<>();
        List<Rail> rails = new ArrayList<>();
        for (Post post : own) {
            List<Post> joined = near.stream().filter(other -> Posts.areJoined(post, other, near)).toList();
            if (post.isInMiddle()) {
                middle = addMiddle(view, post, joined, near, rails);
            } else {
                addQuarter(view, post, joined, near, rails, hidden);
            }
        }
        return new Fencing(middle, hidden, rails);
    }

    /** An ordinary fence keeps its arms, but for those that would miss the post they are held out to. */
    private static BlockState addMiddle(MiniLinks.View view, Post post, List<Post> joined, List<Post> near, List<Rail> rails) {
        BlockState look = post.piece().state();
        for (Post other : joined) {
            if (other.isInMiddle() || Posts.isInRow(other, post, near)) {
                continue;
            }
            rails.add(rail(view, post, other));
            Direction side = post.sideOf(other);
            look = Posts.withPost(side == null ? look : Posts.withoutArm(look, side));
        }
        return look;
    }

    private static void addQuarter(MiniLinks.View view, Post post, List<Post> joined, List<Post> near, List<Rail> rails, Set<Piece> hidden) {
        List<Rail> own = new ArrayList<>();
        for (Post other : joined) {
            if (!Posts.isInRow(post, other, near)) {
                own.add(rail(view, post, other));
                continue;
            }
            // The arm of the fence in the next space runs on to the rail between the two posts of the row.
            Direction side = post.sideOf(other);
            Rail carried = new Rail(new Piece(other.piece().state(), 0, 0, 0), 16 * side.getStepX(), 16 * side.getStepZ(),
                    Math.abs(Posts.towards(post.piece(), side)), Posts.isArmTall(other.piece().state(), side.getOpposite()));
            if (!rails.contains(carried)) {
                rails.add(carried);
            }
        }
        rails.addAll(own);
        if (Posts.isWall(post.piece().state()) && runsStraightOn(own) && (!Posts.isCovered(view, post) || own.stream().allMatch(Rail::tall))) {
            hidden.add(post.piece());
        }
    }

    private static boolean runsStraightOn(List<Rail> rails) {
        return rails.size() == 2 && rails.stream().noneMatch(Rail::isDiagonal) && rails.get(0).side() == rails.get(1).side().getOpposite();
    }

    private static Rail rail(MiniLinks.View view, Post from, Post to) {
        boolean tall = Posts.isWall(from.piece().state()) && Posts.isCovered(view, from) && Posts.isCovered(view, to);
        return new Rail(from.piece(), to.x() - from.x(), to.z() - from.z(), 0, tall);
    }

    /** A piece of the space as it shows, or null for a wall that is all rail. */
    public Piece shown(Piece piece) {
        if (hidden.contains(piece)) {
            return null;
        }
        boolean changed = middle != null && middle != piece.state() && Posts.isInMiddle(piece);
        return changed ? piece.withState(middle) : piece;
    }

    /**
     * The rails of the space as a shape, so they can be aimed at and block the way like the arms of an ordinary fence.
     * Only what lies inside the space is part of it; the next space has the rest.
     */
    public VoxelShape shape(boolean collision) {
        VoxelShape shape = Shapes.empty();
        for (Rail rail : rails) {
            shape = Shapes.or(shape, rail.shape(collision, 1));
        }
        return shape;
    }

    /** The outline of one piece: its own, or its halves of the rails where it is a wall without its post. */
    public VoxelShape outline(Piece piece) {
        Piece shown = shown(piece);
        if (shown != null) {
            return shown.outline();
        }
        VoxelShape halves = Shapes.empty();
        for (Rail rail : rails) {
            if (rail.from().equals(piece)) {
                halves = Shapes.or(halves, rail.shape(false, 0.5));
            }
        }
        return halves;
    }

    /**
     * The shape of an ordinary fence, pane or wall that has a space to itself, with its rails to posts beside it. Null
     * where there are none around it, and its shape is the one the game gives it.
     *
     * <p>Every fence in the world asks this whenever something might bump into it, so the last answer for a place is
     * kept for as long as no block has changed anywhere.
     */
    public static VoxelShape beside(BlockGetter level, BlockPos pos, BlockState state, boolean collision) {
        if (!Posts.hasArms(state) || !(level instanceof CellLevel cells)) {
            return null;
        }
        CellStore store = cells.joinery$cells();
        int changes = CellStore.changes();
        long place = pos.asLong();
        CellStore.Fence known = store.fence(place);
        if (known == null || known.place() != place || known.state() != state || known.changes() != changes) {
            known = new CellStore.Fence(place, state, changes, store.mayHavePostsNear(pos) ? railed(store, level, pos, state, changes) : null);
            store.keep(known);
        }
        Railed railed = known.railed();
        if (railed == null) {
            return null;
        }
        return collision ? railed.collision() : railed.outline();
    }

    private static Railed railed(CellStore store, BlockGetter level, BlockPos pos, BlockState state, int changes) {
        MiniLinks.View view = MiniLinks.View.near(level);
        Railed railed = store.besidePosts(pos);
        if (railed == null || !railed.isCurrent(view, pos, state, changes)) {
            railed = Railed.of(view, pos, state, List.of(new Piece(state, 0, 0, 0)));
            store.keepBesidePosts(pos, railed);
        }
        return railed;
    }
}

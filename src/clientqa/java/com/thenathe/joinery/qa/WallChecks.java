package com.thenathe.joinery.qa;

import com.mojang.blaze3d.platform.InputConstants;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.config.ServerSettings;
import com.thenathe.joinery.config.SettingsNetworking;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;

/** Pieces that share the walls and ceiling of a space. The scenario "walls" runs only these. */
final class WallChecks {
    /** The row of spaces in front of the wall; the wall itself is one further on. */
    private static final int ROW = -37;

    private final JoineryQa qa;

    WallChecks(JoineryQa qa) {
        this.qa = qa;
    }

    void run() {
        pieces();
        smallWallDust();
        fullSizeWallDust();
        repeatersOnWalls();
        withoutTheRule();
        overWholeBlocks();
        slabTower();
        smallObservers();
        flowing(false);
        qa.smallPlacing(false);
    }

    private static BlockPos space(int x) {
        return new BlockPos(x, -60, ROW);
    }

    private void standBefore(int x) {
        qa.stand(x + 0.5, -60, ROW - 1.8, 0, 10);
    }

    /** Puts an item on the wall behind a space, at a point of the wall seen from the front. */
    private void hang(String item, int x, double across, double up) {
        qa.placeOn(item, x + across, -60 + up, ROW + 1);
    }

    private void emptyHand() {
        qa.command("item replace entity @a weapon.mainhand with air");
        qa.context.waitTicks(3);
    }

    private List<String> offsets(BlockPos pos) {
        return qa.piecesAt(pos).stream().map(piece -> piece.dx() + " " + piece.dy() + " " + piece.dz()).sorted().toList();
    }

    private void pieces() {
        // The place has to be loaded before anything is built there.
        standBefore(0);
        qa.context.waitTicks(20);
        qa.command("fill -2 -61 -44 30 -61 -35 stone");
        qa.command("fill -2 -60 -36 30 -57 -36 stone");
        qa.smallPlacing(true);

        // Four torches on one wall, one to a quarter.
        standBefore(0);
        qa.give("minecraft:torch", 8);
        qa.context.getInput().holdKey(InputConstants.KEY_LALT);
        qa.look(0.25, -59.25, ROW + 1);
        qa.context.waitTicks(3);
        qa.picture("wall-ghost");
        for (double[] at : new double[][] {{0.25, 0.75}, {0.75, 0.75}, {0.25, 0.25}, {0.75, 0.25}}) {
            qa.click(at[0], -60 + at[1], ROW + 1);
        }
        qa.context.getInput().releaseKey(InputConstants.KEY_LALT);
        qa.check("four torches share one wall", offsets(space(0)).equals(List.of("-4 -3 0", "-4 3 0", "4 -3 0", "4 3 0"))
                && qa.piecesAt(space(0)).stream().allMatch(piece -> piece.state().is(Blocks.WALL_TORCH)), qa.piecesAt(space(0)));
        qa.check("and give their light", qa.game.getServer().computeOnServer(server ->
                server.overworld().getBrightness(LightLayer.BLOCK, space(0))) == 14, "");
        qa.context.waitTicks(20);
        qa.picture("wall-torches");
        qa.look(0.75, -59.7, ROW + 0.9);
        qa.context.waitTicks(3);
        qa.picture("wall-piece-outline");
        qa.context.getInput().pressKey(options -> options.keyAttack);
        qa.context.waitTicks(6);
        qa.check("mining takes one of them", offsets(space(0)).equals(List.of("-4 -3 0", "-4 3 0", "4 3 0")), qa.piecesAt(space(0)));

        // One that was hung the ordinary way is in the middle, and makes room.
        standBefore(3);
        qa.give("minecraft:stone_button", 4);
        qa.click(3.5, -59.5, ROW + 1);
        hang("minecraft:lever", 3, 0.25, 0.75);
        qa.check("a button in the middle of a wall steps aside for a lever", qa.piecesAt(space(3)).size() == 2
                && qa.piecesAt(space(3)).stream().allMatch(piece -> piece.dx() != 0 && piece.dy() != 0 && piece.dz() == 0), qa.piecesAt(space(3)));
        emptyHand();
        qa.command("setblock 3 -60 -35 redstone_lamp");
        qa.click(3.25, -59.25, ROW + 0.8);
        qa.check("the lever is used where it hangs", qa.blockAt(new BlockPos(3, -60, -35)).contains("lit=true"), qa.piecesAt(space(3)));
        qa.command("setblock 3 -60 -36 air");
        qa.context.waitTicks(4);
        qa.check("both drop when their wall goes", qa.blockAt(space(3)).contains("air") && qa.piecesAt(space(3)).size() == 1, qa.piecesAt(space(3)));

        // Things on the floor, on two walls and under the ceiling of one space.
        qa.command("fill 7 -60 -37 7 -59 -37 stone");
        qa.command("setblock 6 -58 -37 stone");
        standBefore(6);
        qa.placeOn("minecraft:lantern", 6.25, -60, ROW + 0.25);
        hang("minecraft:ladder", 6, 0.3, 0.6);
        qa.placeOn("minecraft:end_rod", 7, -59.25, ROW + 0.25);
        qa.placeOn("minecraft:soul_torch", 7, -59.75, ROW + 0.3);
        String shared = qa.piecesAt(space(6)).toString();
        qa.check("the floor and two walls of one space are shared at once", qa.piecesAt(space(6)).size() == 4
                && shared.contains("ladder") && shared.contains("lantern") && shared.contains("end_rod"), shared);
        qa.placeOn("minecraft:lantern", 6.75, -58, ROW + 0.25);
        qa.placeOn("minecraft:stone_button", 6.25, -58, ROW + 0.25);
        String under = qa.piecesAt(space(6).above()).toString();
        qa.check("a ceiling is shared", qa.piecesAt(space(6).above()).size() == 2 && under.contains("hanging=true")
                && under.contains("face=ceiling"), under);
        qa.look(6.5, -59.6, ROW + 0.5);
        qa.picture("wall-mixed");

        // The ladder is not the block in the world, and is climbed all the same.
        qa.command("fill 9 -60 -36 9 -56 -36 stone");
        for (int up = 0; up < 3; up++) {
            qa.command("setblock 9 %d -37 ladder[facing=north]".formatted(-60 + up));
        }
        standBefore(9);
        qa.placeOn("minecraft:lantern", 9.25, -60, ROW + 0.25);
        qa.command("tp @a 9.6 -60 -36.55 0 0");
        qa.context.waitTicks(3);
        qa.context.getInput().holdKey(options -> options.keyUp);
        qa.context.waitTicks(20);
        double height = qa.context.computeOnClient(client -> client.player.getY());
        qa.context.getInput().releaseKey(options -> options.keyUp);
        qa.check("a ladder beside a lantern is climbed", height > -59.2, height + " " + qa.piecesAt(space(9)));

        // On the inner side of a vertical slab, and gone with it.
        qa.command("setblock 12 -60 -37 joinery:vertical_slab/minecraft/oak_slab[facing=south]");
        qa.context.waitTicks(3);
        standBefore(12);
        String slab = qa.blockAt(space(12));
        qa.placeOn("minecraft:torch", 12.25, -59.25, ROW + 0.5);
        List<Piece> onSlab = qa.piecesAt(space(12));
        qa.check("a torch hangs on a vertical slab in its space", onSlab.size() == 2
                && onSlab.stream().anyMatch(piece -> piece.state().is(Blocks.WALL_TORCH) && piece.dz() == -8), slab + onSlab);
        qa.command("setblock 12 -60 -36 air");
        qa.context.waitTicks(4);
        qa.check("and stays when the block behind the slab goes", qa.piecesAt(space(12)).size() == 2, qa.piecesAt(space(12)));
        qa.picture("wall-on-slab");
        qa.give("minecraft:diamond_axe", 1);
        qa.look(12.75, -59.7, ROW + 0.5);
        qa.context.getInput().holdKey(options -> options.keyAttack);
        qa.context.waitTicks(20);
        qa.context.getInput().releaseKey(options -> options.keyAttack);
        qa.context.waitTicks(4);
        qa.check("and drops with the slab", qa.piecesAt(space(12)).size() == 1 && qa.blockAt(space(12)).contains("air"), qa.piecesAt(space(12)));
        qa.command("kill @e[type=item]");
    }

    private void source(int x, int y, int z) {
        qa.command("setblock %d %d %d redstone_block".formatted(x, y, z));
        qa.context.waitTicks(4);
    }

    private boolean lampAt(int x, int y, int z) {
        return qa.blockAt(new BlockPos(x, y, z)).contains("lit=true");
    }

    private void rule(Consumer<ServerSettings> change) {
        qa.game.getServer().runOnServer(server -> change.accept(ServerSettings.get()));
        qa.context.runOnClient(client -> {
            if (ServerSettings.received() != null) {
                change.accept(ServerSettings.received());
            }
        });
    }

    /** From the floor up a wall and over its top, a quarter of a block at a time. */
    private void smallWallDust() {
        BlockPos top = new BlockPos(16, -59, ROW + 1);
        qa.command("fill 15 -59 -36 24 -57 -36 air");
        qa.command("setblock 16 -59 -35 redstone_lamp");
        qa.command("setblock 16 -60 -35 stone");
        qa.stand(17.5, -60, ROW - 1.8, 0, 10);
        qa.placeOn("minecraft:redstone", 16.25, -60, ROW + 0.25);
        qa.placeOn("minecraft:redstone", 16.25, -60, ROW + 0.75);
        hang("minecraft:redstone", 16, 0.25, 0.25);
        qa.give("minecraft:redstone", 4);
        qa.context.getInput().holdKey(InputConstants.KEY_LALT);
        qa.look(16.25, -59.25, ROW + 1);
        qa.context.waitTicks(3);
        qa.picture("wall-dust-ghost");
        qa.context.getInput().releaseKey(InputConstants.KEY_LALT);
        hang("minecraft:redstone", 16, 0.25, 0.75);
        qa.placeOn("minecraft:redstone", 16.25, -59, ROW + 1.75);
        qa.placeOn("minecraft:redstone", 16.25, -59, ROW + 1.25);
        qa.picture("wall-dust-small-off");
        qa.check("small dust lies on a wall in quarters", offsets(space(16)).containsAll(List.of("-4 -4 0", "-4 4 0", "-4 0 -4", "-4 0 4")),
                qa.piecesAt(space(16)));
        source(16, -60, ROW - 1);
        qa.check("small dust carries power up a wall", qa.strengths(space(16)).equals(List.of(27, 28, 29, 30)), qa.strengths(space(16)));
        qa.check("and over the top of it", qa.strengths(top).equals(List.of(25, 26)) && lampAt(16, -59, -35), qa.strengths(top));
        emptyHand();
        qa.look(16.4, -59.3, ROW + 1);
        qa.picture("wall-dust-small");

        // Its power goes again, and nothing keeps itself lit.
        qa.command("setblock 16 -60 %d air".formatted(ROW - 1));
        qa.context.waitTicks(6);
        qa.check("and goes dark without its source", qa.strengths(space(16)).equals(List.of(0, 0, 0, 0)) && !lampAt(16, -59, -35),
                qa.strengths(space(16)));
        qa.command("setblock 16 -60 -36 oak_leaves");
        qa.context.waitTicks(4);
        qa.check("leaves don't hold dust on their side", qa.strengths(space(16)).size() == 2, qa.piecesAt(space(16)));
        qa.command("setblock 16 -60 -36 stone");
    }

    /** The same way in full size. The dust on the floor and on top is the game's own. */
    private void fullSizeWallDust() {
        qa.smallPlacing(false);
        BlockPos top = new BlockPos(20, -59, ROW + 1);
        qa.command("setblock 20 -59 -35 redstone_lamp");
        qa.command("setblock 20 -60 -35 redstone_lamp");
        qa.stand(21.5, -60, ROW - 1.8, 0, 10);
        qa.placeOn("minecraft:redstone", 20.5, -60, ROW + 0.5);
        qa.placeOn("minecraft:redstone", 20.5, -59, ROW + 1.5);
        qa.context.waitTicks(4);
        qa.picture("wall-dust-full-before");
        hang("minecraft:redstone", 20, 0.5, 0.5);
        qa.check("full-size dust lies on a wall over dust on the floor", qa.smallAt(space(20)).size() == 2, qa.piecesAt(space(20)));
        source(20, -60, ROW - 1);
        qa.check("full-size dust carries power up a wall", qa.strengths(space(20)).equals(List.of(28, 30)), qa.strengths(space(20)));
        qa.check("into the game's dust on top", qa.blockAt(top).contains("power=14") && qa.blockAt(top).contains("north=side")
                && lampAt(20, -59, -35), qa.blockAt(top));
        qa.check("and into the block it lies on", lampAt(20, -60, -35), qa.blockAt(new BlockPos(20, -60, -35)));
        emptyHand();
        qa.look(20.5, -59.5, ROW + 1);
        qa.picture("wall-dust-full");
        qa.command("setblock 20 -60 %d air".formatted(ROW - 1));
        qa.context.waitTicks(8);
        qa.check("full-size dust goes dark without its source", qa.strengths(space(20)).equals(List.of(0, 0))
                && qa.blockAt(top).contains("power=0"), qa.strengths(space(20)) + qa.blockAt(top));

        // Along the wall, around an inner corner and into a lamp.
        qa.command("setblock 24 -60 -37 stone");
        qa.command("setblock 25 -60 -37 redstone_lamp");
        qa.stand(22.5, -60, ROW - 1.8, 0, 10);
        hang("minecraft:redstone", 22, 0.5, 0.5);
        hang("minecraft:redstone", 23, 0.5, 0.5);
        qa.placeOn("minecraft:redstone", 24, -59.5, ROW + 0.5);
        source(21, -60, ROW);
        qa.check("dust on two walls meets in their corner", qa.strengths(space(23)).equals(List.of(26, 28)) && lampAt(25, -60, ROW),
                qa.strengths(space(22)) + " " + qa.strengths(space(23)));
        emptyHand();
        qa.look(23.4, -59.5, ROW + 0.8);
        qa.picture("wall-dust-corner");

        // The wall goes, and what lay on it.
        qa.command("setblock 20 -60 -36 air");
        qa.context.waitTicks(4);
        qa.check("wall dust drops with its wall and the floor's dust is the game's again", qa.smallAt(space(20)).isEmpty()
                && qa.blockAt(space(20)).contains("redstone_wire"), qa.blockAt(space(20)) + qa.piecesAt(space(20)));
        qa.command("setblock 20 -60 -36 stone");
        qa.command("setblock 24 -60 -37 air");
        qa.command("setblock 25 -60 -37 air");
        qa.command("setblock 21 -60 -37 air");
        qa.command("kill @e[type=item]");
    }

    private void repeatersOnWalls() {
        qa.smallPlacing(true);
        qa.command("setblock 28 -60 -35 redstone_lamp");
        qa.stand(25.2, -60, ROW - 1.8, 0, 10);
        for (double up : new double[] {0.25, 0.75}) {
            hang("minecraft:redstone", 27, 0.25, up);
            hang(up > 0.5 ? "minecraft:repeater" : "minecraft:comparator", 27, 0.75, up);
            hang("minecraft:redstone", 28, 0.25, up);
        }
        qa.check("small repeaters and comparators lie on a wall", qa.smallAt(space(27)).size() == 4, qa.piecesAt(space(27)));
        source(26, -60, ROW);
        qa.context.waitTicks(6);
        qa.check("and pass power on along it", qa.strengths(space(28)).equals(List.of(30, 30)) && lampAt(28, -60, -35),
                qa.strengths(space(28)) + " " + qa.piecesAt(space(27)));
        emptyHand();
        qa.stand(27.5, -60, ROW - 1.8, 0, 10);
        qa.look(27.6, -59.5, ROW + 1);
        qa.picture("wall-repeaters");
        qa.command("setblock 26 -60 %d air".formatted(ROW));
        qa.context.waitTicks(8);
        qa.check("and let go of it", qa.strengths(space(28)).equals(List.of(0, 0)), qa.strengths(space(28)));
    }

    private void withoutTheRule() {
        rule(settings -> settings.wallRedstone = false);
        qa.command("setblock 28 -60 -37 air");
        qa.command("fill 29 -60 -37 30 -60 -37 air");
        qa.stand(29.5, -60, ROW - 1.8, 0, 10);
        hang("minecraft:redstone", 29, 0.25, 0.25);
        qa.check("no dust goes on a wall while the rule is off", qa.piecesAt(space(29)).stream().noneMatch(piece -> piece.on() != null),
                qa.piecesAt(space(29)));
        qa.check("and what is there stays", qa.smallAt(space(27)).size() == 4, qa.piecesAt(space(27)));
        rule(settings -> settings.wallRedstone = true);
    }

    /** Changes the rule the way a player does it, from the settings. */
    private void flowing(boolean on) {
        qa.context.runOnClient(client -> {
            ServerSettings settings = ServerSettings.fromJson(ServerSettings.received().toJson());
            settings.flowingRedstone = on;
            ClientPlayNetworking.send(new SettingsNetworking.Update(settings.toJson()));
        });
        qa.context.waitTicks(20);
    }

    private void overWholeBlocks() {
        qa.stand(36.5, -60, ROW - 1.8, 0, 20);
        qa.context.waitTicks(20);
        qa.command("fill 31 -61 -44 60 -61 -35 stone");
        qa.command("setblock 36 -60 -37 stone");
        qa.smallPlacing(true);
        for (double x : new double[] {35.75, 36.25, 36.75, 37.25, 37.75}) {
            qa.placeOn("minecraft:redstone", x, x > 36 && x < 37 ? -59 : -60, ROW + 0.25);
        }
        source(35, -60, ROW - 1);
        qa.command("setblock 38 -60 -37 redstone_lamp");
        qa.context.waitTicks(4);
        BlockPos top = space(36).above();
        qa.check("small lines don't cross a whole block by themselves", qa.strengths(space(35)).equals(List.of(30))
                && qa.strengths(top).equals(List.of(0, 0)), qa.strengths(space(35)) + " " + qa.strengths(top));
        emptyHand();
        qa.stand(33.2, -60, ROW - 2, 0, 20);
        qa.look(36, -59.7, ROW + 0.3);
        qa.picture("over-block-before");
        flowing(true);
        qa.check("they do once the rule is on", qa.strengths(top).equals(List.of(28, 29)) && qa.strengths(space(37)).equals(List.of(26, 27))
                && lampAt(38, -60, ROW), qa.strengths(top) + " " + qa.strengths(space(37)));
        qa.look(36, -59.7, ROW + 0.3);
        qa.picture("over-block-after");

        // Where a small line meets full-size dust it runs over to the middle.
        qa.command("setblock 34 -60 -37 redstone_wire");
        qa.stand(35.25, -60, ROW + 2.3, 180, 20);
        qa.placeOn("minecraft:redstone", 35.25, -60, ROW + 0.25);
        emptyHand();
        qa.context.waitTicks(6);
        qa.stand(34, -60, ROW + 2.3, 180, 20);
        qa.look(35, -60, ROW + 0.4);
        qa.picture("small-meets-full");
        qa.check("a small line lights full-size dust beside it", qa.blockAt(space(34)).contains("east=side") && qa.blockAt(space(34)).contains("power=15"),
                qa.blockAt(space(34)) + qa.strengths(space(35)));
    }

    private void slabTower() {
        qa.command("setblock 41 -60 -37 oak_slab[type=top]");
        qa.command("setblock 40 -59 -37 oak_slab[type=top]");
        qa.command("setblock 41 -58 -37 oak_slab[type=top]");
        for (String at : List.of("40 -60", "41 -59", "40 -58", "41 -57")) {
            qa.command("setblock %s -37 redstone_wire".formatted(at));
        }
        source(39, -60, ROW);
        qa.stand(37.4, -58, ROW - 2.6, 0, 0);
        qa.context.waitTicks(4);
        flowing(false);
        qa.look(41, -58.5, ROW);
        qa.picture("slab-tower-before");
        flowing(true);
        qa.look(41, -58.5, ROW);
        qa.picture("slab-tower-after");
        qa.check("a slab tower carries power as before", qa.blockAt(new BlockPos(41, -57, ROW)).contains("power=12"),
                qa.blockAt(new BlockPos(41, -57, ROW)));
    }

    private void smallObservers() {
        qa.stand(49.5, -60, ROW - 1.2, 90, 20);
        qa.placeOn("minecraft:observer", 46.25, -60, ROW + 0.25);
        for (double x : new double[] {46.75, 47.25, 47.75}) {
            qa.placeOn("minecraft:redstone", x, -60, ROW + 0.25);
        }
        qa.command("setblock 48 -60 -37 redstone_lamp");
        qa.context.waitTicks(10);
        qa.check("a small observer shares a space with a line", qa.smallAt(space(46)).size() == 2
                && qa.piecesAt(space(46)).toString().contains("facing=west"), qa.piecesAt(space(46)));
        qa.command("setblock 45 -60 -37 stone");
        List<String> pulse = new ArrayList<>();
        for (int tick = 0; tick < 12; tick++) {
            qa.context.waitTick();
            pulse.add(qa.strengths(space(47)) + (lampAt(48, -60, ROW) ? " lit" : ""));
        }
        qa.check("it sees a block and gives a pulse to small lines", pulse.contains("[28, 29] lit"), pulse);
        qa.stand(46.5, -60, ROW - 1.8, 0, 30);
        qa.context.waitTicks(10);
        qa.check("the pulse ends", qa.strengths(space(47)).equals(List.of(0, 0)) && !lampAt(48, -60, ROW), qa.strengths(space(47)));
        emptyHand();
        qa.look(46.5, -59.9, ROW + 0.3);
        qa.picture("small-observer");

        // One that watches a piece in its own space, with the game's dust behind it.
        qa.stand(55.5, -60, ROW - 1.2, 90, 20);
        qa.placeOn("minecraft:observer", 52.75, -60, ROW + 0.25);
        qa.command("setblock 53 -60 -37 redstone_wire");
        qa.command("setblock 54 -60 -37 redstone_lamp");
        qa.context.waitTicks(4);
        qa.check("the game's dust turns to a small observer", qa.blockAt(space(53)).contains("west=side"), qa.blockAt(space(53)));
        qa.stand(52.2, -60, ROW - 1.8, 0, 30);
        qa.give("minecraft:lantern", 4);
        qa.context.getInput().holdKey(InputConstants.KEY_LALT);
        qa.look(52.25, -60, ROW + 0.25);
        qa.context.getInput().pressKey(options -> options.keyUse);
        qa.context.waitTicks(5);
        qa.context.getInput().releaseKey(InputConstants.KEY_LALT);
        qa.check("it sees a lantern beside it and lights the game's dust", lampAt(54, -60, ROW) && qa.piecesAt(space(52)).size() == 3,
                qa.piecesAt(space(52)) + qa.blockAt(space(53)));
        qa.context.waitTicks(12);
        qa.check("and lets it go dark", !lampAt(54, -60, ROW), qa.blockAt(space(53)));

        // Cracks on one are as small as it is.
        emptyHand();
        qa.look(52.75, -59.7, ROW + 0.1);
        qa.context.getInput().holdKey(options -> options.keyAttack);
        qa.context.waitTicks(25);
        qa.picture("small-observer-cracks");
        qa.context.getInput().releaseKey(options -> options.keyAttack);
        qa.context.waitTicks(4);

        flowing(false);
        qa.stand(58.5, -60, ROW - 1.8, 0, 30);
        qa.placeOn("minecraft:observer", 58.25, -60, ROW + 0.25);
        qa.check("a small observer goes in without the edges rule", !qa.smallAt(space(58)).isEmpty(), qa.piecesAt(space(58)));
        qa.check("lines part again when the rule goes", qa.strengths(space(36).above()).equals(List.of(0, 0)), qa.strengths(space(36).above()));
        qa.command("setblock 58 -60 -37 air");
    }

    /** What was built above is still there when the world is opened again. */
    void reloaded() {
        standBefore(27);
        qa.context.waitTicks(20);
        qa.check("wall redstone survives a reload", qa.smallAt(space(27)).size() == 4
                && qa.smallAt(space(27)).stream().allMatch(piece -> piece.on() == Direction.SOUTH), qa.piecesAt(space(27)));
        qa.check("wall pieces survive a reload", qa.piecesAt(space(0)).size() == 3, qa.piecesAt(space(0)));
        qa.picture("wall-reloaded");
    }
}

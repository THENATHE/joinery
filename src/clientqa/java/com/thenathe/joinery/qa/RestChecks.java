package com.thenathe.joinery.qa;

import com.thenathe.joinery.api.JoineryApi;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.cells.QaSpaces;
import com.thenathe.joinery.config.ServerSettings;
import com.thenathe.joinery.config.SettingsNetworking;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;

/** What the redstone in shared spaces does while its master rule is off, and once it is on again. The scenario "rest" runs only these. */
final class RestChecks {
    private static final int ROW = -37;
    /** Lamps at the end of something powered: a lever beside dust, a small line, a torch beside dust, a line on a wall, a lever beside a button. */
    private static final List<BlockPos> LAMPS = List.of(at(82), at(87), at(92), at(99), new BlockPos(110, -61, ROW));
    private static final BlockPos CLOCK = at(113);
    private static final BlockPos SEEN = at(103);
    private static final BlockPos OBSERVED = at(105);
    /** A lever that shares its space with nothing, and its lamp. */
    private static final BlockPos ALONE = at(117);

    private final JoineryQa qa;

    RestChecks(JoineryQa qa) {
        this.qa = qa;
    }

    private static BlockPos at(int x) {
        return new BlockPos(x, -60, ROW);
    }

    void run() {
        build();
        awake("before the rule changes");

        switchRule(false);
        resting("once the rule is off");
        leversStay();
        vanillaGoesOn();
        qa.stand(88.5, -58.5, ROW - 4, 0, 25);
        qa.picture("redstone-resting");

        reopen(() -> { });
        resting("after a reload with the rule off");
        switchRule(true);
        awake("once the rule is on again");
        leverSwitches();
        qa.stand(88.5, -58.5, ROW - 4, 0, 25);
        qa.picture("redstone-awake");

        // The rule may be changed while the world is closed, with the lamps still lit in the save.
        reopen(() -> change(false));
        resting("in a world opened with the rule changed to off");
        reopen(() -> change(true));
        awake("in a world opened with the rule changed to on");
        qa.smallPlacing(false);
    }

    private static void change(boolean on) {
        ServerSettings settings = ServerSettings.fromJson(ServerSettings.get().toJson());
        settings.redstonePieces = on;
        ServerSettings.replace(settings);
    }

    private void reopen(Runnable whileClosed) {
        var save = qa.game.getWorldSave();
        qa.game.close();
        qa.context.runOnClient(client -> whileClosed.run());
        qa.game = save.open();
        qa.game.getConnection().waitForChunksRender();
        qa.context.waitTicks(20);
    }

    /** Changes the rule the way a player does it, from the settings. */
    private void switchRule(boolean on) {
        qa.context.runOnClient(client -> {
            ServerSettings settings = ServerSettings.fromJson(ServerSettings.received().toJson());
            settings.redstonePieces = on;
            ClientPlayNetworking.send(new SettingsNetworking.Update(settings.toJson()));
        });
        qa.context.waitTicks(20);
    }

    private void emptyHand() {
        qa.command("item replace entity @a weapon.mainhand with air");
        qa.context.waitTicks(3);
    }

    private void build() {
        qa.stand(95.5, -60, ROW - 3, 0, 10);
        qa.context.waitTicks(20);
        qa.command("fill 78 -61 -44 120 -61 -35 stone");
        qa.command("fill 97 -60 -36 100 -58 -36 stone");
        for (int x : new int[] {82, 87, 92, 99, 118}) {
            qa.command("setblock %d -60 %d redstone_lamp".formatted(x, ROW));
        }
        qa.command("setblock 110 -61 %d redstone_lamp".formatted(ROW));

        qa.smallPlacing(false);
        for (int x : new int[] {80, 90}) {
            qa.command("setblock %d -60 %d redstone_wire".formatted(x + 1, ROW));
            qa.stand(x + 0.5, -60, ROW - 1.8, 0, 30);
            qa.placeOn("minecraft:redstone", x + 0.5, -60, ROW + 0.5);
            qa.placeOn(x == 80 ? "minecraft:lever" : "minecraft:redstone_torch", x + 0.25, -60, ROW + 0.25);
        }
        qa.stand(110.5, -60, ROW - 1.8, 0, 30);
        qa.placeOn("minecraft:stone_button", 110.75, -60, ROW + 0.75);
        qa.placeOn("minecraft:lever", 110.25, -60, ROW + 0.25);
        emptyHand();
        qa.click(110.25, -59.9, ROW + 0.25);
        qa.stand(80.5, -60, ROW - 1.8, 0, 30);
        qa.click(80.25, -59.9, ROW + 0.25);

        qa.smallPlacing(true);
        qa.stand(83.6, -60, ROW + 0.5, -90, 30);
        for (double x : new double[] {85.25, 85.75, 86.75}) {
            qa.placeOn("minecraft:redstone", x, -60, ROW + 0.25);
        }
        qa.placeOn("minecraft:repeater", 86.25, -60, ROW + 0.25);
        qa.command("setblock 84 -60 %d redstone_block".formatted(ROW));

        qa.stand(98.5, -60, ROW - 1.8, 0, 10);
        qa.placeOn("minecraft:redstone", 98.25, -59.75, ROW + 1);
        qa.placeOn("minecraft:redstone", 98.75, -59.75, ROW + 1);
        qa.command("setblock 97 -60 %d redstone_block".formatted(ROW));

        qa.stand(107.5, -60, ROW - 1.2, 90, 20);
        qa.placeOn("minecraft:observer", 104.25, -60, ROW + 0.25);
        qa.placeOn("minecraft:redstone", 104.75, -60, ROW + 0.25);
        qa.command("setblock 105 -60 %d redstone_lamp".formatted(ROW));
        qa.game.getServer().runOnServer(server -> QaSpaces.clock(server.overworld(), CLOCK));
        qa.command("setblock 117 -60 %d lever[face=floor]".formatted(ROW));
        qa.context.waitTicks(20);
    }

    private String lamps() {
        return LAMPS.stream().map(lamp -> qa.blockAt(lamp).contains("lit=true") ? "lit" : "dark").toList().toString();
    }

    /** How many different states a circuit goes through in a while. */
    private int changes(BlockPos pos) {
        List<String> seen = new ArrayList<>();
        for (int tick = 0; tick < 16; tick++) {
            qa.context.waitTick();
            seen.add(qa.strengths(pos).toString());
        }
        return (int) seen.stream().distinct().count();
    }

    /** Whether the small observer lights its lamp when the block in front of it changes. */
    private boolean observerPulses() {
        boolean stone = qa.blockAt(SEEN).contains("stone");
        qa.command("setblock 103 -60 %d %s".formatted(ROW, stone ? "air" : "stone"));
        boolean lit = false;
        for (int tick = 0; tick < 12; tick++) {
            qa.context.waitTick();
            lit |= qa.blockAt(OBSERVED).contains("lit=true");
        }
        return lit;
    }

    private void awake(String when) {
        qa.stand(95.5, -60, ROW - 3, 0, 10);
        qa.check("levers, torches and small and wall lines work " + when, lamps().equals("[lit, lit, lit, lit, lit]"), lamps() + pieces());
        qa.check("a ring of small repeaters runs " + when, changes(CLOCK) > 1, qa.piecesAt(CLOCK));
        qa.check("a small observer works " + when, observerPulses(), qa.piecesAt(at(104)));
        qa.check("the game's dust turns to small lines " + when, dustBesideLine().contains("east=side") && dustBesideLine().contains("north=none"),
                dustBesideLine());
    }

    /** Dust with nothing but a small line beside it: it runs towards that line, and is a cross without it. */
    private String dustBesideLine() {
        qa.game.getServer().runOnServer(server -> {
            var level = server.overworld();
            BlockPos line = at(107).south();
            if (level.getBlockState(line).isAir()) {
                level.setBlockAndUpdate(line.west(), Blocks.REDSTONE_WIRE.defaultBlockState());
                QaSpaces.build(level, line, List.of(QaSpaces.dust(new QaSpaces.Quarter(2 * line.getX(), 2 * line.getZ()))));
            }
        });
        qa.context.waitTicks(2);
        return qa.blockAt(at(106).south());
    }

    private void resting(String when) {
        qa.stand(95.5, -60, ROW - 3, 0, 10);
        qa.check("levers, torches and small and wall lines give nothing " + when, lamps().equals("[dark, dark, dark, dark, dark]"), lamps() + pieces());
        qa.check("dust beside a lever or torch is dark " + when, qa.blockAt(at(80)).contains("power=0") && qa.blockAt(at(90)).contains("power=0"),
                qa.blockAt(at(80)) + qa.blockAt(at(90)));
        qa.check("a ring of small repeaters stands still " + when, changes(CLOCK) == 1, qa.piecesAt(CLOCK));
        qa.check("a small observer sees nothing " + when, !observerPulses(), qa.piecesAt(at(104)));
        qa.check("every piece is still there " + when, qa.piecesAt(at(80)).size() == 2 && qa.smallAt(at(85)).size() == 2 && qa.smallAt(at(86)).size() == 2
                && qa.piecesAt(at(90)).size() == 2 && qa.smallAt(at(98)).size() == 2 && qa.smallAt(at(104)).size() == 2
                && qa.piecesAt(at(110)).size() == 2 && qa.smallAt(CLOCK).size() == 4, pieces());
        boolean dark = qa.context.computeOnClient(client -> List.of(at(85), at(86), at(98)).stream().allMatch(pos ->
                JoineryApi.piecesAt(client.level, pos, client.level.getBlockState(pos)).stream()
                        .noneMatch(piece -> piece.state().getOptionalValue(RedstoneWireBlock.POWER).orElse(0) > 0)));
        qa.check("small lines look dark " + when, dark, "");
        qa.check("the game's dust lies as it would without the mod " + when, dustBesideLine().contains("north=side"), dustBesideLine());
    }

    private String pieces() {
        return " " + List.of(80, 85, 86, 90, 98, 104, 110).stream().map(x -> qa.piecesAt(at(x)).stream().map(Piece::state).toList()).toList();
    }

    private String lever(int x) {
        return qa.piecesAt(at(x)).stream().map(piece -> piece.state().toString()).filter(state -> state.contains("lever")).findFirst().orElse("");
    }

    private void leversStay() {
        emptyHand();
        for (int x : new int[] {80, 110}) {
            qa.stand(x + 0.5, -60, ROW - 1.8, 0, 30);
            qa.click(x + 0.25, -59.9, ROW + 0.25);
            qa.check("a lever in a shared space at " + x + " can't be switched while the rule is off", lever(x).contains("powered=true"), lever(x));
        }
        qa.click(110.75, -59.95, ROW + 0.75);
        qa.check("nor a button pressed", !qa.piecesAt(at(110)).toString().contains("stone_button}[face=floor,facing=south,powered=true"), qa.piecesAt(at(110)));
        qa.stand(86.5, -60, ROW - 1.8, 0, 30);
        qa.click(86.25, -59.9, ROW + 0.25);
        qa.check("nor a small repeater set", qa.piecesAt(at(86)).toString().contains("delay=1"), qa.piecesAt(at(86)));
        qa.command("summon wind_charge 110.5 -59.5 %s {Motion:[0.0,-1.0,0.0]}".formatted(ROW + 0.4));
        qa.context.waitTicks(10);
        qa.check("nor by a wind charge", lever(110).contains("powered=true"), lever(110));
    }

    private void leverSwitches() {
        emptyHand();
        qa.stand(80.5, -60, ROW - 1.8, 0, 30);
        qa.click(80.25, -59.9, ROW + 0.25);
        qa.check("a lever in a shared space switches again", lever(80).contains("powered=false") && qa.blockAt(at(82)).contains("lit=false"),
                lever(80) + qa.blockAt(at(82)));
        qa.click(80.25, -59.9, ROW + 0.25);
        qa.check("both ways", qa.blockAt(at(82)).contains("lit=true"), lever(80) + qa.blockAt(at(82)));
    }

    private void vanillaGoesOn() {
        qa.stand(117.5, -60, ROW - 1.8, 0, 30);
        qa.click(117.5, -59.8, ROW + 0.5);
        qa.check("a lever by itself works while the rule is off", qa.blockAt(ALONE.east()).contains("lit=true"), qa.blockAt(ALONE));
        qa.click(117.5, -59.8, ROW + 0.5);
        qa.check("and switches back", qa.blockAt(ALONE.east()).contains("lit=false"), qa.blockAt(ALONE));
    }
}

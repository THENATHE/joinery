package com.thenathe.joinery.qa;

import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.cells.NetWatch;
import com.thenathe.joinery.cells.Piece;
import com.thenathe.joinery.mounts.PaintingSize;
import com.thenathe.joinery.mounts.PaintingSizes;
import com.thenathe.joinery.shapes.ShapeFamily;
import com.thenathe.joinery.shapes.ShapeKind;
import com.thenathe.joinery.shapes.Shapes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;

/** Plays through Joinery's features in a fresh world with real key presses and clicks, and takes pictures. */
public final class JoineryQa implements FabricClientGameTest {
    private static final BlockPos TABLE = new BlockPos(0, -60, 3);
    /** Where a small repeater is left waiting when the world is closed. */
    private static final BlockPos WAITING = new BlockPos(5, -60, -9);

    private final Map<String, Object> checks = new LinkedHashMap<>();
    private final List<String> failures = new ArrayList<>();
    ClientGameTestContext context;
    TestSingleplayerContext game;
    private NetWatch watch;

    @Override
    public void runTest(ClientGameTestContext context) {
        this.context = context;
        try {
            context.getInput().resizeWindow(1280, 720);
            if ("remote-light".equals(System.getProperty("joinery.qa.scenario"))) {
                remoteLight();
                leaveServer();
                write();
                return;
            }
            if ("remote-helper".equals(System.getProperty("joinery.qa.scenario"))) {
                remoteHelper();
                leaveServer();
                write();
                return;
            }
            if ("remote-frames".equals(System.getProperty("joinery.qa.scenario"))) {
                joinServer();
                new FrameChecks(this).remote();
                leaveServer();
                write();
                return;
            }
            if ("operator".equals(System.getProperty("joinery.qa.scenario"))) {
                operator();
                leaveServer();
                write();
                return;
            }
            if ("faults".equals(System.getProperty("joinery.qa.scenario"))) {
                openWorld();
                faults();
                game.close();
                write();
                return;
            }
            if ("helper".equals(System.getProperty("joinery.qa.scenario"))) {
                openWorld();
                helperRound();
                stand(3.5, -60, -8.5, -90, 30);
                command("tick freeze");
                pulseBeforeLeaving();
                var save = game.getWorldSave();
                game.close();
                game = save.open();
                game.getConnection().waitForChunksRender();
                checkProbeAfterReload();
                game.close();
                write();
                return;
            }
            if ("walls".equals(System.getProperty("joinery.qa.scenario"))) {
                openWorld();
                WallChecks walls = new WallChecks(this);
                walls.run();
                var walled = game.getWorldSave();
                game.close();
                game = walled.open();
                game.getConnection().waitForChunksRender();
                walls.reloaded();
                game.close();
                write();
                return;
            }
            if ("rest".equals(System.getProperty("joinery.qa.scenario"))) {
                openWorld();
                new RestChecks(this).run();
                game.close();
                write();
                return;
            }
            if ("rails".equals(System.getProperty("joinery.qa.scenario"))) {
                openWorld();
                new RailChecks(this).run();
                game.close();
                write();
                return;
            }
            if ("frames".equals(System.getProperty("joinery.qa.scenario"))) {
                openWorld();
                new FrameChecks(this).run();
                game.close();
                write();
                return;
            }
            if ("timing".equals(System.getProperty("joinery.qa.scenario"))) {
                openWorld();
                new TimingRun(this).run();
                game.close();
                write();
                return;
            }
            if ("leave-world".equals(System.getProperty("joinery.qa.scenario"))) {
                leaveWorld();
                write();
                return;
            }
            if ("old-world".equals(System.getProperty("joinery.qa.scenario"))) {
                oldWorld();
                write();
                return;
            }
            var save = play();
            if (save != null) {
                game = save.open();
                game.getConnection().waitForChunksRender();
                checkReloaded();
                checkProbeAfterReload();
                if (!inParts()) {
                    new WallChecks(this).reloaded();
                }
                game.close();
            }
        } catch (Throwable problem) {
            problem.printStackTrace();
            check("finished without an exception", false, problem);
        }
        write();
    }

    /** The scenario "play" leaves out what "walls", "rest" and "rails" run on their own, for a machine too busy to do it all in one go. */
    private static boolean inParts() {
        return "play".equals(System.getProperty("joinery.qa.scenario"));
    }

    private net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave play() {
        createWorldScreen();
        openWorld();
        data();
        creativeList();
        gallery();
        wheel();
        sharing();
        stacks();
        copper();
        coverings();
        posts();
        plants();
        rails();
        redstone();
        smallRedstone();
        smallRedstoneMeetsTheRest();
        footing();
        fencesBesidePosts();
        torchesBesideRedstone();
        smallRedstoneMeetsFullSize();
        wallsInQuarters();
        lightBesideDust();
        anywhere();
        faults();
        if (!inParts()) {
            new WallChecks(this).run();
            new RestChecks(this).run();
            new RailChecks(this).run();
        }
        mounts();
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("litelights")) {
            withLiteLights();
        }
        new FrameChecks(this).run();
        settings();
        helperRound();
        stand(3.5, -60, -8.5, -90, 30);
        startWaitBeforeLeaving();
        pulseBeforeLeaving();
        var save = game.getWorldSave();
        game.close();
        return save;
    }

    private void openWorld() {
        if (watch == null && !"timing".equals(System.getProperty("joinery.qa.scenario"))) {
            watch = new NetWatch();
            watch.start();
        }
        game = context.worldBuilder().create();
        game.getConnection().waitForChunksRender();
        command("gamemode survival @a");
        command("time set noon");
        command("gamerule advance_time false");
        command("gamerule spawn_mobs false");
    }

    /** What stands on, hangs from, is mined in or happens to a shared space. The scenario "faults" runs only these. */
    private void faults() {
        heldByASharedSpace();
        twoButtons();
        coveredHalves();
        givenUpMining();
        cracks();
        twoMiners();
        wetSpaces();
        refusedPlacing();
        string();
        explosions();
        washedAway();
        candlesAndPots();
        strayPorts();
        smallThings();
    }

    /** The screen loads the data packs before any world exists, which is earlier than a world does. */
    private void createWorldScreen() {
        context.runOnClient(client -> net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.openFresh(client, () -> { }));
        boolean opened = false;
        for (int tick = 0; tick < 400 && !opened; tick++) {
            context.waitTick();
            opened = context.computeOnClient(client ->
                    client.gui.screen() instanceof net.minecraft.client.gui.screens.worldselection.CreateWorldScreen);
        }
        check("the create world screen opens", opened, context.computeOnClient(client -> String.valueOf(client.gui.screen())));
        picture("create-world");
        context.setScreen(() -> new net.minecraft.client.gui.screens.TitleScreen());
        context.waitTicks(5);
    }

    /**
     * On a dedicated server that has no light mod, for a client that has one: that client works light out for itself. Needs
     * {@code run_server.py} with {@code --server} and {@code --address} to match. With {@code --prop built=true} the space is
     * taken as an earlier run left it, to see an old world with a light mod put on its server.
     */
    private void remoteLight() {
        joinServer();
        BlockPos pos = new BlockPos(0, -60, 3);
        console("gamemode creative @a", "time set midnight", "tp @a 0.5 -60 1.2 0 30");
        boolean besideDust = Boolean.getBoolean("joinery.qa.dust");
        String host = besideDust ? "redstone_wire" : "oak_slab";
        if (!Boolean.getBoolean("joinery.qa.built")) {
            console("setblock 0 -60 3 " + host, "item replace entity @a weapon.mainhand with lantern 4");
            context.getInput().holdKey(InputConstants.KEY_LALT);
            click(0.25, besideDust ? -60 : -59.5, 3.3);
            context.getInput().releaseKey(InputConstants.KEY_LALT);
        }
        context.waitTicks(20);
        String state = context.computeOnClient(client -> client.level.getBlockState(pos) + " " + CellLevel.of(client.level).get(pos).parts());
        check("the " + host + " is the block in the world", state.startsWith("Block{minecraft:" + host + "}") && state.contains("minecraft:lantern"), state);
        check("the lantern on it gives light", remoteLightAt(pos) == 15 && remoteLightAt(pos.east(2)) == 13,
                remoteLightAt(pos) + " " + remoteLightAt(pos.east(2)));
        // Any change close by makes the client work the light out again.
        console("setblock 2 -60 3 glowstone");
        console("setblock 2 -60 3 air");
        check("and keeps it when a light beside it goes", remoteLightAt(pos) == 15 && remoteLightAt(pos.east(2)) == 13,
                remoteLightAt(pos) + " " + remoteLightAt(pos.east(2)));
        picture("remote-light");
    }

    /** On a dedicated server: the visual building helper, also where the server has no Joinery, and the redstone probe. */
    private void remoteHelper() {
        joinServer();
        boolean withMod = context.computeOnClient(client -> com.thenathe.joinery.config.ServerSettings.received() != null);
        check("the server has the mod or not, as asked", withMod != Boolean.getBoolean("joinery.qa.withoutMod"), withMod);
        console("gamemode survival @a", "time set noon", "fill -2 -61 0 8 -61 8 stone", "fill -2 -60 0 8 -58 8 air", "tp @a 0.5 -60 1.2 0 30",
                "item replace entity @a weapon.mainhand with oak_door");
        client(config -> config.visualHelper = true);
        look(0.5, -60, 3.5);
        var shown = ghost();
        picture("remote-helper");
        click(0.5, -60, 3.5);
        context.waitTicks(10);
        check("the visual helper shows the door a click places", shown.size() == 2 && context.computeOnClient(client ->
                shown.entrySet().stream().allMatch(part -> client.level.getBlockState(part.getKey()).equals(part.getValue()))), shown);
        client(config -> config.visualHelper = false);
        if (!withMod) {
            return;
        }
        BlockPos dust = new BlockPos(4, -60, 3);
        console("setblock 4 -60 3 redstone_wire", "tp @a 4.5 -60 1.2 0 30", "item replace entity @a weapon.mainhand with joinery:redstone_probe");
        List<String> seen = new ArrayList<>();
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level != null) {
                seen.add(client.level.getBlockState(dust).toString());
            }
        });
        click(4.5, -59.95, 3.5);
        context.waitTicks(20);
        check("the probe lights dust for a moment", seen.stream().anyMatch(state -> state.contains("power=15"))
                && seen.getLast().contains("power=0"), seen.getLast());
        console("setblock 5 -60 3 redstone_block");
        String read = read(4.5, -59.95, 3.5);
        context.waitTicks(10);
        check("and reads it without breaking it", read.startsWith("Redstone Dust: power 15") && context.computeOnClient(client ->
                client.level.getBlockState(dust).is(Blocks.REDSTONE_WIRE)), read);
        // What a changed client could send: to mine with the probe in hand, and to read from far away.
        console("setblock 4 -60 4 short_grass", "gamemode creative @a");
        context.runOnClient(client -> client.getConnection().send(new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(
                net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, dust, net.minecraft.core.Direction.UP)));
        context.runOnClient(client -> chat.clear());
        BlockPos far = new BlockPos(4, -61, 40);
        context.runOnClient(client -> net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                new com.thenathe.joinery.probe.RedstoneProbe.Read(new net.minecraft.world.phys.BlockHitResult(
                        net.minecraft.world.phys.Vec3.atCenterOf(far), net.minecraft.core.Direction.UP, far, false))));
        context.waitTicks(20);
        check("the server refuses to break with the probe and to read out of reach", chat.isEmpty() && context.computeOnClient(client ->
                client.level.getBlockState(dust).is(Blocks.REDSTONE_WIRE)), chat);
    }

    private void joinServer() {
        String address = System.getProperty("joinery.qa.address");
        context.runOnClient(client -> net.minecraft.client.gui.screens.ConnectScreen.startConnecting(client.gui.screen(), client,
                net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(address),
                new net.minecraft.client.multiplayer.ServerData("qa", address, net.minecraft.client.multiplayer.ServerData.Type.OTHER), false, null));
        for (int tick = 0; tick < 600 && !context.computeOnClient(client -> client.player != null && client.gui.screen() == null); tick++) {
            context.waitTick();
        }
    }

    /** A run that ends while its client is still on a server counts as failed, whatever its checks found. */
    private void leaveServer() {
        context.runOnClient(client -> client.disconnectFromWorld(net.minecraft.client.multiplayer.ClientLevel.DEFAULT_QUIT_MESSAGE));
        context.waitTicks(5);
        context.setScreen(() -> new net.minecraft.client.gui.screens.TitleScreen());
        context.waitTicks(5);
    }

    /** On a dedicated server where the player isn't an operator yet: becoming one opens the world rules at once. */
    private void operator() {
        joinServer();
        console("deop " + context.computeOnClient(client -> client.player.getScoreboardName()));
        check("a player who is no operator may not edit the world rules", !mayEditServer(), "");
        console("op " + context.computeOnClient(client -> client.player.getScoreboardName()));
        check("one who becomes an operator may, without joining again", mayEditServer(), "");
        console("deop " + context.computeOnClient(client -> client.player.getScoreboardName()));
        check("and no longer once that is taken back", !mayEditServer(), "");
    }

    private boolean mayEditServer() {
        return context.computeOnClient(client -> {
            try {
                var field = com.thenathe.joinery.client.JoinerySettings.class.getDeclaredField("mayEditServer");
                field.setAccessible(true);
                return field.getBoolean(null);
            } catch (ReflectiveOperationException problem) {
                throw new IllegalStateException(problem);
            }
        });
    }

    private int remoteLightAt(BlockPos pos) {
        return context.computeOnClient(client -> client.level.getBrightness(LightLayer.BLOCK, pos));
    }

    /** Hands commands to the dedicated server's console and gives it time to run them. */
    void console(String... commands) {
        try {
            Files.writeString(Path.of(System.getProperty("joinery.qa.serverDir"), "console-command.txt"), String.join("\n", commands) + "\n");
        } catch (java.io.IOException problem) {
            throw new java.io.UncheckedIOException(problem);
        }
        context.waitTicks(40);
    }

    // ---- what the data packs end up with --------------------------------------------------------

    private void data() {
        game.getServer().runOnServer(server -> {
            var recipes = server.getRecipeManager();
            for (String gone : List.of("oak_stairs", "oak_slab", "cobblestone_wall", "stone_brick_stairs_from_stone_stonecutting")) {
                check("no recipe " + gone, recipes.byKey(recipe(gone)).isEmpty(), "");
            }
            for (String kept : List.of("barrel", "waxed_cut_copper_slab_from_honeycomb", "oak_planks", "stone_bricks")) {
                check("recipe kept " + kept, recipes.byKey(recipe(kept)).isPresent(), "");
            }
            var slab = block("vertical_slab/minecraft/oak_slab");
            check("vertical oak slab is mined with an axe", slab.is(BlockTags.MINEABLE_WITH_AXE), "");
            check("vertical stone slab is mined with a pickaxe", block("vertical_slab/minecraft/stone_slab").is(BlockTags.MINEABLE_WITH_PICKAXE), "");
            check("generated shapes", Shapes.generated().size() > 350, Shapes.generated().size());
            ShapeFamily oak = Shapes.familyOf(Items.OAK_PLANKS);
            check("oak family", oak != null && oak.kinds().size() == 7, oak == null ? null : oak.kinds());
            ShapeFamily bricks = Shapes.familyOf(Items.BRICK_WALL);
            check("brick family", bricks != null && bricks.kinds().size() == 8, bricks == null ? null : bricks.kinds());
        });
    }

    /** The creative inventory has each family once, and no tab of the mod's own. */
    private void creativeList() {
        context.runOnClient(client -> {
            net.minecraft.world.item.CreativeModeTabs.tryRebuildTabContents(
                    client.player.connection.enabledFeatures(), false, client.level.registryAccess());
            var tabs = net.minecraft.world.item.CreativeModeTabs.allTabs();
            java.util.Set<net.minecraft.world.item.Item> listed = new java.util.HashSet<>();
            java.util.Set<net.minecraft.world.item.Item> found = new java.util.HashSet<>();
            for (var tab : tabs) {
                tab.getDisplayItems().forEach(stack -> listed.add(stack.getItem()));
                tab.getSearchTabDisplayItems().forEach(stack -> found.add(stack.getItem()));
            }
            var ownTabs = net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB.keySet().stream()
                    .filter(id -> id.getNamespace().equals(Shapes.MOD_ID)).toList();
            check("the mod has no creative tab", ownTabs.isEmpty(), ownTabs);
            for (net.minecraft.world.item.Item kept : List.of(Items.OAK_PLANKS, Items.COBBLESTONE, Items.STONE_BRICKS, Items.OAK_FENCE)) {
                check("the creative inventory lists " + kept, listed.contains(kept) && found.contains(kept), "");
            }
            var parts = new ArrayList<>(listed);
            parts.addAll(found);
            parts.removeIf(item -> !Shapes.isReachedFromAnother(item));
            check("and no shape that another listed item turns into", parts.isEmpty(), parts.stream().limit(8).toList());
            long families = listed.stream().map(Shapes::familyOf).filter(java.util.Objects::nonNull).distinct().count();
            // The game itself leaves the petrified oak slab out.
            var missing = Shapes.generated().stream().map(shape -> Shapes.familyOf(shape.asItem()).first()).distinct()
                    .filter(first -> !listed.contains(first) && first != Items.PETRIFIED_OAK_SLAB).toList();
            check("every family is still listed once", families > 100 && missing.isEmpty(), families + " " + missing);
        });
    }

    private static ResourceKey<net.minecraft.world.item.crafting.Recipe<?>> recipe(String name) {
        return ResourceKey.create(Registries.RECIPE, Identifier.withDefaultNamespace(name));
    }

    private static net.minecraft.world.level.block.state.BlockState block(String path) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(Shapes.id(path)).defaultBlockState();
    }

    // ---- pictures of the shapes -----------------------------------------------------------------

    private void gallery() {
        String[] sources = {"oak", "stone_brick", "sandstone", "cut_copper", "quartz"};
        for (int row = 0; row < sources.length; row++) {
            int z = 14 + row * 2;
            command("setblock -5 -60 %d joinery:vertical_slab/minecraft/%s_slab[facing=north]".formatted(z, sources[row]));
            command("setblock -3 -60 %d joinery:step/minecraft/%s_stairs[facing=south,half=bottom]".formatted(z, sources[row]));
            command("setblock -1 -60 %d joinery:step/minecraft/%s_stairs[facing=west,half=top]".formatted(z, sources[row]));
            command("setblock 1 -60 %d joinery:vertical_stairs/minecraft/%s_stairs[facing=south]".formatted(z, sources[row]));
            command("setblock 3 -60 %d joinery:vertical_step/minecraft/%s_stairs[facing=east]".formatted(z, sources[row]));
            command("setblock 5 -60 %d minecraft:%s_stairs".formatted(z, sources[row]));
        }
        stand(0.5, -56, 9.5, 0, 35);
        game.getConnection().waitForChunksRender();
        picture("shapes");
    }

    // ---- the shape wheel and strip --------------------------------------------------------------

    private void wheel() {
        stand(0.5, -60, 0.5, 0, 20);
        give("minecraft:stone_bricks", 10);
        context.getInput().holdKey(InputConstants.KEY_V);
        context.waitTicks(5);
        double scale = context.computeOnClient(client -> (double) client.getWindow().getGuiScale());
        int width = context.computeOnClient(client -> client.getWindow().getGuiScaledWidth());
        int height = context.computeOnClient(client -> client.getWindow().getGuiScaledHeight());
        // The second of eight shapes lies up and to the right.
        context.getInput().setCursorPos((width / 2.0 + 45) * scale, ((height - 32) / 2.0 - 45) * scale);
        context.waitTicks(3);
        picture("wheel");
        context.getInput().releaseKey(InputConstants.KEY_V);
        context.waitTicks(5);
        check("wheel chose stairs", held().is(Items.STONE_BRICK_STAIRS) && held().getCount() == 10, held());

        context.getInput().holdKey(InputConstants.KEY_V);
        context.waitTicks(5);
        context.getInput().scroll(-1);
        context.waitTicks(2);
        context.getInput().scroll(-1);
        context.getInput().scroll(-1);
        context.waitTicks(3);
        picture("strip");
        context.getInput().releaseKey(InputConstants.KEY_V);
        context.waitTicks(5);
        check("a generated shape has a readable name", held().getHoverName().getString().equals("Vertical Stone Brick Slab"),
                held().getHoverName().getString());
        check("strip stepped three on from stairs", held().is(Shapes.familyOf(Items.STONE_BRICKS).get(ShapeKind.VERTICAL_SLAB)), held());
        context.runOnClient(client -> client.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(client.player)));
        context.waitTicks(5);
        picture("inventory-item");
        context.setScreen(() -> null);
    }

    // ---- several blocks in one space ------------------------------------------------------------

    private void sharing() {
        command("setblock 0 -61 3 stone");
        stand(0.5, -60, 1.2, 0, 30);
        give("minecraft:lantern", 8);

        // Without the key a click stays vanilla: one lantern, in the middle.
        click(0.5, -60, 3.5);
        check("plain click places a normal lantern", cell() == null && hostIs(Blocks.LANTERN), describe());
        command("setblock 0 -60 3 air");

        context.getInput().holdKey(InputConstants.KEY_LALT);
        look(0.25, -60, 3.25);
        context.waitTicks(3);
        picture("ghost");
        // The far spots first; a near lantern would be in the way of them.
        for (double[] at : new double[][] {{0.25, 3.75}, {0.75, 3.75}, {0.25, 3.25}, {0.75, 3.25}}) {
            click(at[0], -60, at[1]);
        }
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        context.waitTicks(5);
        check("four lanterns in one space", cell() != null && cell().parts().size() == 3, describe());
        check("client agrees", context.computeOnClient(client -> {
            Cell mine = CellLevel.of(client.level).get(TABLE);
            return mine != null && mine.parts().size() == 3;
        }), "");
        check("four lanterns used", held().getCount() == 3, held());
        picture("four-lanterns");

        // Mine the far left one; the other three stay where they are. The player faces south, so left is east.
        List<Piece> before = pieces();
        look(0.75, -59.85, 3.15);
        context.waitTicks(2);
        picture("piece-outline");
        mine();
        List<Piece> after = pieces();
        check("mining takes exactly one piece", after.size() == 3 && before.containsAll(after), before + " -> " + after);

        mineAll();
        check("mining the rest empties the space", cell() == null && hostIs(Blocks.AIR), describe());
        check("no light left behind", game.getServer().computeOnServer(server ->
                server.overworld().getBrightness(LightLayer.BLOCK, TABLE)) == 0, "");
        game.getServer().runOnServer(server -> server.overworld().getAllEntities().forEach(entity -> {
            if (entity instanceof net.minecraft.world.entity.item.ItemEntity) {
                entity.discard();
            }
        }));

        // A lantern on a bottom slab, and two materials in one space.
        command("setblock 0 -60 3 oak_slab");
        context.waitTicks(3);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        give("minecraft:lantern", 4);
        click(0.25, -59.5, 3.3);
        check("lantern stands on the slab", has(Blocks.OAK_SLAB) && pieces().stream().anyMatch(piece ->
                piece.state().is(Blocks.LANTERN) && piece.dy() == 8), describe());
        picture("lantern-on-slab");
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jade")) {
            // Jade's box should name what is under the crosshair: the lantern, then the slab it stands on.
            look(0.25, -59.3, 3.3);
            context.waitTicks(10);
            picture("jade-piece");
            look(0.8, -59.5, 3.8);
            context.waitTicks(10);
            picture("jade-host");
        }
        check("its light counts", game.getServer().computeOnServer(server ->
                server.overworld().getBrightness(LightLayer.BLOCK, TABLE)) == 15, "");
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        // Taking the slab away leaves nothing to stand on, so the lantern drops.
        look(0.8, -59.75, 3);
        mine();
        check("lantern falls with its slab", cell() == null && hostIs(Blocks.AIR), describe());

        command("setblock 0 -60 3 oak_slab");
        command("setblock 0 -60 4 stone");
        context.waitTicks(3);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        give("minecraft:stone_slab", 4);
        click(0.5, -59.3, 4);
        check("two slab materials in one space", cell() != null && cell().parts().size() == 1, describe());
        picture("mixed-slab");
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        command("setblock 0 -60 3 air");
        context.waitTicks(3);
        check("the other slab stays when one goes", cell() == null && hostIs(Blocks.STONE_SLAB), describe());
        command("setblock 0 -60 3 air");
        context.waitTicks(3);

        // Two steps look like a slab but stay two pieces. A generated shape needs no key for this.
        give("joinery:step/minecraft/oak_stairs", 4);
        click(0.5, -59.8, 4);
        click(0.5, -60, 3.2);
        check("two steps in one space", cell() != null && cell().parts().size() == 1, describe());
        picture("two-steps");

        // Another four lanterns for the reload check, and a carpet under a fence.
        command("setblock 2 -60 3 oak_fence");
        give("minecraft:red_carpet", 4);
        stand(2.5, -60, 1.2, 0, 30);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(2.5, -59.6, 3.375);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        check("carpet around a fence post", cellAt(new BlockPos(2, -60, 3)) != null, "" + cellAt(new BlockPos(2, -60, 3)));
        picture("carpet-fence");
    }

    private void checkReloaded() {
        context.waitTicks(20);
        check("a small repeater's wait goes on after the world was closed", blockAt(WAITING.east()).contains("lit=true"),
                blockAt(WAITING.east()) + piecesAt(WAITING));
        check("shared space survives a reload", cell() != null && cell().parts().size() == 1, describe());
        check("client has it after a reload", context.computeOnClient(client -> CellLevel.of(client.level).get(TABLE) != null), "");
        picture("reloaded");
        stand(10.5, -60, 0.5, 0, 0);
        context.waitTicks(130);
        check("hung things survive a reload", mounted().size() == 5, mounted());
        check("client has them in place after a reload", context.computeOnClient(client -> hanging(client.level)).equals(
                game.getServer().computeOnServer(server -> hanging(server.overworld()))),
                context.computeOnClient(client -> hanging(client.level)));
        picture("mounts-reloaded");
    }

    /** Builds with what 0.6.0 knows, for that version's jar, and lists the shared spaces the world is left with. */
    private void leaveWorld() throws java.io.IOException {
        openWorld();
        sharing();
        stacks();
        copper();
        coverings();
        posts();
        plants();
        rails();
        redstone();
        smallRedstone();
        smallRedstoneMeetsTheRest();
        footing();
        fencesBesidePosts();
        mounts();
        startWaitBeforeLeaving();
        Files.write(net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("spaces.txt"), spaces());
        game.close();
    }

    /** Opens the world an earlier version left behind with "leave-world": {@code --prop world=} names that run's folder. */
    private void oldWorld() throws java.io.IOException {
        Path earlier = Path.of(System.getProperty("joinery.qa.world"));
        openWorld();
        var save = game.getWorldSave();
        game.close();
        Path target = save.getSaveDirectory();
        try (var saves = Files.list(earlier.resolve("saves"))) {
            Path source = saves.filter(Files::isDirectory).findFirst().orElseThrow();
            org.apache.commons.io.FileUtils.deleteDirectory(target.toFile());
            org.apache.commons.io.FileUtils.copyDirectory(source.toFile(), target.toFile());
        }
        game = save.open();
        game.getConnection().waitForChunksRender();
        List<String> before = Files.readAllLines(earlier.resolve("spaces.txt"));
        List<String> after = spaces();
        List<String> lost = new ArrayList<>(before);
        lost.removeAll(after);
        List<String> added = new ArrayList<>(after);
        added.removeAll(before);
        check("the old world has shared spaces", before.size() > 30, before.size());
        check("every space of an older version is as it was", lost.isEmpty() && added.isEmpty(), "before: " + lost + " now: " + added);
        checkReloaded();
        game.close();
    }

    /** Every shared space around the play-through's places, one line each. */
    private List<String> spaces() {
        return game.getServer().computeOnServer(server -> {
            var level = server.overworld();
            List<String> lines = new ArrayList<>();
            for (int x = -4; x <= 28; x++) {
                for (int z = -4; z <= 4; z++) {
                    level.getChunk(x, z);
                    CellLevel.of(level).forEachIn(new net.minecraft.world.level.ChunkPos(x, z), (pos, cell) ->
                            // Versions before 0.8.0 don't know what a piece lies on.
                            lines.add((pos.toShortString() + " " + cell.pieces(level.getBlockState(pos))).replace(", on=null", "")));
                }
            }
            // The repeater left waiting has gone on by the time the world is looked at again.
            lines.removeIf(line -> line.startsWith(WAITING.toShortString()));
            lines.sort(null);
            return lines;
        });
    }

    // ---- stacking -------------------------------------------------------------------------------

    private void stacks() {
        command("clear @a");
        server(player -> {
            var inventory = player.getInventory();
            inventory.setSelectedSlot(0);
            inventory.setItem(0, new ItemStack(Items.OAK_STAIRS, 10));
            inventory.add(new ItemStack(Items.OAK_SLAB, 60));
            check("a pickup joins the held family stack", inventory.getItem(0).is(Items.OAK_STAIRS)
                    && inventory.getItem(0).getCount() == 64 && inventory.getItem(1).is(Items.OAK_SLAB)
                    && inventory.getItem(1).getCount() == 6, inventory.getItem(0) + ", " + inventory.getItem(1));
            inventory.setItem(9, new ItemStack(Items.OAK_STAIRS, 5));
            ItemStack bundle = new ItemStack(Items.BUNDLE);
            bundle.set(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS, new net.minecraft.world.item.component.BundleContents(List.of(
                    net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(new ItemStack(Items.STONE_STAIRS, 3)),
                    net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(new ItemStack(Items.STONE_SLAB, 4)))));
            inventory.setItem(10, bundle);
            ItemStack box = new ItemStack(Items.SHULKER_BOX);
            box.set(net.minecraft.core.component.DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(
                    List.of(new ItemStack(Items.BRICK_WALL, 30), new ItemStack(Items.BRICK_STAIRS, 40))));
            inventory.setItem(11, box);
            inventory.setItem(40, new ItemStack(Items.OAK_STAIRS, 7));
        });
        command("setblock 0 -60 -2 chest");
        command("item replace block 0 -60 -2 container.0 with minecraft:spruce_stairs 20");
        command("item replace block 0 -60 -2 container.5 with minecraft:spruce_slab 20");
        stand(0.5, -60, 0.5, 180, 30);
        server(player -> player.openMenu((net.minecraft.world.MenuProvider) player.level().getBlockEntity(new BlockPos(0, -60, -2))));
        context.waitTicks(10);
        context.getInput().pressKey(InputConstants.KEY_B);
        context.waitTicks(10);
        picture("to-blocks-chest");
        server(player -> {
            var inventory = player.getInventory();
            check("the held stack is skipped", inventory.getItem(0).is(Items.OAK_STAIRS), inventory.getItem(0));
            check("the offhand is skipped", inventory.getItem(40).is(Items.OAK_STAIRS), inventory.getItem(40));
            check("shapes became one stack of blocks", inventory.getItem(1).is(Items.OAK_PLANKS)
                    && inventory.getItem(1).getCount() == 11 && inventory.getItem(9).isEmpty(), inventory.getItem(1));
            var bundle = inventory.getItem(10).get(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS).itemCopies().toList();
            check("bundle", bundle.size() == 1 && bundle.getFirst().is(Items.STONE) && bundle.getFirst().getCount() == 7, bundle);
            var box = inventory.getItem(11).get(net.minecraft.core.component.DataComponents.CONTAINER).nonEmptyItemCopyStream().toList();
            check("shulker box", box.size() == 2 && box.stream().allMatch(stack -> stack.is(Items.BRICKS))
                    && box.stream().mapToInt(ItemStack::getCount).sum() == 70, box);
            var chest = (net.minecraft.world.Container) player.level().getBlockEntity(new BlockPos(0, -60, -2));
            check("open chest", chest.getItem(0).is(Items.SPRUCE_PLANKS) && chest.getItem(0).getCount() == 40
                    && chest.getItem(5).isEmpty(), chest.getItem(0));
            player.closeContainer();
        });
        context.waitTicks(5);
    }

    // ---- copper ---------------------------------------------------------------------------------

    private void copper() {
        command("clear @a");
        command("setblock 0 -60 3 air");
        command("setblock 0 -60 4 air");
        command("setblock 0 -60 3 joinery:vertical_slab/minecraft/cut_copper_slab[facing=south]");
        stand(0.5, -60, 1.2, 0, 30);
        give("minecraft:honeycomb", 4);
        click(0.5, -59.5, 3.5);
        check("honeycomb waxes a shape", hostIs(shape("vertical_slab/minecraft/waxed_cut_copper_slab")) && held().getCount() == 3, describe() + held());
        give("minecraft:iron_axe", 1);
        click(0.5, -59.5, 3.5);
        check("an axe takes the wax off", hostIs(shape("vertical_slab/minecraft/cut_copper_slab")), describe());
        age();
        check("a shape ages", hostIs(shape("vertical_slab/minecraft/exposed_cut_copper_slab")), describe());
        click(0.5, -59.5, 3.5);
        check("an axe scrapes it", hostIs(shape("vertical_slab/minecraft/cut_copper_slab")), describe());
        check("it keeps facing the same way", pieces().getFirst().state().toString().contains("facing=south"), describe());

        // Copper above oak: the oak is the host, so the copper is a piece the game itself never ticks.
        command("setblock 0 -60 3 oak_slab");
        command("setblock 0 -60 4 stone");
        context.waitTicks(3);
        give("minecraft:cut_copper_slab", 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(0.5, -59.3, 4);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        check("copper shares with oak", cell() != null && has(Blocks.CUT_COPPER_SLAB.weathering().unaffected()), describe());
        command("gamerule random_tick_speed 4096");
        for (int round = 0; round < 60 && has(Blocks.CUT_COPPER_SLAB.weathering().unaffected()); round++) {
            context.waitTicks(20);
        }
        command("gamerule random_tick_speed 0");
        check("a copper piece ages", cell() != null && !has(Blocks.CUT_COPPER_SLAB.weathering().unaffected()) && hostIs(Blocks.OAK_SLAB), describe());
        give("minecraft:honeycomb", 4);
        click(0.5, -59.3, 3);
        check("honeycomb waxes the piece aimed at", cell() != null && describe().contains("waxed") && has(Blocks.OAK_SLAB)
                && held().getCount() == 3, describe() + held());
        picture("copper-piece");

        // A host that becomes another block this way keeps its space.
        command("setblock 0 -60 3 air");
        command("setblock 0 -60 3 cut_copper_slab");
        context.waitTicks(3);
        give("minecraft:oak_slab", 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(0.5, -59.3, 4);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        check("oak shares with copper", cell() != null && has(Blocks.OAK_SLAB), describe());
        give("minecraft:honeycomb", 4);
        click(0.5, -59.8, 3);
        check("waxing the copper keeps the space", cell() != null && has(Blocks.OAK_SLAB) && describe().contains("waxed"), describe());
        command("setblock 0 -60 3 air");
        command("setblock 0 -60 4 air");
        context.waitTicks(3);
        game.getServer().runOnServer(server -> server.overworld().getAllEntities().forEach(entity -> {
            if (entity instanceof net.minecraft.world.entity.item.ItemEntity) {
                entity.discard();
            }
        }));
        // What the reload check looks for.
        command("setblock 0 -60 3 oak_slab");
        command("setblock 0 -60 4 stone");
        context.waitTicks(3);
        give("minecraft:stone_slab", 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(0.5, -59.3, 4);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
    }

    private void age() {
        game.getServer().runOnServer(server -> {
            var level = server.overworld();
            var before = level.getBlockState(TABLE).getBlock();
            for (int tick = 0; tick < 5000 && level.getBlockState(TABLE).is(before); tick++) {
                level.getBlockState(TABLE).randomTick(level, TABLE, level.getRandom());
            }
        });
        context.waitTicks(3);
    }

    private static net.minecraft.world.level.block.Block shape(String path) {
        return block(path).getBlock();
    }

    private boolean has(net.minecraft.world.level.block.Block block) {
        return pieces().stream().anyMatch(piece -> piece.state().is(block));
    }

    // ---- frames and paintings off the grid ------------------------------------------------------

    private void mounts() {
        command("clear @a");
        stand(10.5, -60, 1.0, 0, 0);
        command("fill 8 -60 4 13 -56 4 smooth_stone");
        command("fill 8 -57 0 13 -57 3 smooth_stone");
        command("setblock 8 -60 2 oak_slab");
        context.waitTicks(10);

        give("minecraft:item_frame", 10);
        click(12.5, -58.5, 4);
        check("a plain click hangs a vanilla frame", mounted().isEmpty() && hangingCount() == 1, hangingOnServer());

        context.getInput().holdKey(InputConstants.KEY_LALT);
        look(9.25, -59.0, 4);
        context.waitTicks(3);
        picture("frame-ghost");
        click(9.25, -59.0, 4);
        check("a frame between four blocks", mountedAt(9.25, -59.0, 4 - 1 / 32.0), mounted());
        click(9.3, -58.9, 4);
        check("not over another frame", mounted().size() == 1, mounted());
        click(8.5, -59.5, 2.5);
        check("a frame on a slab", mountedAt(8.5, -59.5 + 1 / 32.0, 2.5), mounted());

        give("minecraft:painting[painting/variant=\"minecraft:wanderer\"]", 10);
        click(10.5, -58.75, 4);
        check("a painting off the grid", mountedAt(10.5, -58.75, 4 - 1 / 32.0), mounted());
        click(10.75, -60, 2.6);
        check("a painting on the floor", mountedAt(10.75, -60 + 1 / 32.0, 2.5), mounted());
        click(10.5, -57, 2.5);
        check("a painting on the ceiling", mountedAt(10.5, -57 - 1 / 32.0, 2.5), mounted());
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        context.waitTicks(5);
        check("the client has them where the server has them", context.computeOnClient(client -> hanging(client.level)).equals(hangingOnServer()),
                context.computeOnClient(client -> hanging(client.level)));
        stand(10.5, -60, 0.5, 0, 0);
        picture("mounts-wall");
        look(10.6, -60, 2.4);
        picture("painting-floor");
        look(10.5, -57, 2.4);
        picture("painting-ceiling");

        // They hold on, and one whose surface goes falls off.
        context.waitTicks(130);
        check("they stay up", mounted().size() == 5 && hangingCount() == 6, hangingOnServer());
        blocksBesideHangings();
        command("setblock 9 -60 4 air");
        command("setblock 8 -60 2 air");
        context.waitTicks(130);
        check("a frame falls when its slab goes", mounted().size() == 4, mounted());
        command("setblock 9 -60 4 smooth_stone");
        command("setblock 8 -60 2 oak_slab");
        context.getInput().holdKey(InputConstants.KEY_LALT);
        give("minecraft:glow_item_frame", 3);
        stand(10.5, -60, 1.0, 0, 0);
        click(8.5, -59.5, 2.5);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        check("a glowing frame too", mounted().size() == 5 && held().getCount() == 2, mounted() + " " + held());
        paintingSizes();
        invisibleFrames();
    }

    /** Blocks put beside things that hang: only one put right where a frame is knocks it off. */
    private void blocksBesideHangings() {
        int before = hangingCount();
        // A chest against the wall in front of the painting there, one beside the painting on the floor, and a block
        // that reaches an eighth over the edge of the frame between four blocks.
        command("setblock 10 -59 3 chest");
        command("setblock 9 -60 2 chest");
        command("setblock 8 -59 3 smooth_stone");
        context.waitTicks(130);
        check("hung things stay when blocks are put beside them", hangingCount() == before, hangingOnServer());
        click(10.5, -58.6, 3.0625);
        context.waitTicks(20);
        boolean opened = context.computeOnClient(client -> client.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen);
        context.runOnClient(client -> client.player.closeContainer());
        context.waitTicks(130);
        check("paintings stay when a chest beside them opens", opened && hangingCount() == before, opened + " " + hangingOnServer());
        command("setblock 12 -59 3 smooth_stone");
        context.waitTicks(130);
        check("a block put where a frame hangs knocks it off", hangingCount() == before - 1, hangingOnServer());
        command("setblock 10 -59 3 air");
        command("setblock 9 -60 2 air");
        command("setblock 8 -59 3 air");
        command("setblock 12 -59 3 air");
    }

    // ---- painting sizes and invisible frames ----------------------------------------------------

    private static final String HANGING_ROUND_AREA = "x=15,y=-61,z=0,dx=5,dy=7,dz=5";

    private void paintingSizes() {
        command("fill 15 -60 4 19 -56 4 smooth_stone");
        stand(17.5, -60, 1.0, 0, 0);
        give("minecraft:painting", 10);
        List<PaintingSize> sizes = game.getServer().computeOnServer(server -> PaintingSize.all(server.overworld()));
        PaintingSize third = sizes.get(2);

        context.getInput().holdKey(InputConstants.KEY_V);
        context.waitTicks(5);
        check("the shape key opens the painting sizes",
                context.computeOnClient(client -> client.gui.screen() instanceof com.thenathe.joinery.client.ShapeWheelScreen), sizes);
        // Auto comes first, so three steps on is the third size.
        for (int step = 0; step < 3; step++) {
            context.getInput().scroll(-1);
            context.waitTicks(2);
        }
        picture("painting-sizes");
        context.getInput().releaseKey(InputConstants.KEY_V);
        context.waitTicks(5);
        check("the strip chose a painting size", third.equals(chosenSize()), chosenSize() + " of " + sizes);

        click(17.5, -58.5, 4);
        check("a painting of that size on the grid", paintingSizesHung().equals(List.of(third)), paintingSizesHung());
        context.getInput().holdKey(InputConstants.KEY_LALT);
        look(17.0, -56.75, 4);
        context.waitTicks(3);
        picture("painting-size-ghost");
        click(17.0, -56.75, 4);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        check("a painting of that size off the grid", paintingSizesHung().equals(List.of(third, third)), paintingSizesHung());

        context.getInput().holdKey(InputConstants.KEY_V);
        context.waitTicks(5);
        for (int step = 0; step < 3; step++) {
            context.getInput().scroll(1);
            context.waitTicks(2);
        }
        context.getInput().releaseKey(InputConstants.KEY_V);
        context.waitTicks(5);
        check("auto can be chosen again", chosenSize() == null, chosenSize());

        command("kill @e[type=minecraft:painting," + HANGING_ROUND_AREA + "]");
        context.waitTicks(5);
        // The always-on ghost also shows where a painting hung the ordinary way goes.
        context.runOnClient(client -> com.thenathe.joinery.client.ClientConfig.get().ghostMounts = com.thenathe.joinery.client.GhostWhen.ALWAYS);
        look(17.5, -58.5, 4);
        context.waitTicks(3);
        var face = context.computeOnClient(client -> com.thenathe.joinery.client.MountGhost.outline());
        check("left to the game, an ordinary painting is outlined as the face it is hung on",
                face != null && Math.abs(face.getXsize() - 1) < 1.0E-6 && Math.abs(face.getYsize() - 1) < 1.0E-6, face);
        context.runOnClient(client -> net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                new PaintingSizes.Choose(java.util.Optional.of(third))));
        context.waitTicks(10);
        var sized = context.computeOnClient(client -> com.thenathe.joinery.client.MountGhost.outline());
        check("with a size picked, it is outlined at that size", sized != null && Math.abs(sized.getXsize() - third.width()) < 1.0E-6
                && Math.abs(sized.getYsize() - third.height()) < 1.0E-6, sized + " for " + third);
        picture("painting-ordinary-ghost");
        context.runOnClient(client -> {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new PaintingSizes.Choose(java.util.Optional.empty()));
            com.thenathe.joinery.client.ClientConfig.get().ghostMounts = com.thenathe.joinery.client.GhostWhen.PLACING;
        });
        context.waitTicks(10);
    }

    private PaintingSize chosenSize() {
        return game.getServer().computeOnServer(server -> PaintingSizes.chosen(server.getPlayerList().getPlayers().getFirst()));
    }

    private List<PaintingSize> paintingSizesHung() {
        return game.getServer().computeOnServer(server -> server.overworld().getEntitiesOfClass(
                net.minecraft.world.entity.decoration.painting.Painting.class, new net.minecraft.world.phys.AABB(15, -61, 0, 20, -54, 5))
                .stream().map(painting -> PaintingSize.of(painting.getVariant())).toList());
    }

    private void invisibleFrames() {
        stand(18.5, -60, 2.0, 0, 0);
        give("minecraft:item_frame", 1);
        click(18.5, -58.5, 4);
        command("item replace entity @a weapon.mainhand with air");
        context.getInput().holdKey(options -> options.keyShift);
        context.waitTicks(8);
        click(18.5, -58.5, 3.97);
        check("sneak and use alone leaves a frame as it is", framesHidden().equals(List.of(false)), framesHidden());

        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(18.5, -58.5, 3.97);
        context.waitTicks(5);
        check("sneak and use with shared placing hides a frame", framesHidden().equals(List.of(true)), framesHidden());
        check("the client hears that it is hidden", context.computeOnClient(client -> client.level.getEntitiesOfClass(
                net.minecraft.world.entity.decoration.ItemFrame.class, new net.minecraft.world.phys.AABB(15, -61, 0, 20, -54, 5))
                .stream().allMatch(net.minecraft.world.entity.Entity::isInvisible)), framesHidden());
        picture("invisible-frame-outline");
        click(18.5, -58.5, 3.97);
        check("and shows it again", framesHidden().equals(List.of(false)), framesHidden());
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        context.getInput().releaseKey(options -> options.keyShift);
        context.waitTicks(8);
        command("kill @e[type=minecraft:item_frame," + HANGING_ROUND_AREA + "]");
        command("kill @e[type=minecraft:item," + HANGING_ROUND_AREA + "]");
    }

    private List<Boolean> framesHidden() {
        return game.getServer().computeOnServer(server -> server.overworld().getEntitiesOfClass(
                net.minecraft.world.entity.decoration.ItemFrame.class, new net.minecraft.world.phys.AABB(15, -61, 0, 20, -54, 5))
                .stream().map(net.minecraft.world.entity.Entity::isInvisible).toList());
    }

    private static List<String> hanging(net.minecraft.world.level.Level level) {
        return level.getEntitiesOfClass(net.minecraft.world.entity.decoration.HangingEntity.class, new net.minecraft.world.phys.AABB(0, -64, -8, 20, -50, 12))
                .stream().map(entity -> entity.getType().toShortString() + entity.getBoundingBox()).sorted().toList();
    }

    private List<String> hangingOnServer() {
        return game.getServer().computeOnServer(server -> hanging(server.overworld()));
    }

    private int hangingCount() {
        return hangingOnServer().size();
    }

    private List<net.minecraft.world.phys.Vec3> mounted() {
        return game.getServer().computeOnServer(server -> server.overworld().getEntitiesOfClass(
                net.minecraft.world.entity.decoration.HangingEntity.class, new net.minecraft.world.phys.AABB(0, -64, -8, 20, -50, 12),
                entity -> com.thenathe.joinery.mounts.Mounts.of(entity) != null).stream().map(entity -> entity.getBoundingBox().getCenter()).toList());
    }

    private boolean mountedAt(double x, double y, double z) {
        return mounted().stream().anyMatch(at -> at.distanceTo(new net.minecraft.world.phys.Vec3(x, y, z)) < 0.001);
    }

    // ---- what LiteLights makes of shared spaces, for its brief -----------------------------------

    private void withLiteLights() {
        command("fill -8 -61 -8 -2 -61 -2 stone");
        command("setblock -5 -60 -5 oak_slab");
        command("setblock -3 -60 -5 stone_slab");
        stand(-4.5, -60, -6.9, 0, 30);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        give("minecraft:lantern", 4);
        click(-4.75, -59.5, -4.7);
        stand(-6.5, -60, -6.9, 0, 30);
        for (double[] at : new double[][] {{-6.75, -4.25}, {-6.25, -4.25}, {-6.75, -4.75}, {-6.25, -4.75}}) {
            click(at[0], -60, at[1]);
        }
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        command("clear @a");
        command("time set 1500");
        stand(-4.5, -58, -8.5, 0, 35);
        context.waitTicks(60);
        picture("litelights-shadows");
        command("time set noon");
        command("fillbiome -16 -64 -16 16 -40 16 snowy_plains");
        command("weather rain");
        context.waitTicks(1600);
        picture("litelights-snow");
        command("weather clear");
    }

    // ---- settings -------------------------------------------------------------------------------

    private void settings() {
        context.setScreen(() -> com.thenathe.joinery.client.JoinerySettings.create(null));
        context.waitTicks(5);
        picture("settings-placing");
        press(widget -> widget.getMessage().getString().equals("Shapes"));
        picture("settings-shapes");
        press(widget -> widget.getMessage().getString().equals("World"));
        picture("settings-world");
        press(com.thenathe.joinery.client.settings.ToggleSwitch.class::isInstance);
        context.runOnClient(client -> client.gui.screen().onClose());
        context.waitTicks(10);
        check("the screen changes the server's rules", !com.thenathe.joinery.config.ServerSettings.get().sharedSpaces
                && !com.thenathe.joinery.config.ServerSettings.received().sharedSpaces, com.thenathe.joinery.config.ServerSettings.get().toJson());
        command("setblock 2 -60 5 stone");
        stand(2.5, -60, 3.2, 0, 30);
        give("minecraft:lantern", 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(2.25, -59, 5.25);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        check("no sharing while it is off", cellAt(new BlockPos(2, -59, 5)) == null
                && game.getServer().computeOnServer(server -> server.overworld().getBlockState(new BlockPos(2, -59, 5)).is(Blocks.LANTERN)), "");
    }

    private void press(java.util.function.Predicate<net.minecraft.client.gui.components.AbstractWidget> wanted) {
        double[] at = context.computeOnClient(client -> {
            var widget = client.gui.screen().children().stream()
                    .filter(net.minecraft.client.gui.components.AbstractWidget.class::isInstance)
                    .map(net.minecraft.client.gui.components.AbstractWidget.class::cast).filter(wanted).findFirst().orElseThrow();
            double scale = client.getWindow().getGuiScale();
            return new double[] {(widget.getX() + widget.getWidth() / 2.0) * scale, (widget.getY() + widget.getHeight() / 2.0) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTicks(2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(5);
    }

    // ---- helpers --------------------------------------------------------------------------------

    /** A carpet goes under whatever leaves the floor free, also under blocks that can't share otherwise. */
    private void coverings() {
        String[] hosts = {"oak_slab[type=top]", "oak_stairs[half=top,facing=south]",
                "joinery:vertical_stairs/minecraft/oak_stairs[facing=south]", "scaffolding", "red_bed[part=foot,facing=south]",
                "oak_slab"};
        String[] names = {"a top slab", "upside-down stairs", "a corner piece", "scaffolding", "a bed", "a bottom slab"};
        for (int index = 0; index < hosts.length; index++) {
            int x = 20 + index;
            BlockPos pos = new BlockPos(x, -60, 3);
            if (hosts[index].startsWith("red_bed")) {
                command("setblock %d -60 4 red_bed[part=head,facing=south]".formatted(x));
            }
            command("setblock %d -60 3 %s".formatted(x, hosts[index]));
            give("minecraft:red_carpet", 4);
            stand(x + 0.5, -60, 1.2, 0, 30);
            context.getInput().holdKey(InputConstants.KEY_LALT);
            if (hosts[index].startsWith("red_bed")) {
                click(x + 0.5, -59.44, 3.5);
            } else if (hosts[index].equals("oak_slab")) {
                click(x + 0.5, -59.5, 3.3);
            } else {
                click(x + 0.3, -60, 3.15);
            }
            context.getInput().releaseKey(InputConstants.KEY_LALT);
            List<Piece> pieces = piecesAt(pos);
            boolean onSlab = hosts[index].equals("oak_slab");
            check("carpet with " + names[index], pieces.size() == 2 && !pieces.getFirst().state().toString().contains("red_carpet")
                    && pieces.get(1).state().toString().contains("red_carpet") && pieces.get(1).dy() == (onSlab ? 8 : 0), pieces);
        }
        stand(22.5, -60, 0.5, 0, 25);
        picture("carpets");
        // Mining the carpet leaves the bed a bed.
        stand(24.5, -60, 1.2, 0, 30);
        look(24.5, -59.97, 3.02);
        context.getInput().holdKey(options -> options.keyAttack);
        context.waitTicks(30);
        context.getInput().releaseKey(options -> options.keyAttack);
        context.waitTicks(8);
        List<Piece> bed = piecesAt(new BlockPos(24, -60, 3));
        check("mining the carpet keeps the bed", bed.size() == 1 && bed.getFirst().state().toString().contains("red_bed"), bed);
    }

    /** Fences in the quarters of a space are posts, whatever stands beside the space, and four is the most. */
    private void posts() {
        BlockPos pos = new BlockPos(27, -60, 3);
        command("setblock 28 -60 3 oak_fence");
        give("minecraft:oak_fence", 8);
        stand(27.5, -60, 1.2, 0, 30);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        for (double[] at : new double[][] {{0.25, 3.75}, {0.75, 3.75}, {0.25, 3.25}, {0.75, 3.25}}) {
            click(27 + at[0], -60, at[1]);
        }
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        List<Piece> pieces = piecesAt(pos);
        check("four fence posts in the quarters", pieces.size() == 4 && pieces.stream().allMatch(piece ->
                piece.dx() != 0 && piece.dz() != 0 && !piece.state().toString().contains("true")), pieces);
        picture("fence-posts");

        // A fence placed the normal way stands in the middle; it moves to a quarter for the next one.
        BlockPos second = new BlockPos(30, -60, 3);
        command("setblock 30 -60 3 oak_fence");
        give("minecraft:oak_fence", 8);
        stand(30.5, -60, 1.2, 0, 30);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        for (double[] at : new double[][] {{0.25, 3.8}, {0.75, 3.8}, {0.2, 3.2}, {0.8, 3.2}, {0.2, 3.25}}) {
            click(30 + at[0], -60, at[1]);
        }
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        List<Piece> around = piecesAt(second);
        check("never a fifth post", around.size() == 4 && around.stream().allMatch(Piece::isMoved), around);
    }

    /** Posts half a block apart share a rail, across spaces too, and an ordinary fence beside them joins on. */
    private void rails() {
        command("setblock 45 -60 3 oak_fence");
        give("minecraft:oak_fence", 16);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        for (int x = 43; x <= 44; x++) {
            stand(x + 0.5, -60, 1.2, 0, 30);
            for (double[] at : new double[][] {{0.25, 3.75}, {0.75, 3.75}, {0.25, 3.25}, {0.75, 3.25}}) {
                click(x + at[0], -60, at[1]);
            }
        }
        // A single post beside an ordinary fence, on the far side of it.
        command("setblock 47 -60 3 oak_fence");
        stand(46.5, -60, 1.2, 0, 30);
        click(46.75, -60, 3.75);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        check("eight posts in two spaces", piecesAt(new BlockPos(43, -60, 3)).size() == 4 && piecesAt(new BlockPos(44, -60, 3)).size() == 4, "");
        String fence = game.getServer().computeOnServer(server -> server.overworld().getBlockState(new BlockPos(45, -60, 3)).toString());
        check("the fence beside them holds out an arm to the posts", fence.contains("west=true"), fence);
        String lone = game.getServer().computeOnServer(server -> server.overworld().getBlockState(new BlockPos(47, -60, 3)).toString());
        check("and to a single post on its side", lone.contains("west=true"), lone);
        stand(44.5, -58.5, 0.8, 0, 50);
        picture("rails");
        stand(46.5, -58.8, 1.6, 0, 60);
        picture("rail-to-fence");

        // End rods in the quarters, and a carpet under a bed, up close.
        give("minecraft:end_rod", 8);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        stand(49.5, -60, 1.2, 0, 30);
        for (double[] at : new double[][] {{0.25, 3.75}, {0.75, 3.75}, {0.25, 3.25}, {0.75, 3.25}}) {
            click(49 + at[0], -60, at[1]);
        }
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        give("minecraft:red_carpet", 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(49.5, -60, 3.5);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        check("a carpet around four end rods", piecesAt(new BlockPos(49, -60, 3)).size() == 5, piecesAt(new BlockPos(49, -60, 3)));
        stand(49.5, -59.6, 2.2, 0, 35);
        picture("end-rods");
        command("setblock 24 -60 3 red_bed[part=foot,facing=south]");
        give("minecraft:red_carpet", 4);
        stand(24.5, -60, 1.2, 0, 30);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(24.5, -59.44, 3.5);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        stand(23.9, -60.9, 2.4, -20, 20);
        picture("bed-feet");
    }

    /** Levers and buttons work beside other pieces, and dust shares a space as the block in the world. */
    private void redstone() {
        // Full-size dust in a shared space; the small kind has its own checks below.
        context.runOnClient(client -> com.thenathe.joinery.client.ClientConfig.get().smallRedstone = false);
        for (int x : new int[] {52, 54}) {
            boolean lever = x == 52;
            BlockPos lamp = new BlockPos(x, -61, 3);
            command("setblock %d -61 3 redstone_lamp".formatted(x));
            stand(x + 0.5, -60, 1.2, 0, 30);
            context.getInput().holdKey(InputConstants.KEY_LALT);
            give("minecraft:lantern", 2);
            click(x + 0.75, -60, 3.75);
            give(lever ? "minecraft:lever" : "minecraft:stone_button", 2);
            click(x + 0.25, -60, 3.25);
            context.getInput().releaseKey(InputConstants.KEY_LALT);
            List<Piece> pieces = piecesAt(new BlockPos(x, -60, 3));
            String name = lever ? "lever" : "button";
            check("a " + name + " beside a lantern", pieces.size() == 2 && pieces.getFirst().state().is(Blocks.LANTERN), pieces);
            command("item replace entity @a weapon.mainhand with air");
            context.waitTicks(3);
            click(x + 0.25, -59.9, 3.25);
            check("the " + name + " powers the lamp under it", blockAt(lamp).contains("lit=true"), blockAt(lamp) + piecesAt(new BlockPos(x, -60, 3)));
            if (lever) {
                click(x + 0.25, -59.9, 3.25);
            } else {
                context.waitTicks(40);
            }
            check("and lets go of it", blockAt(lamp).contains("lit=false") && piecesAt(new BlockPos(x, -60, 3)).size() == 2,
                    blockAt(lamp) + piecesAt(new BlockPos(x, -60, 3)));
        }

        // Dust on a slab in the same space carries power from a block on one side to a lamp on the other.
        BlockPos onSlab = new BlockPos(57, -60, 3);
        command("setblock 57 -60 3 oak_slab");
        command("setblock 58 -60 3 redstone_lamp");
        give("minecraft:redstone", 4);
        stand(57.5, -60, 1.2, 0, 30);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(57.5, -59.5, 3.4);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        List<Piece> dust = piecesAt(onSlab);
        check("dust on a slab in one space", dust.size() == 2 && dust.getFirst().state().is(Blocks.REDSTONE_WIRE) && dust.getFirst().dy() == 8, dust);
        command("setblock 56 -60 3 redstone_block");
        context.waitTicks(6);
        check("it carries power to a lamp", blockAt(new BlockPos(58, -60, 3)).contains("lit=true") && blockAt(onSlab).contains("power=15"),
                blockAt(onSlab) + blockAt(new BlockPos(58, -60, 3)));
        picture("dust-on-slab");

        // A lever in the same space as dust powers that dust.
        BlockPos both = new BlockPos(60, -60, 3);
        command("setblock 60 -61 3 stone");
        stand(60.5, -60, 1.2, 0, 30);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        give("minecraft:redstone", 2);
        click(60.5, -60, 3.5);
        give("minecraft:lever", 2);
        click(60.25, -60, 3.25);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        command("item replace entity @a weapon.mainhand with air");
        context.waitTicks(3);
        click(60.25, -59.9, 3.25);
        check("a lever powers the dust in its own space", piecesAt(both).size() == 2 && blockAt(both).contains("power=15"),
                blockAt(both) + piecesAt(both));

        // With the world rule off, redstone only places the vanilla way.
        game.getServer().runOnServer(server -> com.thenathe.joinery.config.ServerSettings.get().redstonePieces = false);
        command("setblock 62 -61 3 stone");
        command("setblock 62 -60 3 lantern");
        give("minecraft:lever", 2);
        stand(62.5, -60, 1.2, 0, 30);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(62.25, -60, 3.25);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        check("no redstone in shared spaces while the rule is off", piecesAt(new BlockPos(62, -60, 3)).size() == 1, piecesAt(new BlockPos(62, -60, 3)));
        game.getServer().runOnServer(server -> com.thenathe.joinery.config.ServerSettings.get().redstonePieces = true);
        context.runOnClient(client -> com.thenathe.joinery.client.ClientConfig.get().smallRedstone = true);
    }

    /** Places the held block into the quarter of the floor that holds the given point. */
    private void placeSmall(String item, double x, double z) {
        give(item, 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(x, -60, z);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
    }

    List<Piece> smallAt(BlockPos pos) {
        return piecesAt(pos).stream().filter(com.thenathe.joinery.cells.Mini::is).toList();
    }

    private boolean lit(int x) {
        return blockAt(new BlockPos(x, -60, 3)).contains("lit=true");
    }

    private void smallRedstone() {
        command("fill 67 -61 1 92 -61 6 stone");

        // A line of two quarters between full-size dust and a lamp.
        BlockPos line = new BlockPos(70, -60, 3);
        command("setblock 69 -60 3 redstone_wire");
        command("setblock 71 -60 3 redstone_lamp");
        stand(70.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 70.25, 3.25);
        placeSmall("minecraft:redstone", 70.75, 3.25);
        check("small dust goes into the quarters aimed at", smallAt(line).size() == 2
                && blockAt(line).contains("redstone_port") && smallAt(line).stream().allMatch(piece -> piece.dz() == -4), piecesAt(line));
        command("setblock 68 -60 3 redstone_block");
        context.waitTicks(6);
        check("full-size dust powers a small line, which lights a lamp at the edge of its space",
                lit(71) && smallAt(line).stream().map(Piece::data).sorted().toList().equals(List.of(27, 28)),
                blockAt(new BlockPos(71, -60, 3)) + smallAt(line));
        picture("small-line");
        command("setblock 68 -60 3 air");
        context.waitTicks(6);
        check("and goes dark with it", !lit(71) && smallAt(line).stream().allMatch(piece -> piece.data() == 0), smallAt(line));
        command("setblock 70 -59 3 redstone_block");
        context.waitTicks(6);
        check("a small line powers full-size dust beside its space", blockAt(new BlockPos(69, -60, 3)).contains("power=15") && lit(71),
                blockAt(new BlockPos(69, -60, 3)) + smallAt(line));
        command("setblock 70 -59 3 air");
        context.waitTicks(10);
        check("and both go dark again", blockAt(new BlockPos(69, -60, 3)).contains("power=0") && !lit(71)
                && smallAt(line).stream().allMatch(piece -> piece.data() == 0), blockAt(new BlockPos(69, -60, 3)) + smallAt(line));

        // A lever in the same space powers the line beside it.
        BlockPos switched = new BlockPos(74, -60, 3);
        command("setblock 75 -60 3 redstone_lamp");
        stand(74.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 74.25, 3.25);
        placeSmall("minecraft:redstone", 74.75, 3.25);
        placeSmall("minecraft:lever", 74.25, 3.75);
        command("item replace entity @a weapon.mainhand with air");
        context.waitTicks(3);
        click(74.25, -59.9, 3.75);
        context.waitTicks(4);
        // Both quarters are at full strength: the lever also powers the block it stands on, and that the dust on it.
        check("a lever powers the small dust beside it", lit(75) && piecesAt(switched).size() == 4
                && smallAt(switched).stream().allMatch(piece -> piece.data() == 30), piecesAt(switched));
        click(74.25, -59.9, 3.75);
        context.waitTicks(4);
        check("and lets go of it", !lit(75) && smallAt(switched).stream().allMatch(piece -> piece.data() == 0), piecesAt(switched));

        // A small repeater, set to its longest delay, between a block of redstone and a small line.
        BlockPos delayed = new BlockPos(78, -60, 3);
        command("setblock 79 -60 3 redstone_lamp");
        stand(76.5, -60, 3.5, -90, 30);
        placeSmall("minecraft:repeater", 78.25, 3.25);
        placeSmall("minecraft:redstone", 78.75, 3.25);
        command("item replace entity @a weapon.mainhand with air");
        context.waitTicks(3);
        for (int clicks = 0; clicks < 3; clicks++) {
            click(78.25, -59.95, 3.25);
        }
        check("a small repeater faces the way it was placed and takes a delay by clicking",
                smallAt(delayed).stream().anyMatch(piece -> piece.state().toString().contains("repeater")
                        && piece.state().toString().contains("delay=4") && piece.state().toString().contains("facing=west")),
                piecesAt(delayed));
        command("setblock 77 -60 3 redstone_block");
        context.waitTicks(4);
        boolean early = lit(79);
        context.waitTicks(10);
        check("a small repeater passes its signal on after its delay", !early && lit(79), early + " " + piecesAt(delayed));

        // A second small repeater pointing into its side locks it: it keeps its signal when the input goes.
        stand(78.5, -60, 5.5, 180, 30);
        placeSmall("minecraft:repeater", 78.25, 3.75);
        command("setblock 78 -60 4 redstone_block");
        context.waitTicks(6);
        command("setblock 77 -60 3 air");
        context.waitTicks(14);
        check("a small repeater is locked by one pointing into its side", lit(79)
                && smallAt(delayed).stream().anyMatch(piece -> piece.state().toString().contains("locked=true")), piecesAt(delayed));
        command("setblock 78 -60 4 air");
        context.waitTicks(16);
        check("and goes on once the lock is gone", !lit(79)
                && smallAt(delayed).stream().noneMatch(piece -> piece.state().toString().contains("locked=true")), piecesAt(delayed));

        // A small comparator reads a composter and can be set to subtract.
        BlockPos measuring = new BlockPos(82, -60, 3);
        stand(80.5, -60, 3.5, -90, 30);
        placeSmall("minecraft:comparator", 82.25, 3.25);
        placeSmall("minecraft:redstone", 82.75, 3.25);
        placeSmall("minecraft:redstone", 83.25, 3.25);
        placeSmall("minecraft:redstone", 83.75, 3.25);
        command("setblock 84 -60 3 redstone_lamp");
        command("setblock 81 -60 3 composter[level=4]");
        context.waitTicks(6);
        check("a small comparator reads the container behind it", smallAt(measuring).stream().map(Piece::data).sorted().toList()
                .equals(List.of(4, 8)), piecesAt(measuring));
        command("setblock 81 -60 3 composter[level=7]");
        context.waitTicks(6);
        check("and follows it", smallAt(measuring).stream().map(Piece::data).sorted().toList().equals(List.of(7, 14)), piecesAt(measuring));
        check("a small line runs on into the next space, a half step weaker for each quarter",
                smallAt(measuring.east()).stream().map(Piece::data).sorted().toList().equals(List.of(12, 13)) && lit(84), piecesAt(measuring.east()));
        command("item replace entity @a weapon.mainhand with air");
        stand(82.5, -60, 1.2, 0, 30);
        click(82.25, -59.95, 3.25);
        check("a click sets it to subtract", smallAt(measuring).stream().anyMatch(piece -> piece.state().toString().contains("mode=subtract")),
                piecesAt(measuring));
        stand(78.5, -59, 0.2, -20, 35);
        picture("small-circuit");

        // Mining takes one small piece at a time, and the last one leaves nothing behind.
        stand(70.5, -60, 1.2, 0, 30);
        for (double x : new double[] {70.75, 70.25}) {
            look(x, -59.97, 3.25);
            context.waitTicks(3);
            context.getInput().pressKey(options -> options.keyAttack);
            context.waitTicks(6);
            if (x > 70.5) {
                check("mining takes one small piece", smallAt(line).size() == 1 && blockAt(line).contains("redstone_port"), piecesAt(line));
            }
        }
        check("the last one leaves an empty space", blockAt(line).contains("air") && piecesAt(line).size() == 1, piecesAt(line));

        // With the world rule off the same click places full-size dust, and what was built rests.
        setRedstoneRule(false);
        stand(86.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 86.25, 3.25);
        check("with the rule off dust only places full size", blockAt(new BlockPos(86, -60, 3)).contains("redstone_wire")
                && piecesAt(new BlockPos(86, -60, 3)).size() == 1, piecesAt(new BlockPos(86, -60, 3)));
        stand(74.5, -60, 1.2, 0, 30);
        command("item replace entity @a weapon.mainhand with air");
        context.waitTicks(3);
        click(74.25, -59.9, 3.75);
        context.waitTicks(4);
        check("small redstone that was built rests, and its lever can't be used", !lit(75)
                && piecesAt(switched).stream().noneMatch(piece -> piece.state().toString().contains("powered=true")), piecesAt(switched));
        setRedstoneRule(true);
        click(74.25, -59.9, 3.75);
        context.waitTicks(4);
        check("and works again with the rule on", lit(75), piecesAt(switched));
    }

    private String dustAt(int x) {
        return blockAt(new BlockPos(x, -60, 3));
    }

    List<Integer> strengths(BlockPos pos) {
        return smallAt(pos).stream().filter(com.thenathe.joinery.cells.Mini::isWire).map(Piece::data).sorted().toList();
    }

    /** Small lines over steps, and where they meet full-size dust and the blocks around them. */
    private void smallRedstoneMeetsTheRest() {
        command("fill 98 -61 0 150 -61 7 stone");

        // From the floor onto a slab in the next space, half a block up, and on to a lamp.
        BlockPos low = new BlockPos(100, -60, 3);
        BlockPos high = new BlockPos(101, -60, 3);
        command("setblock 101 -60 3 oak_slab");
        command("setblock 102 -60 3 redstone_lamp");
        stand(100.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 100.25, 3.25);
        placeSmall("minecraft:redstone", 100.75, 3.25);
        give("minecraft:redstone", 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(101.25, -59.5, 3.25);
        click(101.75, -59.5, 3.25);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        command("setblock 99 -60 3 redstone_block");
        context.waitTicks(6);
        check("a small line climbs from the floor onto a slab in the next space", lit(102)
                && strengths(low).equals(List.of(29, 30)) && strengths(high).equals(List.of(27, 28))
                && smallAt(high).stream().allMatch(piece -> piece.dy() == 8), piecesAt(low) + " " + piecesAt(high));
        stand(100.2, -59, 0.6, -25, 35);
        picture("small-climb");
        command("setblock 99 -60 3 air");
        context.waitTicks(6);
        check("and the whole climb goes dark together", !lit(102) && strengths(low).equals(List.of(0, 0))
                && strengths(high).equals(List.of(0, 0)), piecesAt(low) + " " + piecesAt(high));

        // A small line powers a solid block, and with it a lamp, but not full-size dust on the far side of the block.
        BlockPos into = new BlockPos(105, -60, 3);
        command("setblock 106 -60 3 stone");
        command("setblock 106 -60 4 redstone_lamp");
        command("setblock 107 -60 3 redstone_wire");
        stand(105.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 105.25, 3.25);
        placeSmall("minecraft:redstone", 105.75, 3.25);
        command("setblock 104 -60 3 redstone_block");
        context.waitTicks(6);
        check("a small line powers a solid block but not the full-size dust behind it",
                blockAt(new BlockPos(106, -60, 4)).contains("lit=true") && dustAt(107).contains("power=0"),
                blockAt(new BlockPos(106, -60, 4)) + dustAt(107) + piecesAt(into));
        command("setblock 104 -60 3 air");
        context.waitTicks(6);

        // Full-size dust lit by a small line goes dark with it at once.
        BlockPos feeding = new BlockPos(110, -60, 3);
        command("fill 111 -60 3 114 -60 3 redstone_wire");
        stand(110.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 110.25, 3.25);
        placeSmall("minecraft:redstone", 110.75, 3.25);
        command("setblock 110 -59 3 redstone_block");
        context.waitTicks(6);
        check("a small line lights a row of full-size dust", dustAt(111).contains("power=15") && dustAt(114).contains("power=12"),
                dustAt(111) + dustAt(114) + piecesAt(feeding));
        command("setblock 110 -59 3 air");
        context.waitTicks(2);
        check("and they go dark at once when the source goes", dustAt(111).contains("power=0") && dustAt(114).contains("power=0")
                && strengths(feeding).equals(List.of(0, 0)), dustAt(111) + dustAt(114) + piecesAt(feeding));
        // Dust with a source of its own goes on holding the line up.
        command("setblock 115 -60 3 redstone_block");
        context.waitTicks(4);
        check("full-size dust with its own source powers the small line", dustAt(111).contains("power=12")
                && strengths(feeding).equals(List.of(21, 22)), dustAt(111) + piecesAt(feeding));
        command("setblock 110 -59 3 redstone_block");
        context.waitTicks(4);
        command("setblock 110 -59 3 air");
        context.waitTicks(2);
        check("and holds it up when the line's own source goes", dustAt(111).contains("power=12")
                && strengths(feeding).equals(List.of(21, 22)), dustAt(111) + piecesAt(feeding));
        command("setblock 115 -60 3 air");
        context.waitTicks(2);
        check("until that source goes too", dustAt(111).contains("power=0") && strengths(feeding).equals(List.of(0, 0)),
                dustAt(111) + piecesAt(feeding));

        // A lone line points every way. Joined to a new line in the next space it runs straight, and lets go of the lamp beside it.
        BlockPos turning = new BlockPos(118, -60, 3);
        command("setblock 118 -60 4 redstone_lamp");
        command("setblock 118 -59 3 redstone_block");
        stand(118.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 118.75, 3.75);
        context.waitTicks(4);
        boolean litBefore = blockAt(new BlockPos(118, -60, 4)).contains("lit=true");
        stand(119.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 119.25, 3.75);
        context.waitTicks(8);
        check("a line that turns away from a lamp lets go of it", litBefore && blockAt(new BlockPos(118, -60, 4)).contains("lit=false")
                && strengths(turning).equals(List.of(30)), litBefore + blockAt(new BlockPos(118, -60, 4)) + piecesAt(turning));

        // The pick key takes the small piece that is looked at.
        command("gamemode creative @a");
        command("item replace entity @a weapon.mainhand with air");
        stand(118.5, -60, 1.2, 0, 30);
        look(118.75, -59.97, 3.75);
        context.waitTicks(3);
        context.getInput().pressKey(options -> options.keyPickItem);
        context.waitTicks(6);
        check("the pick key takes a small piece", held().is(net.minecraft.world.item.Items.REDSTONE), held());
        command("item replace entity @a weapon.mainhand with air");
        command("gamemode survival @a");

        // A lantern beside small dust lights its space through the block the world holds there.
        BlockPos bright = new BlockPos(122, -60, 3);
        stand(122.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 122.25, 3.25);
        placeSmall("minecraft:lantern", 122.75, 3.75);
        check("a lantern shares with small redstone and lights the space", piecesAt(bright).size() == 3
                && blockAt(bright).contains("redstone_port") && blockAt(bright).contains("light=15")
                && game.getServer().computeOnServer(server -> server.overworld().getBrightness(LightLayer.BLOCK, bright)) == 15
                && context.computeOnClient(client -> client.level.getBrightness(LightLayer.BLOCK, bright)) == 15,
                blockAt(bright) + piecesAt(bright));

        // A small repeater pointing into the side of a full-size one locks it.
        BlockPos locking = new BlockPos(126, -60, 2);
        command("setblock 126 -60 3 repeater[facing=west]");
        stand(126.5, -60, 0.2, 0, 30);
        placeSmall("minecraft:redstone", 126.25, 2.25);
        placeSmall("minecraft:repeater", 126.25, 2.75);
        command("setblock 126 -59 2 redstone_block");
        context.waitTicks(8);
        check("a small repeater locks the full-size repeater beside it", dustAt(126).contains("locked=true")
                && smallAt(locking).stream().anyMatch(piece -> piece.state().toString().contains("powered=true")),
                dustAt(126) + piecesAt(locking));
        command("setblock 125 -60 3 redstone_block");
        context.waitTicks(8);
        check("which then keeps what it had", dustAt(126).contains("powered=false"), dustAt(126));
        command("setblock 126 -59 2 air");
        context.waitTicks(12);
        check("and goes on when the small one lets go", dustAt(126).contains("locked=false") && dustAt(126).contains("powered=true"),
                dustAt(126) + piecesAt(locking));

        // A small comparator reads an item frame on the far side of a block, as a full-size one does.
        BlockPos reading = new BlockPos(132, -60, 3);
        stand(130.5, -60, 3.5, -90, 30);
        placeSmall("minecraft:comparator", 132.25, 3.25);
        stand(132.5, -60, 1.2, 0, 30);
        command("summon item_frame 130 -60 3 {Facing:4b,Item:{id:\"minecraft:stone\",count:1},ItemRotation:3b}");
        command("setblock 131 -60 3 stone");
        context.waitTicks(6);
        check("a small comparator reads an item frame through a block", smallAt(reading).stream()
                .anyMatch(piece -> piece.state().toString().contains("comparator") && piece.data() == 4), piecesAt(reading));
    }

    private boolean lampAt(int x, int z) {
        return blockAt(new BlockPos(x, -60, z)).contains("lit=true");
    }

    /** Levers and buttons on a wall, pieces that lose what holds them, redstone torches, and dust stepping down. */
    private void footing() {
        context.runOnClient(client -> com.thenathe.joinery.client.ClientConfig.get().smallRedstone = false);

        // A lantern in a front quarter leaves the back wall of the space free for a lever.
        BlockPos shared = new BlockPos(140, -60, 3);
        command("setblock 140 -60 4 stone");
        command("setblock 140 -60 5 redstone_lamp");
        stand(140.5, -60, 1.2, 0, 30);
        give("minecraft:lantern", 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(140.25, -60, 3.25);
        give("minecraft:lever", 2);
        click(140.25, -59.25, 4);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        check("a lever on the wall of a shared space", piecesAt(shared).size() == 2
                && piecesAt(shared).stream().anyMatch(piece -> piece.state().toString().contains("face=wall")), piecesAt(shared));
        command("item replace entity @a weapon.mainhand with air");
        context.waitTicks(3);
        click(140.25, -59.25, 3.9);
        context.waitTicks(4);
        check("the lever powers the block it hangs on", lampAt(140, 5), blockAt(new BlockPos(140, -60, 5)) + piecesAt(shared));
        click(140.25, -59.25, 3.9);
        context.waitTicks(6);
        check("and lets go of it", !lampAt(140, 5) && piecesAt(shared).size() == 2, piecesAt(shared));
        command("setblock 140 -60 4 air");
        context.waitTicks(4);
        check("a lever drops when its wall goes, and the lantern stays", piecesAt(shared).size() == 1
                && piecesAt(shared).stream().allMatch(piece -> piece.state().is(Blocks.LANTERN)), piecesAt(shared));

        // A button on the same wall springs back by itself.
        command("kill @e[type=item]");
        command("setblock 140 -60 4 stone");
        give("minecraft:stone_button", 2);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(140.25, -59.25, 4);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        command("item replace entity @a weapon.mainhand with air");
        context.waitTicks(3);
        click(140.25, -59.25, 3.95);
        context.waitTicks(4);
        boolean pressed = lampAt(140, 5);
        context.waitTicks(40);
        check("a button on the wall of a shared space works and springs back", pressed && !lampAt(140, 5)
                && piecesAt(shared).size() == 2, pressed + " " + piecesAt(shared));

        // A lever on the floor under a top slab drops when the floor goes; the slab stays.
        BlockPos under = new BlockPos(143, -60, 3);
        command("setblock 143 -60 3 oak_slab[type=top]");
        stand(143.5, -60, 1.2, 0, 30);
        give("minecraft:lever", 2);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(143.25, -60, 3.25);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        boolean placed = piecesAt(under).size() == 2;
        command("setblock 143 -61 3 air");
        context.waitTicks(4);
        check("a piece drops when its floor goes, and the slab over it stays", placed && piecesAt(under).size() == 1
                && blockAt(under).contains("oak_slab"), placed + " " + piecesAt(under));
        command("setblock 143 -61 3 stone");
        command("kill @e[type=item]");

        // A redstone torch without other redstone in its space is the block in the world, and goes on working.
        BlockPos torch = new BlockPos(146, -60, 3);
        command("setblock 147 -60 3 redstone_lamp");
        stand(146.5, -60, 1.2, 0, 30);
        give("minecraft:lantern", 2);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(146.75, -60, 3.75);
        give("minecraft:redstone_torch", 2);
        click(146.25, -60, 3.25);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        context.waitTicks(4);
        check("a redstone torch beside a lantern powers a lamp", piecesAt(torch).size() == 2
                && blockAt(torch).contains("redstone_torch") && blockAt(torch).contains("lit=true") && lit(147),
                blockAt(torch) + piecesAt(torch));
        command("setblock 146 -61 3 redstone_block");
        context.waitTicks(10);
        check("and goes out when the block under it is powered", piecesAt(torch).size() == 2 && blockAt(torch).contains("lit=false")
                && !lit(147), blockAt(torch) + piecesAt(torch));

        // Full-size dust on a slab runs down to the dust beside it.
        command("setblock 149 -60 3 oak_slab");
        command("setblock 150 -60 3 redstone_wire");
        command("setblock 151 -60 3 redstone_block");
        stand(149.5, -60, 1.2, 0, 30);
        give("minecraft:redstone", 2);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(149.5, -59.5, 3.5);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        context.waitTicks(4);
        check("dust on a slab is joined to the dust beside it", piecesAt(new BlockPos(149, -60, 3)).size() == 2
                && dustAt(149).contains("power=14") && dustAt(149).contains("east=side"), dustAt(149));
        stand(150.9, -59, 0.8, 25, 40);
        picture("dust-step-down");
        context.runOnClient(client -> com.thenathe.joinery.client.ClientConfig.get().smallRedstone = true);
    }

    /** A fence put down beside a space of posts joins the posts on its side, and rails block the way. */
    private void fencesBesidePosts() {
        BlockPos posts = new BlockPos(155, -60, 3);
        give("minecraft:oak_fence", 8);
        stand(155.5, -60, 1.2, 0, 30);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(155.75, -60, 3.75);
        click(155.75, -60, 3.25);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        stand(154.5, -60, 1.2, 0, 30);
        click(154.5, -60, 3.5);
        stand(156.5, -60, 1.2, 0, 30);
        click(156.5, -60, 3.5);
        check("a fence placed beside posts on the far side of their space holds no arm out to them",
                piecesAt(posts).size() == 2 && dustAt(154).contains("oak_fence") && dustAt(154).contains("east=false"),
                dustAt(154) + piecesAt(posts));
        check("and one placed on their side does", dustAt(156).contains("oak_fence") && dustAt(156).contains("west=true"), dustAt(156));
        var blocked = game.getServer().computeOnServer(server -> {
            var shape = server.overworld().getBlockState(posts).getCollisionShape(server.overworld(), posts);
            java.util.function.Predicate<net.minecraft.world.phys.Vec3> inside = point ->
                    shape.toAabbs().stream().anyMatch(box -> box.contains(point));
            return List.of(inside.test(new net.minecraft.world.phys.Vec3(0.75, 0.8, 0.5)),
                    inside.test(new net.minecraft.world.phys.Vec3(0.92, 0.8, 0.5)),
                    inside.test(new net.minecraft.world.phys.Vec3(0.25, 0.8, 0.5)));
        });
        check("the rails between posts and to the fence block the way", blocked.equals(List.of(true, true, false)), blocked);
        var outlined = context.computeOnClient(client -> client.level.getBlockState(posts).getShape(client.level, posts)
                .toAabbs().stream().anyMatch(box -> box.contains(0.75, 0.8, 0.5)));
        check("and can be aimed at", outlined, "");
        stand(154.2, -59, 0.8, -25, 35);
        picture("fence-beside-posts");
    }

    void smallPlacing(boolean small) {
        context.runOnClient(client -> com.thenathe.joinery.client.ClientConfig.get().smallRedstone = small);
    }

    /** Whether the torch in a space is lit; empty when there is none. */
    private java.util.Optional<Boolean> torchAt(int x) {
        return piecesAt(new BlockPos(x, -60, 3)).stream()
                .filter(piece -> com.thenathe.joinery.cells.Sharing.isTorch(piece.state()))
                .map(piece -> piece.state().getValue(net.minecraft.world.level.block.RedstoneTorchBlock.LIT)).findFirst();
    }

    private boolean torchIs(int x, boolean lit) {
        return torchAt(x).equals(java.util.Optional.of(lit));
    }

    /** Dust one block down, beside the block under a space, that can power that block and not the dust on it. */
    private void prepareInput(int x) {
        command("setblock %d -62 4 stone".formatted(x));
        command("setblock %d -60 4 stone".formatted(x));
        command("setblock %d -61 4 redstone_wire[north=side,south=side]".formatted(x));
    }

    private void input(int x, boolean on) {
        command("setblock %d -61 5 %s".formatted(x, on ? "redstone_block" : "stone"));
        context.waitTicks(20);
    }

    /** A redstone torch beside dust and beside small redstone powers everything in its space, and still inverts. */
    private void torchesBesideRedstone() {
        command("fill 160 -61 0 232 -61 7 stone");

        // Beside full-size dust.
        smallPlacing(false);
        BlockPos dusty = new BlockPos(162, -60, 3);
        prepareInput(162);
        command("setblock 161 -60 3 redstone_wire");
        command("setblock 163 -60 3 redstone_lamp");
        stand(162.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 162.5, 3.5);
        placeSmall("minecraft:redstone_torch", 162.75, 3.75);
        context.waitTicks(4);
        check("a torch shares with full-size dust and powers it", piecesAt(dusty).size() == 2 && torchIs(162, true)
                && dustAt(162).contains("redstone_wire") && dustAt(162).contains("power=15") && lit(163)
                && !dustAt(161).contains("power=0"), dustAt(161) + dustAt(163) + piecesAt(dusty));
        picture("torch-beside-dust");
        context.waitTicks(100);
        check("and isn't put out by the dust it lights", torchIs(162, true) && lit(163), piecesAt(dusty));
        input(162, true);
        check("it goes out when the block under it is powered, and the dust with it", torchIs(162, false)
                && dustAt(162).contains("power=0") && dustAt(161).contains("power=0") && !lit(163),
                dustAt(161) + dustAt(163) + piecesAt(dusty));
        input(162, false);
        check("and comes back when the block isn't", torchIs(162, true) && dustAt(162).contains("power=15") && lit(163),
                dustAt(163) + piecesAt(dusty));
        look(162.75, -59.6, 3.75);
        context.waitTicks(3);
        context.getInput().pressKey(options -> options.keyAttack);
        context.waitTicks(8);
        check("mining the torch leaves the dust, without power", piecesAt(dusty).size() == 1 && dustAt(162).contains("power=0")
                && !lit(163), dustAt(163) + piecesAt(dusty));
        placeSmall("minecraft:redstone_torch", 162.75, 3.75);
        look(162.4, -59.95, 3.4);
        context.waitTicks(3);
        context.getInput().pressKey(options -> options.keyAttack);
        context.waitTicks(8);
        check("mining the dust leaves the torch, which goes on working", piecesAt(dusty).size() == 1 && torchIs(162, true) && lit(163),
                dustAt(163) + piecesAt(dusty));
        placeSmall("minecraft:redstone", 162.3, 3.3);
        context.waitTicks(4);
        check("dust goes in beside a torch that was there first", piecesAt(dusty).size() == 2 && torchIs(162, true)
                && dustAt(162).contains("redstone_wire") && dustAt(162).contains("power=15"), piecesAt(dusty));

        // Among small redstone: a line, a repeater and a comparator, none of which is given anything but the torch's power.
        smallPlacing(true);
        BlockPos small = new BlockPos(167, -60, 3);
        prepareInput(167);
        command("setblock 168 -60 3 redstone_lamp");
        stand(165.5, -60, 3.5, -90, 30);
        placeSmall("minecraft:redstone_torch", 167.75, 3.75);
        placeSmall("minecraft:repeater", 167.75, 3.25);
        placeSmall("minecraft:redstone", 167.25, 3.75);
        placeSmall("minecraft:comparator", 167.25, 3.25);
        context.waitTicks(10);
        check("a torch takes one quarter beside small redstone and powers all of it", piecesAt(small).size() == 5
                && torchIs(167, true) && lit(168) && smallRunning(small, true) && dustAt(167).contains("light=7"),
                dustAt(168) + dustAt(167) + piecesAt(small));
        stand(167.5, -59, 1.2, 0, 50);
        picture("torch-beside-small-redstone");
        input(167, true);
        check("and all of it stops when the torch goes out", torchIs(167, false) && !lit(168) && smallRunning(small, false)
                && dustAt(167).contains("light=0"), dustAt(168) + dustAt(167) + piecesAt(small));
        input(167, false);
        check("and starts again with it", torchIs(167, true) && lit(168) && smallRunning(small, true), dustAt(168) + piecesAt(small));

        // Dust that leads the torch's own power back under it makes a clock, which burns out.
        smallPlacing(false);
        command("setblock 173 -62 3 stone");
        stand(172.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 172.5, 3.5);
        placeSmall("minecraft:redstone_torch", 172.25, 3.75);
        command("setblock 173 -61 3 redstone_wire");
        context.waitTicks(60);
        boolean everLit = false;
        for (int tick = 0; tick < 30; tick++) {
            context.waitTick();
            everLit |= !torchIs(172, false);
        }
        check("a torch that switches too fast burns out", !everLit && dustAt(172).contains("power=0"), piecesAt(new BlockPos(172, -60, 3)));
        command("setblock 173 -61 3 stone");
        context.waitTicks(180);
        check("and recovers", torchIs(172, true) && dustAt(172).contains("power=15"), piecesAt(new BlockPos(172, -60, 3)));

        // The world rule keeps a torch out.
        setRedstoneRule(false);
        command("setblock 176 -60 3 redstone_wire");
        stand(176.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone_torch", 176.75, 3.75);
        check("no torch beside dust while the rule is off", piecesAt(new BlockPos(176, -60, 3)).size() == 1
                && torchAt(176).isEmpty(), piecesAt(new BlockPos(176, -60, 3)));
        setRedstoneRule(true);

        // On a wall, over small dust.
        smallPlacing(true);
        BlockPos hanging = new BlockPos(180, -60, 3);
        command("setblock 180 -60 4 stone");
        stand(180.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 180.25, 3.25);
        give("minecraft:redstone_torch", 2);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(180.5, -59.4, 4);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        context.waitTicks(4);
        check("a torch on the wall of a space powers the small dust in it", torchIs(180, true) && strengths(hanging).equals(List.of(30))
                && piecesAt(hanging).toString().contains("redstone_wall_torch"), piecesAt(hanging));
        command("setblock 180 -61 4 redstone_torch");
        context.waitTicks(8);
        check("and goes out when that wall is powered", torchIs(180, false) && strengths(hanging).equals(List.of(0)), piecesAt(hanging));
        command("setblock 180 -60 4 air");
        context.waitTicks(4);
        check("and drops when the wall goes", torchAt(180).isEmpty() && smallAt(hanging).size() == 1, piecesAt(hanging));

        // A lever in the space of dust that has another source: switching it leaves the dust around as it was.
        smallPlacing(false);
        command("setblock 183 -60 3 redstone_block");
        command("fill 184 -60 3 187 -60 3 redstone_wire");
        stand(186.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:lever", 186.25, 3.25);
        command("item replace entity @a weapon.mainhand with air");
        context.waitTicks(3);
        String before = dustAt(187);
        click(186.25, -59.9, 3.25);
        String during = dustAt(187);
        click(186.25, -59.9, 3.25);
        context.waitTicks(4);
        check("switching a lever beside dust leaves the dust next to it with its other source", before.contains("power=12")
                && !during.contains("power=12") && dustAt(187).contains("power=12") && dustAt(186).contains("power=13"),
                before + during + dustAt(187) + dustAt(186));

        // A lever that isn't the block in the world powers the dust in the next space.
        command("setblock 191 -60 3 redstone_wire");
        stand(190.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:lantern", 190.25, 3.75);
        placeSmall("minecraft:lever", 190.75, 3.25);
        command("item replace entity @a weapon.mainhand with air");
        context.waitTicks(3);
        click(190.75, -59.9, 3.25);
        context.waitTicks(4);
        check("a lever beside a lantern powers the dust in the next space", dustAt(191).contains("power=15"),
                dustAt(191) + piecesAt(new BlockPos(190, -60, 3)));
        smallPlacing(true);
    }

    /** Whether the line, the repeater and the comparator of a space are all at full strength, or all without power. */
    private boolean smallRunning(BlockPos pos, boolean on) {
        List<Piece> small = smallAt(pos);
        return small.size() == 3 && small.stream().allMatch(piece ->
                com.thenathe.joinery.cells.Mini.isWire(piece) ? piece.data() == (on ? 30 : 0)
                        : com.thenathe.joinery.cells.Mini.outputPower(piece) == (on ? 15 : 0));
    }

    /** Two quarters of small dust in a row through a space, along the side the player stands on. */
    private void placeSmallLine(int x) {
        stand(x + 0.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", x + 0.25, 3.25);
        placeSmall("minecraft:redstone", x + 0.75, 3.25);
    }

    /** Small lines into and out of the game's own repeaters and comparators. */
    private void smallRedstoneMeetsFullSize() {
        placeSmallLine(194);
        command("setblock 195 -60 3 repeater[facing=west]");
        command("setblock 196 -60 3 redstone_lamp");
        command("setblock 193 -60 3 redstone_block");
        context.waitTicks(8);
        check("a small line powers a full-size repeater", dustAt(195).contains("powered=true") && lit(196), dustAt(195) + dustAt(196));
        command("setblock 193 -60 3 air");
        context.waitTicks(8);
        check("and lets go of it", dustAt(195).contains("powered=false") && !lit(196), dustAt(195) + dustAt(196));

        BlockPos comparing = new BlockPos(200, -60, 3);
        command("fill 198 -60 3 199 -60 3 redstone_wire");
        placeSmallLine(200);
        command("setblock 201 -60 3 comparator[facing=west]");
        command("setblock 202 -60 3 redstone_wire");
        command("setblock 197 -60 3 redstone_block");
        context.waitTicks(8);
        check("full-size dust is joined to a small line, and the line to a full-size comparator", dustAt(199).contains("east=side")
                && game.getServer().computeOnServer(server -> {
                    var view = com.thenathe.joinery.cells.MiniLinks.View.of(server.overworld());
                    return com.thenathe.joinery.cells.MiniLinks.links(view, new com.thenathe.joinery.cells.Spot(comparing, 4, 0, -4))
                            .equals(java.util.EnumSet.of(net.minecraft.core.Direction.EAST, net.minecraft.core.Direction.WEST));
                }), dustAt(199) + piecesAt(comparing));
        check("a full-size comparator passes on the strength of a small line", dustAt(202).contains("power=13"),
                dustAt(202) + piecesAt(comparing));

        placeSmallLine(207);
        command("setblock 206 -60 3 repeater[facing=west]");
        command("setblock 208 -60 3 redstone_lamp");
        command("setblock 205 -60 3 redstone_block");
        context.waitTicks(8);
        check("a full-size repeater powers a small line", strengths(new BlockPos(207, -60, 3)).equals(List.of(29, 30)) && lit(208),
                dustAt(206) + piecesAt(new BlockPos(207, -60, 3)));
        command("setblock 205 -60 3 air");
        context.waitTicks(8);
        check("and lets go of that", strengths(new BlockPos(207, -60, 3)).equals(List.of(0, 0)) && !lit(208),
                dustAt(206) + piecesAt(new BlockPos(207, -60, 3)));

        placeSmallLine(213);
        command("setblock 212 -60 3 comparator[facing=west]");
        command("setblock 211 -60 3 composter[level=4]");
        context.waitTicks(8);
        check("a full-size comparator gives a small line its strength", strengths(new BlockPos(213, -60, 3)).equals(List.of(7, 8)),
                dustAt(212) + piecesAt(new BlockPos(213, -60, 3)));
        stand(200.5, -59, 0.4, 0, 45);
        picture("small-meets-full-size");
    }

    /** Whether a point of a space, from its corner, is inside what can be aimed at there, or inside what blocks the way. */
    private boolean solidAt(BlockPos pos, boolean collision, double x, double y, double z) {
        return context.computeOnClient(client -> {
            var state = client.level.getBlockState(pos);
            var shape = collision ? state.getCollisionShape(client.level, pos) : state.getShape(client.level, pos);
            return shape.toAabbs().stream().anyMatch(box -> box.contains(x, y, z));
        });
    }

    /** Walls in quarters run on into each other and into an ordinary wall. */
    private void wallsInQuarters() {
        BlockPos first = new BlockPos(217, -60, 3);
        give("minecraft:cobblestone_wall", 16);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        for (int x = 217; x <= 218; x++) {
            stand(x + 0.5, -60, 1.2, 0, 30);
            click(x + 0.25, -60, 3.75);
            click(x + 0.75, -60, 3.75);
        }
        // One on its own, for the ordinary walls on both sides of it.
        stand(223.5, -60, 1.2, 0, 30);
        click(223.75, -60, 3.75);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        for (int x : new int[] {219, 222, 224}) {
            stand(x + 0.5, -60, 1.2, 0, 30);
            click(x + 0.5, -60, 3.5);
        }
        check("walls stand in quarters", piecesAt(first).size() == 2 && piecesAt(first.east()).size() == 2, piecesAt(first));
        check("a wall in the middle of a row is a rail without a post", solidAt(first, false, 0.75, 0.8, 0.75)
                && !solidAt(first, false, 0.75, 0.95, 0.75) && !solidAt(first, false, 0.75, 0.8, 0.53)
                && solidAt(first.east(), false, 0.02, 0.8, 0.75), "");
        check("and the one at the end keeps its post", solidAt(first, false, 0.25, 0.95, 0.75), "");
        check("the rail of a wall blocks the way", solidAt(first, true, 0.75, 1.4, 0.75) && !solidAt(first, true, 0.75, 0.8, 0.25), "");
        check("an ordinary wall holds out an arm to a wall on its side", dustAt(219).contains("west=low") && dustAt(224).contains("west=low"),
                dustAt(219) + dustAt(224));
        check("the arm runs on to it", solidAt(first.east(), false, 0.95, 0.8, 0.65), "");
        check("and none to one on the far side", dustAt(222).contains("cobblestone_wall") && dustAt(222).contains("east=none")
                && dustAt(222).contains("up=true"), dustAt(222));
        stand(218.5, -57, 0.5, 0, 45);
        picture("walls-in-quarters");
        command("setblock 218 -59 3 stone");
        context.waitTicks(4);
        check("a wall under a block reaches up to it", solidAt(first.east(), false, 0.5, 0.97, 0.75), "");
        command("setblock 218 -59 3 air");
    }

    /** Dust has to be the block in the world, so a lantern beside it never is; its light has to count all the same. */
    private void lightBesideDust() {
        smallPlacing(false);
        BlockPos bright = new BlockPos(228, -60, 3);
        stand(228.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 228.5, 3.5);
        placeSmall("minecraft:lantern", 228.75, 3.75);
        context.waitTicks(5);
        check("a lantern beside full-size dust gives light", piecesAt(bright).size() == 2 && dustAt(228).contains("redstone_wire")
                && blockLight(bright).equals(List.of(15, 15)), blockLight(bright) + " " + piecesAt(bright));
        command("setblock 230 -60 3 glowstone");
        context.waitTicks(5);
        command("setblock 230 -60 3 air");
        context.waitTicks(5);
        check("and keeps it when a light beside it goes", blockLight(bright).equals(List.of(15, 15))
                && blockLight(bright.east(2)).equals(List.of(13, 13)), blockLight(bright) + " " + blockLight(bright.east(2)));
        smallPlacing(true);
    }

    /** The light of blocks at a place, on the server and on the client. */
    private List<Integer> blockLight(BlockPos pos) {
        return List.of(game.getServer().computeOnServer(server -> server.overworld().getBrightness(LightLayer.BLOCK, pos)),
                context.computeOnClient(client -> client.level.getBrightness(LightLayer.BLOCK, pos)));
    }

    /**
     * A small repeater that is waiting when the world is closed goes on waiting. Time is stopped, so the wait is sure
     * to be under way; the pulse it lets through afterwards switches a copper bulb, which stays switched.
     */
    private void startWaitBeforeLeaving() {
        // The settings checks before this one end with shared spaces switched off.
        game.getServer().runOnServer(server -> com.thenathe.joinery.config.ServerSettings.get().sharedSpaces = true);
        context.runOnClient(client -> {
            com.thenathe.joinery.config.ServerSettings.received().sharedSpaces = true;
            com.thenathe.joinery.client.ClientConfig.get().smallRedstone = true;
        });
        command("setblock 6 -60 -9 copper_bulb");
        stand(3.5, -60, -8.5, -90, 30);
        give("minecraft:repeater", 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(5.25, -60, -8.75);
        give("minecraft:redstone", 4);
        click(5.75, -60, -8.75);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        command("tick freeze");
        context.waitTicks(3);
        command("setblock 4 -60 -9 redstone_block");
        command("setblock 4 -60 -9 air");
        context.waitTicks(3);
        check("nothing has come through while time stands still", blockAt(WAITING.east()).contains("lit=false")
                && smallAt(WAITING).size() == 2, blockAt(WAITING.east()) + piecesAt(WAITING));
    }

    /** Sets the world rule where the server keeps it and where the client keeps what it was sent. */
    private void setRedstoneRule(boolean on) {
        game.getServer().runOnServer(server -> com.thenathe.joinery.config.ServerSettings.get().redstonePieces = on);
        context.runOnClient(client -> {
            var received = com.thenathe.joinery.config.ServerSettings.received();
            if (received != null) {
                received.redstonePieces = on;
            }
        });
    }

    String blockAt(BlockPos pos) {
        return game.getServer().computeOnServer(server -> server.overworld().getBlockState(pos).toString());
    }

    /** A plant only goes where it grows. */
    private void plants() {
        BlockPos onGrass = new BlockPos(32, -60, 3);
        command("setblock 32 -61 3 grass_block");
        command("setblock 32 -60 3 short_grass");
        command("setblock 33 -60 3 oak_slab");
        command("setblock 34 -61 3 grass_block");
        command("setblock 34 -60 3 lantern");
        give("minecraft:poppy", 8);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        stand(32.5, -60, 1.2, 0, 30);
        click(32.5, -59.6, 3.5);
        List<Piece> flower = piecesAt(onGrass);
        check("a flower replaces short grass on the ground", flower.size() == 1 && flower.getFirst().state().is(Blocks.POPPY)
                && flower.getFirst().dy() == 0, flower);
        stand(33.5, -60, 1.2, 0, 30);
        click(33.3, -59.5, 3.3);
        List<Piece> slab = piecesAt(new BlockPos(33, -60, 3));
        check("no flower on a slab", slab.size() == 1 && slab.getFirst().state().is(Blocks.OAK_SLAB), slab);
        stand(34.5, -60, 1.2, 0, 30);
        click(34.5, -59.45, 3.5);
        List<Piece> lantern = piecesAt(new BlockPos(34, -60, 3));
        check("a flower beside a lantern stands on the ground", lantern.stream().allMatch(piece -> piece.dy() == 0), lantern);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
    }

    /** With the setting on, clicks on one spot fill the whole space. A lantern beside a step still gives light. */
    private void anywhere() {
        BlockPos pos = new BlockPos(36, -60, 3);
        context.runOnClient(client -> com.thenathe.joinery.client.ClientConfig.get().autoPlace = true);
        give("minecraft:lantern", 8);
        stand(36.5, -60, 1.2, 0, 30);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        for (int count = 0; count < 5; count++) {
            click(36.3, -60, 3.3);
        }
        List<Piece> pieces = piecesAt(pos);
        check("one spot fills the space", pieces.size() == 4, pieces);
        context.runOnClient(client -> com.thenathe.joinery.client.ClientConfig.get().autoPlace = false);

        BlockPos lit = new BlockPos(38, -60, 3);
        command("setblock 38 -60 3 joinery:vertical_step/minecraft/oak_stairs[facing=south]");
        context.waitTicks(3);
        var free = context.computeOnClient(client -> {
            var box = client.level.getBlockState(lit).getShape(client.level, lit).bounds();
            return new double[] {box.getCenter().x > 0.5 ? 0.25 : 0.75, box.getCenter().z > 0.5 ? 0.25 : 0.75};
        });
        stand(38.5, -60, 1.2, 0, 30);
        click(38 + free[0], -60, 3 + free[1]);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        List<Piece> step = piecesAt(lit);
        check("a lantern beside a vertical step", step.size() == 2, step);
        check("it gives light", game.getServer().computeOnServer(server ->
                server.overworld().getBrightness(LightLayer.BLOCK, lit)) == 15, "");
        check("client light too", context.computeOnClient(client -> client.level.getBrightness(LightLayer.BLOCK, lit)) == 15, "");

        give("joinery:vertical_stairs/minecraft/oak_stairs", 1);
        check("upright stairs are called corner pieces", held().getHoverName().getString().endsWith("Corner Piece"),
                held().getHoverName().getString());
        check("copper beside a copper piece is counted with it", game.getServer().computeOnServer(server ->
                !com.thenathe.joinery.cells.CopperParts.tickBlock(server.overworld(), lit, Blocks.STONE.defaultBlockState())), "");

        context.runOnClient(client -> com.thenathe.joinery.client.ClientConfig.get().ghostBlocks = com.thenathe.joinery.client.GhostWhen.ALWAYS);
        give("minecraft:stone", 4);
        stand(40.5, -60, 1.2, 0, 30);
        look(40.5, -60, 3.5);
        context.waitTicks(3);
        picture("ghost-whole-block");
        context.runOnClient(client -> com.thenathe.joinery.client.ClientConfig.get().ghostBlocks = com.thenathe.joinery.client.GhostWhen.PLACING);
    }

    // ---- ghosts without shared placing, and the redstone probe -----------------------------------

    private void helperRound() {
        // The settings checks end with shared spaces switched off.
        game.getServer().runOnServer(server -> com.thenathe.joinery.config.ServerSettings.get().sharedSpaces = true);
        context.runOnClient(client -> com.thenathe.joinery.config.ServerSettings.received().sharedSpaces = true);
        smallPlacing(true);
        ghostsOfTwoBlocks();
        visualHelper();
        probeRecipe();
        probePower();
        probeSmallPower();
        probeReadings();
        probeLimits();
    }

    private void client(java.util.function.Consumer<com.thenathe.joinery.client.ClientConfig> change) {
        context.runOnClient(client -> change.accept(com.thenathe.joinery.client.ClientConfig.get()));
    }

    private Map<BlockPos, net.minecraft.world.level.block.state.BlockState> ghost() {
        context.waitTicks(3);
        return context.computeOnClient(client -> {
            Map<BlockPos, net.minecraft.world.level.block.state.BlockState> shown = new LinkedHashMap<>();
            com.thenathe.joinery.client.PlacementGhost.shown().forEach(part -> shown.put(part.pos(), part.piece().state()));
            return shown;
        });
    }

    private void ghostsOfTwoBlocks() {
        BlockPos spot = new BlockPos(420, -60, 4);
        command("fill 416 -61 1 446 -61 9 grass_block");
        stand(420.5, -60, 1.5, 0, 30);
        give("minecraft:red_bed", 1);
        look(420.5, -60, 4.5);
        check("no ghost for a bed without shared placing", ghost().isEmpty(), ghost());

        context.getInput().holdKey(InputConstants.KEY_LALT);
        var held = ghost();
        picture("ghost-bed-key");
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        context.getInput().pressKey(InputConstants.KEY_J);
        var toggled = ghost();
        context.getInput().pressKey(InputConstants.KEY_J);
        client(config -> config.ghostBlocks = com.thenathe.joinery.client.GhostWhen.ALWAYS);
        var always = ghost();
        check("the ghost of a bed shows both halves, with the key, the toggle and always on", held.size() == 2
                && held.containsKey(spot) && held.containsKey(spot.south()) && held.equals(toggled) && held.equals(always),
                held + " " + toggled + " " + always);
        command("setblock 420 -60 5 stone");
        check("no ghost where the bed's other half doesn't fit", ghost().isEmpty(), ghost());
        command("setblock 420 -60 5 air");

        for (String item : List.of("red_bed", "oak_door", "rose_bush", "sunflower", "iron_door")) {
            give("minecraft:" + item, 1);
            look(420.5, -60, 4.5);
            var shown = ghost();
            picture("ghost-" + item);
            click(420.5, -60, 4.5);
            var placed = game.getServer().computeOnServer(server -> {
                Map<BlockPos, net.minecraft.world.level.block.state.BlockState> there = new LinkedHashMap<>();
                shown.keySet().forEach(pos -> there.put(pos, server.overworld().getBlockState(pos)));
                return there;
            });
            check("the ghost of " + item + " is the two blocks a click places", shown.size() == 2 && shown.equals(placed), shown + " " + placed);
            command("fill 419 -60 3 421 -58 6 air");
            command("kill @e[type=item]");
        }
        client(config -> config.ghostBlocks = com.thenathe.joinery.client.GhostWhen.PLACING);
    }

    private void visualHelper() {
        client(config -> config.visualHelper = true);
        command("setblock 424 -60 4 oak_slab");
        stand(424.5, -60, 1.5, 0, 30);
        for (String item : List.of("lantern", "stone", "oak_stairs", "oak_slab", "red_bed", "redstone")) {
            command("setblock 426 -60 4 air");
            stand(426.5, -60, 1.5, 0, 30);
            give("minecraft:" + item, 1);
            look(426.25, -60, 4.25);
            var shown = ghost();
            click(426.25, -60, 4.25);
            var placed = game.getServer().computeOnServer(server -> shown.entrySet().stream()
                    .allMatch(part -> server.overworld().getBlockState(part.getKey()).equals(part.getValue())));
            check("the visual helper shows " + item + " where an ordinary click puts it", !shown.isEmpty() && placed
                    && cellAt(new BlockPos(426, -60, 4)) == null, shown + " " + blockAt(new BlockPos(426, -60, 4)));
            command("fill 426 -60 4 426 -60 5 air");
        }
        give("minecraft:scaffolding", 4);
        command("setblock 428 -60 4 scaffolding");
        stand(428.5, -60, 1.5, 0, 30);
        look(428.5, -59.5, 4.01);
        var scaffolding = ghost();
        click(428.5, -59.5, 4.01);
        check("scaffolding is shown on top of the tower that is clicked", scaffolding.size() == 1
                && scaffolding.containsKey(new BlockPos(428, -59, 4)) && blockAt(new BlockPos(428, -59, 4)).contains("scaffolding"), scaffolding);

        client(config -> config.ghost = false);
        give("minecraft:oak_door", 1);
        stand(431.5, -60, 1.5, 0, 25);
        look(431.5, -60, 4.5);
        check("the visual helper shows ghosts with the ordinary ones switched off", ghost().size() == 2, ghost());
        picture("visual-helper");
        client(config -> config.ghost = true);
        command("setblock 434 -60 4 stone");
        give("minecraft:item_frame", 1);
        stand(434.5, -60, 1.5, 0, 20);
        look(434.5, -59.5, 4);
        context.waitTicks(3);
        check("and where a frame would hang", context.computeOnClient(client -> com.thenathe.joinery.client.MountGhost.outline()) != null, "");

        context.runOnClient(client -> {
            for (var key : client.options.keyMappings) {
                if (key.getName().equals("key.joinery.visual_helper")) {
                    key.setKey(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_K));
                }
            }
            net.minecraft.client.KeyMapping.resetMapping();
        });
        context.getInput().pressKey(InputConstants.KEY_K);
        context.waitTicks(3);
        check("a key switches the visual helper off", !context.computeOnClient(client ->
                com.thenathe.joinery.client.ClientConfig.get().visualHelper), "");
        give("minecraft:stone", 1);
        look(434.5, -60, 3.5);
        check("and then there is no ghost for an ordinary click", ghost().isEmpty(), ghost());
        client(config -> config.visualHelper = false);
    }

    private void setProbeRule(boolean on) {
        game.getServer().runOnServer(server -> com.thenathe.joinery.config.ServerSettings.get().redstoneProbe = on);
        context.runOnClient(client -> com.thenathe.joinery.config.ServerSettings.received().redstoneProbe = on);
    }

    private ItemStack crafted(net.minecraft.world.item.Item... grid) {
        return game.getServer().computeOnServer(server -> {
            var input = net.minecraft.world.item.crafting.CraftingInput.of(2, 2, java.util.Arrays.stream(grid).map(ItemStack::new).toList());
            return server.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, server.overworld())
                    .map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
        });
    }

    private void probeRecipe() {
        var probe = com.thenathe.joinery.probe.RedstoneProbe.ITEM;
        List<ItemStack> made = List.of(crafted(Items.GOLD_INGOT, Items.REDSTONE, Items.AIR, Items.FLINT),
                crafted(Items.GOLD_INGOT, Items.AIR, Items.REDSTONE, Items.FLINT));
        check("flint, gold and redstone in either corner make a redstone probe", made.stream().allMatch(stack -> stack.is(probe)
                && stack.getCount() == 1 && !stack.isDamageableItem()), made);
        setProbeRule(false);
        check("and nothing with the world rule off", crafted(Items.GOLD_INGOT, Items.REDSTONE, Items.AIR, Items.FLINT).isEmpty(), "");
        setProbeRule(true);
        setRedstoneRule(false);
        check("and nothing with the master redstone rule off",
                crafted(Items.GOLD_INGOT, Items.REDSTONE, Items.AIR, Items.FLINT).isEmpty(), "");
        setRedstoneRule(true);
    }

    private java.util.function.Predicate<net.minecraft.server.level.ServerLevel> watched;
    private int watchedTicks;
    private boolean watching;

    /** On how many game ticks something was so, from an action until ticks later. */
    private int ticksWhile(java.util.function.Predicate<net.minecraft.server.level.ServerLevel> condition, int ticks, Runnable action) {
        if (!watching) {
            watching = true;
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.START_LEVEL_TICK.register(level -> {
                if (watched != null && level.dimension() == net.minecraft.world.level.Level.OVERWORLD && watched.test(level)) {
                    watchedTicks++;
                }
            });
        }
        game.getServer().runOnServer(server -> {
            watchedTicks = 0;
            watched = condition;
        });
        action.run();
        context.waitTicks(ticks);
        return game.getServer().computeOnServer(server -> {
            watched = null;
            return watchedTicks;
        });
    }

    private static java.util.function.Predicate<net.minecraft.server.level.ServerLevel> shows(int x, int y, int z, String property) {
        return level -> level.getBlockState(new BlockPos(x, y, z)).toString().contains(property);
    }

    private int probed(double x, double y, double z, java.util.function.Predicate<net.minecraft.server.level.ServerLevel> condition) {
        return ticksWhile(condition, 14, () -> click(x, y, z));
    }

    private void probePower() {
        command("fill 450 -61 0 500 -61 7 stone");
        command("fill 451 -60 3 453 -60 3 redstone_wire");
        command("setblock 454 -60 3 redstone_lamp");
        stand(452.5, -60, 1.2, 0, 30);
        give("joinery:redstone_probe", 1);
        int dust = probed(452.5, -59.95, 3.5, shows(452, -60, 3, "power=15"));
        check("a right click lights dust for one redstone tick", dust == 2 && dustAt(452).contains("power=0"), dust + dustAt(452));
        int lamp = probed(452.5, -59.95, 3.5, shows(454, -60, 3, "lit=true"));
        check("and the lamp at the end of the dust flashes", lamp > 0 && !lit(454), lamp);

        // Two repeaters side by side, of which one is clicked.
        command("setblock 458 -60 3 repeater[facing=west]");
        command("setblock 458 -60 4 repeater[facing=west]");
        command("setblock 459 -60 3 redstone_lamp");
        stand(458.5, -60, 1.2, 0, 30);
        int repeated = probed(458.2, -59.87, 3.4, shows(459, -60, 3, "lit=true"));
        int locked = probed(458.2, -59.87, 3.4, shows(458, -60, 3, "locked=true"));
        check("a repeater passes the tick on, without being locked or set", repeated > 0 && locked == 0 && !lit(459)
                && dustAt(458).contains("delay=1") && dustAt(458).contains("powered=false"), repeated + " " + locked + dustAt(458));
        check("the repeater beside it gets nothing", probed(458.2, -59.87, 3.4, shows(458, -60, 4, "powered=true")) == 0, "");

        command("setblock 462 -60 3 comparator[facing=west]");
        command("setblock 463 -60 3 redstone_lamp");
        stand(462.5, -60, 1.2, 0, 30);
        int compared = probed(462.2, -59.87, 3.4, shows(463, -60, 3, "lit=true"));
        check("a comparator passes it on too, and keeps its mode", compared > 0 && !lit(463)
                && dustAt(462).contains("mode=compare"), compared + dustAt(462));

        command("setblock 466 -60 3 piston[facing=up]");
        command("setblock 466 -59 3 gold_block");
        stand(466.5, -60, 1.2, 0, 20);
        int pushed = probed(466.5, -59.7, 3, shows(466, -58, 3, "gold_block"));
        check("a piston pushes", pushed > 0, pushed + dustAt(466));

        command("setblock 470 -60 3 redstone_lamp");
        stand(470.5, -60, 1.2, 0, 20);
        int clickedLamp = probed(470.5, -59.5, 3, shows(470, -60, 3, "lit=true"));
        check("a lamp that is clicked flashes", clickedLamp > 0 && !lit(470), clickedLamp);

        // A solid block is powered as by a button on it: through it, and around the button.
        command("setblock 474 -60 3 stone");
        command("setblock 474 -60 4 redstone_wire");
        command("setblock 475 -60 2 redstone_lamp");
        stand(473.5, -60, 1.2, -20, 20);
        int through = probed(474.5, -59.5, 3, shows(474, -60, 4, "power=15"));
        int beside = probed(474.5, -59.5, 3, shows(475, -60, 2, "lit=true"));
        check("a stone block powers the dust behind it, and what is beside the clicked face", through == 2 && beside > 0, through + " " + beside);
        command("setblock 477 -60 3 glass");
        command("setblock 477 -59 3 redstone_wire");
        command("setblock 477 -60 4 redstone_wire");
        stand(477.5, -60, 1.2, 0, 20);
        check("glass passes nothing on", probed(477.5, -59.5, 3, shows(477, -60, 4, "power=15")) == 0
                && probed(477.5, -59.5, 3, shows(477, -59, 3, "power=15")) == 0, "");

        command("setblock 480 -60 3 redstone_torch");
        stand(480.5, -60, 1.2, 0, 30);
        int out = probed(480.5, -59.5, 3.5, shows(480, -60, 3, "lit=false"));
        check("a redstone torch goes out for a moment", out > 0 && lit(480), out + dustAt(480));

        command("setblock 483 -60 3 lever[face=floor]");
        command("setblock 484 -60 3 chest");
        stand(483.5, -60, 1.2, 0, 30);
        click(483.5, -59.8, 3.5);
        check("the probe doesn't switch a lever", dustAt(483).contains("powered=false"), dustAt(483));
        click(484.5, -59.4, 3.5);
        check("or open a chest", context.computeOnClient(client -> client.gui.screen() == null), "");
        check("the probe isn't used up", held().is(com.thenathe.joinery.probe.RedstoneProbe.ITEM) && held().getDamageValue() == 0, held());

        int before = probed(452.5, -59.95, 3.5, shows(452, -60, 3, "power=15"));
        setProbeRule(false);
        int ruled = probed(452.5, -59.95, 3.5, shows(452, -60, 3, "power=15"));
        setProbeRule(true);
        setRedstoneRule(false);
        stand(452.5, -60, 1.2, 0, 30);
        int mastered = probed(452.5, -59.95, 3.5, shows(452, -60, 3, "power=15"));
        setRedstoneRule(true);
        int back = probed(452.5, -59.95, 3.5, shows(452, -60, 3, "power=15"));
        check("with its rule or the master redstone rule off the probe does nothing", ruled == 0 && mastered == 0 && back == 2,
                before + " " + ruled + " " + mastered + " " + back);
    }

    /** Quarter-size pieces get the tick one at a time. */
    private void probeSmallPower() {
        BlockPos pos = new BlockPos(490, -60, 3);
        command("setblock 491 -60 3 redstone_lamp");
        stand(490.5, -60, 1.2, 0, 30);
        placeSmall("minecraft:redstone", 490.75, 3.25);
        placeSmall("minecraft:redstone", 490.25, 3.75);
        give("joinery:redstone_probe", 1);
        int line = probed(490.75, -59.95, 3.25, level -> strengthIn(level, pos, 4, -4) == 30);
        int other = probed(490.75, -59.95, 3.25, level -> strengthIn(level, pos, -4, 4) > 0);
        int lamp = probed(490.75, -59.95, 3.25, shows(491, -60, 3, "lit=true"));
        check("a small line gets the tick and gives it on, the line across from it doesn't", line == 2 && other == 0 && lamp > 0
                && strengths(pos).equals(List.of(0, 0)) && !lit(491), line + " " + other + " " + lamp + piecesAt(pos));

        BlockPos repeating = new BlockPos(494, -60, 3);
        command("setblock 495 -60 3 redstone_lamp");
        stand(492.5, -60, 3.5, -90, 30);
        placeSmall("minecraft:repeater", 494.75, 3.25);
        give("joinery:redstone_probe", 1);
        int repeated = probed(494.75, -59.95, 3.25, shows(495, -60, 3, "lit=true"));
        check("a small repeater passes the tick on and keeps its delay", repeated > 0 && !lit(495)
                && piecesAt(repeating).toString().contains("delay=1") && !piecesAt(repeating).toString().contains("powered=true"),
                repeated + " " + piecesAt(repeating));

        // Small dust on a slab: a click on the slab is a button in that space.
        BlockPos raised = new BlockPos(498, -60, 3);
        command("setblock 498 -60 3 oak_slab");
        stand(498.5, -60, 1.2, 0, 30);
        give("minecraft:redstone", 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(498.25, -59.5, 3.25);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        give("joinery:redstone_probe", 1);
        int onSlab = probed(498.75, -59.5, 3.75, level -> strengthIn(level, raised, -4, -4) == 30);
        check("a click on the slab powers the small dust on it", onSlab == 2 && strengths(raised).equals(List.of(0)),
                onSlab + " " + piecesAt(raised));
    }

    private static int strengthIn(net.minecraft.server.level.ServerLevel level, BlockPos pos, int dx, int dz) {
        Cell cell = CellLevel.of(level).get(pos);
        return cell == null ? -1 : cell.parts().stream().filter(com.thenathe.joinery.cells.Mini::isWire)
                .filter(piece -> piece.dx() == dx && piece.dz() == dz).mapToInt(Piece::data).findFirst().orElse(-1);
    }

    private final List<String> chat = new ArrayList<>();
    private boolean listening;

    /** What the chat says after a left click. */
    private String read(double x, double y, double z) {
        if (!listening) {
            listening = true;
            net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((message, overlay) -> chat.add(message.getString()));
        }
        look(x, y, z);
        context.waitTicks(3);
        context.runOnClient(client -> chat.clear());
        context.getInput().holdKeyFor(options -> options.keyAttack, 8);
        context.waitTicks(6);
        return context.computeOnClient(client -> String.join("|", chat));
    }

    private void probeReadings() {
        command("setblock 450 -60 3 redstone_block");
        for (String mode : List.of("creative", "survival")) {
            command("gamemode " + mode + " @a");
            stand(452.5, -60, 1.2, 0, 30);
            String dust = read(452.5, -59.95, 3.5);
            check("a left click in " + mode + " reads dust once and doesn't break it", dust.startsWith("Redstone Dust: power 14")
                    && !dust.contains("|") && dust.contains("Gets: ") && dust.contains("Gives: ") && !dust.contains("Gets: below") && dustAt(452).contains("redstone_wire"), dust);
        }
        picture("probe-reading");
        String under = read(454.5, -59.5, 3);
        check("a lamp says that dust powers it weakly", under.contains("weakly powered 13"), under);
        command("setblock 474 -60 2 lever[face=wall,facing=north,powered=true]");
        stand(474.5, -60, 5.8, 180, 25);
        String stone = read(474.5, -59.05, 3.5);
        check("a stone block with a lever on says that it is strongly powered", stone.contains("Stone: strongly powered 15")
                && stone.contains("Gives: 15 on every side"), stone);
        command("setblock 458 -60 3 repeater[facing=west,delay=3]");
        stand(458.5, -60, 1.2, 0, 30);
        String repeater = read(458.5, -59.87, 3.2);
        check("a repeater gives its delay and lock", repeater.startsWith("Redstone Repeater: off, delay 3, not locked"), repeater);
        command("setblock 461 -60 3 redstone_block");
        command("setblock 462 -60 3 comparator[facing=west,mode=subtract]");
        context.waitTicks(6);
        stand(462.5, -60, 1.2, 0, 30);
        String comparator = read(462.5, -59.87, 3.2);
        check("a comparator gives its mode and output", comparator.startsWith("Redstone Comparator: on, subtracts, output 15"), comparator);
        command("setblock 490 -60 2 redstone_block");
        context.waitTicks(4);
        stand(490.5, -60, 5.5, 180, 30);
        String small = read(490.75, -59.95, 3.25);
        check("a small line gives its own strength", small.startsWith("Small Redstone Dust: power 15, 30 of 30 along the line"), small);
        check("and is still there", smallAt(new BlockPos(490, -60, 3)).size() == 2, piecesAt(new BlockPos(490, -60, 3)));
        command("setblock 490 -60 2 air");
        String slab = read(498.75, -59.6, 3);
        stand(498.5, -60, 1.2, 0, 20);
        slab = read(498.75, -59.6, 3);
        check("a piece of a shared space is named, with the signals of the space", slab.startsWith("Oak Slab")
                && slab.contains("The space gets: nothing"), slab);
    }

    private void probeLimits() {
        command("setblock 450 -60 3 air");
        stand(452.5, -60, 1.2, 0, 30);
        context.waitTicks(4);
        command("gamemode adventure @a");
        int adventure = probed(452.5, -59.95, 3.5, shows(452, -60, 3, "power=15"));
        check("in adventure mode the probe gives no power", adventure == 0, adventure);
        command("gamemode spectator @a");
        context.waitTicks(3);
        int spectator = probed(452.5, -59.95, 3.5, shows(452, -60, 3, "power=15"));
        String read = read(452.5, -59.95, 3.5);
        check("spectators can neither use nor read it", spectator == 0 && read.isEmpty(), spectator + read);
        command("gamemode survival @a");
        stand(452.5, -60, 1.2, 0, 30);
        setProbeRule(false);
        String ruled = read(452.5, -59.95, 3.5);
        context.waitTicks(4);
        check("with the rule off a left click mines as with any item", ruled.isEmpty() && dustAt(452).contains("air"), ruled + dustAt(452));
        setProbeRule(true);
        command("setblock 452 -60 3 redstone_wire");
    }

    /** Leaves dust lit by the probe in a world that stands still, for {@link #checkProbeAfterReload}. */
    private void pulseBeforeLeaving() {
        command("setblock 5 -60 -6 redstone_wire");
        game.getServer().runOnServer(server -> com.thenathe.joinery.cells.Pulses.start(server.overworld(),
                new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(5.5, -59.95, -5.5), net.minecraft.core.Direction.UP,
                        new BlockPos(5, -60, -6), false)));
        check("the power lasts while the game is stopped", blockAt(new BlockPos(5, -60, -6)).contains("power=15"), blockAt(new BlockPos(5, -60, -6)));
    }

    private void checkProbeAfterReload() {
        check("dust isn't left lit when the world is closed during the tick", blockAt(new BlockPos(5, -60, -6)).contains("redstone_wire")
                && blockAt(new BlockPos(5, -60, -6)).contains("power=0"), blockAt(new BlockPos(5, -60, -6)));
    }

    // ---- what stands on, hangs from, is mined in or happens to a shared space --------------------

    private String topOf(int x) {
        return blockAt(new BlockPos(x, -59, 3));
    }

    private BlockPos space(int x) {
        return new BlockPos(x, -60, 3);
    }

    /** What stands on a slab or hangs from it stays when dust goes in with the slab. */
    private void heldByASharedSpace() {
        stand(300.5, -60, 1.2, 0, 30);
        command("fill 298 -61 0 312 -61 6 stone");
        smallPlacing(true);
        command("setblock 300 -60 3 oak_slab[type=top]");
        command("setblock 300 -59 3 torch");
        placeSmall("minecraft:redstone", 300.3, 3.15);
        context.waitTicks(5);
        check("a torch on a top slab stays when small dust goes under the slab", smallAt(space(300)).size() == 1
                && topOf(300).contains("minecraft:torch"), topOf(300) + piecesAt(space(300)));
        look(300.5, -59.2, 3);
        context.getInput().holdKey(options -> options.keyAttack);
        for (int tick = 0; tick < 200 && piecesAt(space(300)).size() == 3; tick++) {
            context.waitTick();
        }
        context.getInput().releaseKey(options -> options.keyAttack);
        context.waitTicks(5);
        check("and falls when the slab is mined", smallAt(space(300)).size() == 1 && piecesAt(space(300)).size() == 2
                && topOf(300).contains("minecraft:air"), topOf(300) + piecesAt(space(300)));

        smallPlacing(false);
        String[] onTop = {"lantern", "rail", "redstone_wire"};
        for (int index = 0; index < onTop.length; index++) {
            int x = 302 + index * 2;
            stand(x + 0.5, -60, 1.2, 0, 30);
            command("setblock %d -60 3 oak_slab[type=top]".formatted(x));
            command("setblock %d -59 3 %s".formatted(x, onTop[index]));
            placeSmall("minecraft:redstone", x + 0.3, 3.15);
            context.waitTicks(5);
            check("a " + onTop[index] + " on a top slab stays when dust goes under the slab", dustAt(x).contains("redstone_wire")
                    && topOf(x).contains(onTop[index]), topOf(x) + piecesAt(space(x)));
        }
        smallPlacing(true);

        stand(308.5, -60, 1.2, 0, 30);
        command("setblock 308 -60 3 joinery:vertical_slab/minecraft/oak_slab[facing=south]");
        command("setblock 308 -60 4 wall_torch[facing=south]");
        placeSmall("minecraft:redstone", 308.3, 3.15);
        context.waitTicks(5);
        check("a wall torch on a vertical slab stays when small dust goes beside the slab", smallAt(space(308)).size() == 1
                && blockAt(new BlockPos(308, -60, 4)).contains("wall_torch"), blockAt(new BlockPos(308, -60, 4)) + piecesAt(space(308)));

        stand(310.5, -60, 1.2, 0, 30);
        command("setblock 310 -60 3 joinery:vertical_slab/minecraft/oak_slab[facing=south]");
        command("summon item_frame 310 -60 4 {Facing:3b,block_pos:[I;310,-60,4]}");
        placeSmall("minecraft:redstone", 310.3, 3.15);
        // The game asks a frame whether it still hangs every five seconds.
        context.waitTicks(110);
        check("an item frame on a vertical slab stays when small dust goes beside the slab", smallAt(space(310)).size() == 1
                && game.getServer().computeOnServer(server -> server.overworld().getEntitiesOfClass(
                net.minecraft.world.entity.decoration.ItemFrame.class, new net.minecraft.world.phys.AABB(space(310).south())).size()) == 1,
                piecesAt(space(310)));

        // Two different slabs in one space are together as good a floor as a block.
        stand(312.5, -60, 1.2, 0, 30);
        command("setblock 312 -61 3 stone");
        command("setblock 312 -60 3 oak_slab");
        command("setblock 312 -60 4 stone");
        give("minecraft:stone_slab", 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(312.5, -59.3, 4);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        give("minecraft:torch", 4);
        stand(312.5, -59, 1.2, 0, 30);
        click(312.5, -59, 3.3);
        check("a torch stands on two different slabs in one space", piecesAt(space(312)).size() == 2 && topOf(312).contains("torch"),
                topOf(312) + piecesAt(space(312)));
        command("setblock 312 -60 1 air");
    }

    /** Two buttons of one kind in a space each spring back in their own time. */
    private void twoButtons() {
        stand(316.5, -60, 1.2, 0, 30);
        command("fill 314 -61 0 318 -61 6 stone");
        give("minecraft:stone_button", 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(316.75, -60, 3.75);
        click(316.25, -60, 3.25);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        command("item replace entity @a weapon.mainhand with air");
        context.waitTicks(3);
        check("two buttons in one space", piecesAt(space(316)).size() == 2, piecesAt(space(316)));
        click(316.75, -59.9, 3.75);
        context.waitTicks(1);
        click(316.25, -59.9, 3.25);
        check("both are pressed", pressedAt(316) == 2, piecesAt(space(316)));
        int first = 0;
        int second = 0;
        for (int tick = 1; tick <= 60 && second == 0; tick++) {
            context.waitTick();
            long pressed = pressedAt(316);
            first = first == 0 && pressed < 2 ? tick : first;
            second = pressed == 0 ? tick : second;
        }
        check("each springs back, the first one first", second > 0 && second - first >= 5 && second - first <= 14, first + " " + second);
    }

    private long pressedAt(int x) {
        return piecesAt(space(x)).stream().filter(piece -> piece.state().toString().contains("powered=true")).count();
    }

    /** Mining a carpet under one half of a bed, door or tall flower leaves the other half alone. */
    private void coveredHalves() {
        command("clear @a");
        stand(322.5, -60, 1.2, 0, 30);
        command("setblock 322 -60 4 red_bed[part=head,facing=south]");
        command("setblock 322 -60 3 red_bed[part=foot,facing=south]");
        placeCarpetAndMineIt(322, 0.5, -59.44, 3.5);
        check("mining a carpet under a bed's foot leaves the whole bed", dustAt(322).contains("part=foot")
                && blockAt(new BlockPos(322, -60, 4)).contains("part=head") && piecesAt(space(322)).size() == 1,
                piecesAt(space(322)) + blockAt(new BlockPos(322, -60, 4)));
        // Counted now: the next carpet is put into the hand, over one that was picked up meanwhile.
        List<String> fromBed = droppedNear(323);
        command("kill @e[type=item]");
        command("clear @a");

        stand(324.5, -60, 1.2, 0, 30);
        command("setblock 324 -60 3 oak_door[half=lower,facing=north]");
        command("setblock 324 -59 3 oak_door[half=upper,facing=north]");
        placeCarpetAndMineIt(324, 0.3, -60, 3.15);
        check("mining a carpet beside a door leaves the whole door", dustAt(324).contains("half=lower") && topOf(324).contains("half=upper")
                && piecesAt(space(324)).size() == 1, piecesAt(space(324)) + topOf(324));
        List<String> fromDoor = droppedNear(323);
        check("and nothing of either has dropped", fromBed.equals(List.of("red_carpet")) && fromDoor.equals(List.of("red_carpet")),
                fromBed + " " + fromDoor);
    }

    private void placeCarpetAndMineIt(int x, double dx, double y, double z) {
        give("minecraft:red_carpet", 1);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(x + dx, y, z);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        check("a carpet goes in at " + x, piecesAt(space(x)).size() == 2, piecesAt(space(x)));
        look(x + 0.5, -59.97, 3.02);
        context.getInput().holdKey(options -> options.keyAttack);
        for (int tick = 0; tick < 40 && piecesAt(space(x)).size() == 2; tick++) {
            context.waitTick();
        }
        context.getInput().releaseKey(options -> options.keyAttack);
        context.waitTicks(8);
    }

    /** Every item lying within three blocks of a space or picked up by the player, by name, one entry for each item. */
    private List<String> droppedNear(int x) {
        return game.getServer().computeOnServer(server -> {
            List<String> names = new ArrayList<>();
            var stacks = new ArrayList<ItemStack>();
            server.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(space(x)).inflate(3)).forEach(item -> stacks.add(item.getItem()));
            server.getPlayerList().getPlayers().getFirst().getInventory().forEach(stacks::add);
            for (ItemStack stack : stacks) {
                for (int count = 0; count < stack.getCount(); count++) {
                    names.add(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath());
                }
            }
            return names.stream().sorted().toList();
        });
    }

    /** Mining a piece and giving up leaves the space as it was, and so does only saying which piece is meant. */
    private void givenUpMining() {
        smallPlacing(false);
        stand(328.5, -60, 1.2, 0, 30);
        command("fill 326 -61 0 330 -61 6 stone");
        placeSmall("minecraft:redstone", 328.5, 3.5);
        placeSmall("minecraft:lantern", 328.75, 3.75);
        command("setblock 327 -60 3 redstone_block");
        List<Piece> before = piecesAt(space(328));
        check("dust and a lantern share", before.size() == 2 && dustAt(328).contains("power=15"), before);
        look(328.75, -59.7, 3.6);
        context.getInput().holdKey(options -> options.keyAttack);
        context.waitTicks(4);
        check("dust stays the block in the world while a lantern beside it is mined", dustAt(328).contains("redstone_wire"), piecesAt(space(328)));
        context.getInput().releaseKey(options -> options.keyAttack);
        context.waitTicks(4);
        check("a space is the same after mining was given up", piecesAt(space(328)).equals(before), before + " -> " + piecesAt(space(328)));
        context.runOnClient(client -> net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                new com.thenathe.joinery.cells.CellNetworking.Focus(space(328), before.get(1))));
        context.waitTicks(4);
        check("and when a player only names a piece", piecesAt(space(328)).equals(before), before + " -> " + piecesAt(space(328)));
        smallPlacing(true);
    }

    /** Using or mining a dry piece of a space under water leaves the water. */
    private void wetSpaces() {
        stand(332.5, -60, 1.2, 0, 30);
        command("fill 331 -61 0 337 -61 6 stone");
        command("setblock 332 -60 3 oak_slab[waterlogged=true]");
        placeOn("minecraft:lever", 332.3, -59.5, 3.3);
        command("item replace entity @a weapon.mainhand with air");
        context.waitTicks(3);
        click(332.27, -59.35, 3.25);
        check("switching a lever on a slab under water keeps the water", piecesAt(space(332)).toString().contains("powered=true")
                && isWet(332), piecesAt(space(332)));

        stand(335.5, -60, 1.2, 0, 30);
        command("setblock 335 -60 3 oak_slab[waterlogged=true]");
        placeOn("minecraft:red_carpet", 335.5, -59.5, 3.3);
        check("a carpet lies on the slab", piecesAt(space(335)).size() == 2 && isWet(335), piecesAt(space(335)));
        look(335.5, -59.44, 3.3);
        context.getInput().holdKey(options -> options.keyAttack);
        for (int tick = 0; tick < 40 && piecesAt(space(335)).size() == 2; tick++) {
            context.waitTick();
        }
        context.getInput().releaseKey(options -> options.keyAttack);
        context.waitTicks(8);
        check("mining a carpet off a slab under water keeps the water", piecesAt(space(335)).size() == 1 && isWet(335), piecesAt(space(335)));
        command("setblock 332 -60 3 air");
        command("setblock 335 -60 3 air");
    }

    /** Two players mine two pieces of one space, and each gets the one they meant. */
    /** The cracks lie on the piece that is mined, whoever mines it, and never on the block the world has there. */
    private void cracks() {
        stand(334.5, -60, 1.2, 0, 30);
        command("fill 332 -61 0 336 -61 6 stone");
        command("setblock 334 -60 3 stone_brick_slab");
        placeOn("minecraft:oak_slab", 334.5, -59.5, 3.5);
        command("clear @a");
        List<Piece> pieces = piecesAt(space(334));
        Piece upper = pieces.stream().filter(piece -> piece.state().is(Blocks.OAK_SLAB)).findFirst().orElseThrow();
        Piece lower = pieces.stream().filter(piece -> piece.state().is(Blocks.STONE_BRICK_SLAB)).findFirst().orElseThrow();
        look(334.5, -59.2, 3.0);
        context.getInput().holdKey(options -> options.keyAttack);
        context.waitTicks(30);
        check("the cracks of the player's own mining are on the upper slab", crackedAt(334, context.computeOnClient(client -> client.player.getId()))
                .equals(upper.state()), piecesAt(space(334)));
        picture("cracks-upper");
        context.getInput().releaseKey(options -> options.keyAttack);
        context.waitTicks(4);
        int other = 99999;
        game.getServer().runOnServer(server -> {
            var player = server.getPlayerList().getPlayers().getFirst();
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player,
                    new com.thenathe.joinery.cells.CellNetworking.Mining(other, space(334), lower));
            server.overworld().destroyBlockProgress(other, space(334), 7);
        });
        context.waitTicks(4);
        check("another player's are on the slab under it", crackedAt(334, other).equals(lower.state()), crackedAt(334, other));
        picture("cracks-lower");
        game.getServer().runOnServer(server -> server.overworld().destroyBlockProgress(other, space(334), -1));
    }

    private net.minecraft.world.level.block.state.BlockState crackedAt(int x, int player) {
        return context.computeOnClient(client -> com.thenathe.joinery.client.MiningLook.of(
                new net.minecraft.client.renderer.state.level.BlockBreakingRenderState(space(x), client.level.getBlockState(space(x)), 5), player).blockState());
    }

    private void twoMiners() {
        stand(340.5, -60, 1.2, 0, 30);
        command("fill 338 -61 0 344 -61 6 stone");
        command("setblock 340 -60 3 oak_slab");
        placeOn("minecraft:lantern", 340.25, -59.5, 3.3);
        placeOn("minecraft:lantern", 340.75, -59.5, 3.3);
        List<Piece> before = piecesAt(space(340));
        check("a slab and two lanterns share", before.size() == 3, before);
        List<Piece> lanterns = before.stream().filter(piece -> piece.state().is(Blocks.LANTERN)).toList();
        List<List<Piece>> after = game.getServer().computeOnServer(server -> {
            var level = server.overworld();
            var player = server.getPlayerList().getPlayers().getFirst();
            var other = net.fabricmc.fabric.api.entity.FakePlayer.get(level);
            com.thenathe.joinery.cells.PieceMiner.of(player).joinery$mine(space(340), lanterns.get(0));
            com.thenathe.joinery.cells.PieceMiner.of(other).joinery$mine(space(340), lanterns.get(1));
            other.gameMode.destroyBlock(space(340));
            List<Piece> first = CellLevel.of(level).get(space(340)).pieces(level.getBlockState(space(340)));
            // The other player's piece is gone by now, so a second try takes nothing.
            com.thenathe.joinery.cells.PieceMiner.of(other).joinery$mine(space(340), lanterns.get(1));
            other.gameMode.destroyBlock(space(340));
            player.gameMode.destroyBlock(space(340));
            Cell left = CellLevel.of(level).get(space(340));
            return List.of(first, left == null ? List.of(new Piece(level.getBlockState(space(340)), 0, 0, 0)) : left.pieces(level.getBlockState(space(340))));
        });
        check("each player takes the piece they were mining", after.get(0).size() == 2 && !after.get(0).contains(lanterns.get(1))
                && after.get(1).size() == 1 && after.get(1).getFirst().state().is(Blocks.OAK_SLAB), before + " -> " + after);
        command("setblock 340 -60 3 air");
        command("kill @e[type=minecraft:item]");
        command("clear @a");
    }

    /** Set while another mod, as this driver plays it, refuses every click on a block. */
    private boolean refusing;

    /** Placing in a shared space asks the other mods first, counts as placing, and never happens twice. */
    private void refusedPlacing() {
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) ->
                refusing && !level.isClientSide() ? net.minecraft.world.InteractionResult.FAIL : net.minecraft.world.InteractionResult.PASS);
        stand(346.5, -60, 1.2, 0, 30);
        command("fill 344 -61 0 349 -61 6 stone");
        command("setblock 346 -60 3 oak_slab");
        command("setblock 348 -60 3 stone");
        refusing = true;
        placeOn("minecraft:lantern", 346.25, -59.5, 3.3);
        check("a mod that guards land keeps a lantern out of a shared space", piecesAt(space(346)).size() == 1 && held().getCount() == 4,
                piecesAt(space(346)) + " " + held());
        stand(348.5, -60, 1.2, 0, 30);
        placeOn("minecraft:item_frame", 348.3, -59.5, 3);
        check("and a frame off the grid", held().getCount() == 4, held());
        refusing = false;
        stand(346.5, -60, 1.2, 0, 30);
        int before = timesUsed(Items.LANTERN);
        placeOn("minecraft:lantern", 346.25, -59.5, 3.3);
        check("a placed piece counts as one use of its item", piecesAt(space(346)).size() == 2 && held().getCount() == 3
                && timesUsed(Items.LANTERN) == before + 1, piecesAt(space(346)) + " " + held() + " " + (timesUsed(Items.LANTERN) - before));

        // Clicks no game sends: far outside the block they name, and nowhere at all.
        for (double away : new double[] {4000, Double.NaN}) {
            context.runOnClient(client -> net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                    new com.thenathe.joinery.cells.CellNetworking.Place(net.minecraft.world.InteractionHand.MAIN_HAND,
                            new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(346.5 + away, -59.5, 3.5),
                                    net.minecraft.core.Direction.UP, space(346), false), false, true)));
        }
        context.waitTicks(10);
        check("a click far from its block loads nothing and places nothing", held().getCount() == 3 && game.getServer().computeOnServer(server ->
                server.overworld().getChunkSource().getChunkNow(4346 >> 4, 0) == null), held());
    }

    private int timesUsed(net.minecraft.world.item.Item item) {
        return game.getServer().computeOnServer(server -> server.getPlayerList().getPlayers().getFirst().getStats()
                .getValue(net.minecraft.stats.Stats.ITEM_USED.get(item)));
    }

    /** String does something, so it never shares, and with the rule off nothing goes in with it either. */
    private void string() {
        stand(352.5, -60, 1.2, 0, 30);
        command("fill 350 -61 0 356 -61 6 stone");
        command("setblock 352 -60 3 joinery:vertical_slab/minecraft/oak_slab[facing=south]");
        placeOn("minecraft:string", 352.3, -60, 3.15);
        check("string doesn't go in with a slab", piecesAt(space(352)).size() == 1, piecesAt(space(352)));
        setRedstoneRule(false);
        command("setblock 354 -60 3 tripwire");
        stand(354.5, -60, 1.2, 0, 30);
        placeOn("minecraft:red_carpet", 354.3, -60, 3.15);
        check("nothing goes in with string while the rule is off", dustAt(354).contains("tripwire") && piecesAt(space(354)).size() == 1,
                piecesAt(space(354)));
        setRedstoneRule(true);
    }

    /** An explosion takes the whole of a space, with the drops of each piece. */
    private void explosions() {
        stand(360.5, -60, 1.2, 0, 30);
        command("fill 356 -61 0 366 -61 6 obsidian");
        give("minecraft:lantern", 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        for (double[] at : new double[][] {{0.25, 3.75}, {0.75, 3.75}, {0.25, 3.25}, {0.75, 3.25}}) {
            click(360 + at[0], -60, at[1]);
        }
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        placeSmallLine(361);
        check("lanterns and dust stand", piecesAt(space(360)).size() == 4 && smallAt(space(361)).size() == 2,
                piecesAt(space(360)) + " " + piecesAt(space(361)));
        command("clear @a");
        command("tp @a 380.5 -60 1.2 0 30");
        game.getServer().runOnServer(server -> {
            var level = server.overworld();
            level.explode(null, 361, -58.9, 4.6, 2.5f, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
        });
        context.waitTicks(5);
        List<String> dropped = droppedNear(360);
        check("an explosion takes everything in a space", dustAt(360).contains("minecraft:air") && dustAt(361).contains("minecraft:air")
                && cellAt(space(360)) == null && cellAt(space(361)) == null, piecesAt(space(360)) + " " + piecesAt(space(361)));
        check("and leaves the drops of each piece", dropped.equals(List.of("lantern", "lantern", "lantern", "lantern", "redstone", "redstone")), dropped);
        command("kill @e[type=minecraft:item]");
    }

    /** Water carries small redstone off, and leaves a slab that shared its space. */
    private void washedAway() {
        stand(370.5, -60, 1.2, 0, 30);
        command("fill 367 -61 0 376 -61 6 stone");
        command("setblock 370 -60 3 oak_slab[type=top]");
        placeSmall("minecraft:redstone", 370.3, 3.15);
        placeSmall("minecraft:redstone", 371.3, 3.3);
        check("small dust lies under a slab and in the open", smallAt(space(370)).size() == 1 && smallAt(space(371)).size() == 1,
                piecesAt(space(370)) + " " + piecesAt(space(371)));
        command("setblock 372 -60 3 water");
        context.waitTicks(40);
        check("water washes small dust away", smallAt(space(371)).isEmpty() && dustAt(371).contains("water"), piecesAt(space(371)));
        check("and leaves the slab above it", smallAt(space(370)).isEmpty() && dustAt(370).contains("oak_slab"), piecesAt(space(370)));
        command("setblock 372 -60 3 air");
        context.waitTicks(40);
        command("kill @e[type=minecraft:item]");
    }

    /** Candles are lit and put out in a shared space, and pots take and give their plant. */
    private void candlesAndPots() {
        stand(380.5, -60, 1.2, 0, 30);
        command("fill 378 -61 0 384 -61 6 stone");
        command("setblock 380 -60 3 oak_slab");
        placeOn("minecraft:candle", 380.25, -59.5, 3.3);
        placeOn("minecraft:flower_pot", 380.75, -59.5, 3.3);
        check("a candle and a pot stand on a slab", piecesAt(space(380)).size() == 3, piecesAt(space(380)));
        give("minecraft:flint_and_steel", 1);
        click(380.25, -59.3, 3.25);
        check("flint and steel lights the candle", piecesAt(space(380)).toString().contains("lit=true"), piecesAt(space(380)));
        check("its light counts", blockLight(space(380)).equals(List.of(3, 3)), blockLight(space(380)));
        command("item replace entity @a weapon.mainhand with air");
        context.waitTicks(3);
        click(380.25, -59.3, 3.25);
        check("a hand puts it out", piecesAt(space(380)).toString().contains("lit=false"), piecesAt(space(380)));
        give("minecraft:poppy", 2);
        click(380.75, -59.3, 3.2);
        check("a poppy goes into the pot", has(space(380), Blocks.POTTED_POPPY) && held().getCount() == 1
                && dustAt(380).contains("oak_slab"), piecesAt(space(380)) + " " + held());
        command("item replace entity @a weapon.mainhand with air");
        context.waitTicks(3);
        click(380.75, -59.3, 3.2);
        check("and comes out again", has(space(380), Blocks.FLOWER_POT) && held().is(Items.POPPY), piecesAt(space(380)) + " " + held());
        check("the client sees the same", context.computeOnClient(client -> CellLevel.of(client.level).get(space(380)).pieces(
                client.level.getBlockState(space(380)))).equals(piecesAt(space(380))), "");
    }

    private boolean has(BlockPos pos, net.minecraft.world.level.block.Block block) {
        return piecesAt(pos).stream().anyMatch(piece -> piece.state().is(block));
    }

    /** A copy of the blocks alone leaves ports without pieces, which go away and are never in the way. */
    private void strayPorts() {
        stand(386.5, -60, 1.2, 0, 30);
        placeSmallLine(386);
        command("clone 386 -60 3 386 -60 3 388 -60 3");
        context.waitTicks(3);
        check("a copied port without pieces goes away", dustAt(388).contains("minecraft:air") && smallAt(space(386)).size() == 2, dustAt(388));
        // Both on one tick, before the port is cleared away.
        boolean replaceable = game.getServer().computeOnServer(server -> {
            var level = server.overworld();
            level.setBlock(space(388), com.thenathe.joinery.cells.Mini.port().defaultBlockState(), 2);
            var player = server.getPlayerList().getPlayers().getFirst();
            var context = new net.minecraft.world.item.context.BlockPlaceContext(player, net.minecraft.world.InteractionHand.MAIN_HAND,
                    new ItemStack(Items.STONE), new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(space(388)),
                    net.minecraft.core.Direction.UP, space(388), true));
            return level.getBlockState(space(388)).canBeReplaced(context);
        });
        context.waitTicks(3);
        check("and a block can be placed there meanwhile", replaceable && dustAt(388).contains("minecraft:air"), replaceable + dustAt(388));
    }

    /** What the rest of the game and other mods are told about spaces and shapes. */
    private void smallThings() {
        stand(392.5, -60, 1.2, 0, 30);
        command("fill 390 -61 0 396 -61 6 stone");
        placeSmall("minecraft:redstone", 392.25, 3.25);
        placeSmall("minecraft:oak_fence", 392.75, 3.75);
        List<String> wrong = game.getServer().computeOnServer(server -> {
            List<String> found = new ArrayList<>();
            var level = server.overworld();
            var host = level.getBlockState(space(392));
            if (!com.thenathe.joinery.api.JoineryApi.isSmallRedstonePort(host) || !host.hasLargeCollisionShape()) {
                found.add("the port doesn't say that a fence may stand in its space: " + host);
            }
            var sizes = com.thenathe.joinery.api.JoineryApi.piecesAt(level, space(392), host).stream()
                    .map(com.thenathe.joinery.api.JoineryApi::sizeOf).sorted().toList();
            if (!sizes.equals(List.of(0.5f, 1f, 1f))) {
                found.add("sizes " + sizes);
            }
            if (!level.noCollision(new net.minecraft.world.phys.AABB(392.1, -58.9, 3.1, 392.3, -58.7, 3.3))
                    || level.noCollision(new net.minecraft.world.phys.AABB(392.7, -58.9, 3.7, 392.8, -58.7, 3.8))) {
                found.add("the fence isn't one and a half blocks high");
            }
            var burning = net.fabricmc.fabric.api.registry.FlammableBlockRegistry.getDefaultInstance();
            var slab = burning.get(Blocks.OAK_SLAB);
            var upright = burning.get(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(Shapes.id("vertical_slab/minecraft/oak_slab")));
            var stone = burning.get(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(Shapes.id("vertical_slab/minecraft/stone_slab")));
            if (slab.getBurnOdds() == 0 || !slab.equals(upright) || stone.getBurnOdds() != 0) {
                found.add("a vertical oak slab burns otherwise than an oak slab");
            }
            return found;
        });
        check("other mods and the game hear what is in a space", wrong.isEmpty(), wrong);
    }

    void placeOn(String item, double x, double y, double z) {
        give(item, 4);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        click(x, y, z);
        context.getInput().releaseKey(InputConstants.KEY_LALT);
    }

    private boolean isWet(int x) {
        return game.getServer().computeOnServer(server -> server.overworld().getFluidState(space(x))
                .isSourceOfType(net.minecraft.world.level.material.Fluids.WATER));
    }

    /** The host first, as it stands in the space, then the other pieces. */
    List<Piece> piecesAt(BlockPos pos) {
        return game.getServer().computeOnServer(server -> {
            var host = server.overworld().getBlockState(pos);
            Cell cell = CellLevel.of(server.overworld()).get(pos);
            return cell == null ? List.of(new Piece(host, 0, 0, 0)) : cell.pieces(host);
        });
    }

    private void server(java.util.function.Consumer<ServerPlayer> action) {
        game.getServer().runOnServer(server -> action.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    void command(String command) {
        game.getServer().runCommand(command);
    }

    void give(String item, int count) {
        command("item replace entity @a weapon.mainhand with " + item + " " + count);
        context.waitTicks(3);
    }

    void stand(double x, double y, double z, float yaw, float pitch) {
        if (y > -60) {
            command("fill %d %d %d %d %d %d barrier".formatted((int) Math.floor(x), (int) y - 1, (int) Math.floor(z),
                    (int) Math.floor(x), (int) y - 1, (int) Math.floor(z)));
        }
        command("tp @a %s %s %s %s %s".formatted(x, y, z, yaw, pitch));
        context.waitTicks(10);
    }

    void look(double x, double y, double z) {
        context.runOnClient(client -> {
            var eye = client.player.getEyePosition();
            double dx = x - eye.x;
            double dy = y - eye.y;
            double dz = z - eye.z;
            client.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
            client.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
        });
        context.waitTicks(2);
    }

    void click(double x, double y, double z) {
        look(x, y, z);
        context.getInput().pressKey(options -> options.keyUse);
        context.waitTicks(6);
    }

    private void mine() {
        // Long enough for a lantern or slab by hand; the hold stops as soon as something changes.
        List<Piece> before = pieces();
        context.getInput().holdKey(options -> options.keyAttack);
        for (int tick = 0; tick < 200 && pieces().equals(before) && !hostIs(Blocks.AIR); tick++) {
            context.waitTick();
        }
        context.getInput().releaseKey(options -> options.keyAttack);
        context.waitTicks(8);
    }

    private void mineAll() {
        for (int round = 0; round < 4 && !hostIs(Blocks.AIR); round++) {
            var center = pieces().getFirst().outline().bounds().getCenter();
            look(TABLE.getX() + center.x, TABLE.getY() + center.y, TABLE.getZ() + center.z);
            mine();
        }
    }

    private Cell cell() {
        return cellAt(TABLE);
    }

    private Cell cellAt(BlockPos pos) {
        return game.getServer().computeOnServer(server -> CellLevel.of(server.overworld()).get(pos));
    }

    private List<Piece> pieces() {
        Cell cell = cell();
        var host = game.getServer().computeOnServer(server -> server.overworld().getBlockState(TABLE));
        return cell == null ? List.of(new Piece(host, 0, 0, 0)) : cell.pieces(host).stream()
                .sorted(java.util.Comparator.comparing(Piece::toString)).toList();
    }

    private boolean hostIs(net.minecraft.world.level.block.Block block) {
        return game.getServer().computeOnServer(server -> server.overworld().getBlockState(TABLE).is(block));
    }

    private String describe() {
        return pieces().toString();
    }

    private ItemStack held() {
        return game.getServer().computeOnServer(server -> server.getPlayerList().getPlayers().getFirst().getMainHandItem().copy());
    }

    void picture(String name) {
        context.takeScreenshot(name);
    }

    void check(String name, boolean passed, Object detail) {
        checks.put(name, passed ? "ok" : "FAILED: " + detail);
        if (!passed) {
            failures.add(name + ": " + detail);
        }
    }

    private void write() {
        if (watch != null) {
            System.out.println("[joinery-qa] compared " + watch.compared() + " connections of small redstone");
            check("what small redstone remembers of its connections was right after every tick", watch.wrong().isEmpty(), watch.wrong());
        }
        Map<String, Object> result = Map.of("passed", failures.isEmpty(), "failures", failures, "checks", checks);
        try {
            Files.writeString(Path.of("joinery-qa-result.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result));
        } catch (java.io.IOException problem) {
            throw new java.io.UncheckedIOException(problem);
        }
    }
}

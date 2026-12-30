package com.thenathe.joinery.qa;

import com.mojang.blaze3d.platform.InputConstants;
import com.thenathe.joinery.cells.Cell;
import com.thenathe.joinery.cells.CellLevel;
import com.thenathe.joinery.client.ClientConfig;
import com.thenathe.joinery.client.PlacementGhost;
import com.thenathe.joinery.frame.BuildingFrame;
import com.thenathe.joinery.shapes.ShapeKind;
import com.thenathe.joinery.shapes.Shapes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The building frame, from the crafting table to the block that is put down and picked up again. The scenario "frames" runs only these. */
final class FrameChecks {
    private static final int ROW = 4;

    private final JoineryQa qa;

    FrameChecks(JoineryQa qa) {
        this.qa = qa;
    }

    void run() {
        qa.stand(628.5, -60, 1.5, 0, 30);
        qa.context.waitTicks(20);
        qa.command("fill 596 -61 0 660 -61 9 stone");
        qa.command("fill 596 -60 0 660 -56 9 air");
        qa.command("gamemode survival @a");
        client(config -> config.visualHelper = true);
        crafting();
        listed();
        placesWhatTheGhostShows();
        mixesByCount();
        choosesShapes();
        sharesSpaces();
        nothingToPlace();
        movesOnFromWhatDoesNotFit();
        creative();
        toBlocks();
        dispensed();
        putDown();
        sneaking();
        reopened();
        if (FabricLoader.getInstance().isModLoaded("vanilla_plus_features")) {
            openedFromTheInventory();
        }
        client(config -> config.visualHelper = false);
        qa.command("clear @a");
        // The checks after these build near the spawn, which has to be loaded again first.
        qa.stand(2.5, -60, 3.2, 0, 30);
        qa.context.waitTicks(20);
        qa.game.getConnection().waitForChunksRender();
    }

    private void client(Consumer<ClientConfig> change) {
        qa.context.runOnClient(client -> change.accept(ClientConfig.get()));
    }

    private <T> T server(Function<ServerPlayer, T> action) {
        return qa.game.getServer().computeOnServer(server -> action.apply(server.getPlayerList().getPlayers().getFirst()));
    }

    private static ItemStack filled(Item box, ItemStack... contents) {
        ItemStack stack = new ItemStack(box);
        stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(contents)));
        return stack;
    }

    private void hold(Function<ServerPlayer, ItemStack> made) {
        server(player -> {
            player.getInventory().setItem(player.getInventory().getSelectedSlot(), made.apply(player));
            return null;
        });
        qa.context.waitTicks(4);
    }

    private ItemStack held() {
        return server(player -> player.getMainHandItem().copy());
    }

    private static int count(ItemStack frame, Item item) {
        return BuildingFrame.contentsOf(frame).nonEmptyItemCopyStream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static int count(ItemStack frame) {
        return BuildingFrame.contentsOf(frame).nonEmptyItemCopyStream().mapToInt(ItemStack::getCount).sum();
    }

    private BlockState blockAt(BlockPos pos) {
        return qa.game.getServer().computeOnServer(server -> server.overworld().getBlockState(pos));
    }

    private Map<BlockPos, BlockState> ghost() {
        qa.context.waitTicks(3);
        return qa.context.computeOnClient(client -> {
            Map<BlockPos, BlockState> shown = new HashMap<>();
            PlacementGhost.shown().forEach(part -> shown.put(part.pos(), part.piece().state()));
            return shown;
        });
    }

    private static BlockPos at(int x) {
        return new BlockPos(x, -60, ROW);
    }

    private void clickFloor(int x) {
        qa.click(x + 0.5, -60, ROW + 0.5);
    }

    private void standAt(int x) {
        qa.stand(x + 0.5, -60, 1.5, 0, 30);
    }

    /** Opens the switcher and scrolls through it as a strip, forwards or back. */
    private void scroll(int steps, String picture) {
        qa.context.getInput().holdKey(InputConstants.KEY_V);
        qa.context.waitTicks(5);
        for (int step = 0; step < Math.abs(steps); step++) {
            qa.context.getInput().scroll(steps > 0 ? -1 : 1);
            qa.context.waitTicks(1);
        }
        qa.context.waitTicks(3);
        if (picture != null) {
            qa.picture(picture);
        }
        qa.context.getInput().releaseKey(InputConstants.KEY_V);
        qa.context.waitTicks(6);
    }

    private String actionBar() {
        return qa.context.computeOnClient(client -> {
            try {
                var field = client.gui.hud.getClass().getDeclaredField("overlayMessageString");
                field.setAccessible(true);
                Component message = (Component) field.get(client.gui.hud);
                return message == null ? "" : message.getString();
            } catch (ReflectiveOperationException problem) {
                return problem.toString();
            }
        });
    }

    private void crafting() {
        ItemStack box = filled(Items.SHULKER_BOX, new ItemStack(Items.STONE, 5), ItemStack.EMPTY, new ItemStack(Items.ANDESITE, 2));
        box.set(DataComponents.CUSTOM_NAME, Component.literal("Walls"));
        ItemStack made = craft(box, new ItemStack(Items.SCAFFOLDING));
        qa.check("a filled shulker box and scaffolding make a building frame with the same contents", made.is(BuildingFrame.ITEM)
                && made.get(DataComponents.CONTAINER).equals(box.get(DataComponents.CONTAINER)) && made.getCount() == 1
                && made.getHoverName().getString().equals("Walls"), made + " " + made.getComponentsPatch());
        ItemStack fromDyed = craft(new ItemStack(Items.SCAFFOLDING), ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.RED)));
        qa.check("a dyed box anywhere in the grid does too", fromDyed.is(BuildingFrame.ITEM), fromDyed);
        qa.check("a frame isn't a box to make another from", craft(new ItemStack(BuildingFrame.ITEM), new ItemStack(Items.SCAFFOLDING)).isEmpty(), "");
        qa.check("a frame can't go inside a box, and only one is in a slot", !new ItemStack(BuildingFrame.ITEM).getItem().canFitInsideContainerItems()
                && new ItemStack(BuildingFrame.ITEM).getMaxStackSize() == 1, "");
    }

    private ItemStack craft(ItemStack... grid) {
        List<ItemStack> cells = new ArrayList<>(List.of(grid));
        while (cells.size() < 4) {
            cells.add(ItemStack.EMPTY);
        }
        return qa.game.getServer().computeOnServer(server -> {
            CraftingInput input = CraftingInput.of(2, 2, cells);
            return server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, server.overworld())
                    .map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
        });
    }

    private void listed() {
        qa.context.runOnClient(client -> {
            CreativeModeTabs.tryRebuildTabContents(client.player.connection.enabledFeatures(), false, client.level.registryAccess());
            long tabs = CreativeModeTabs.allTabs().stream().filter(tab -> tab != CreativeModeTabs.searchTab()
                    && tab.getDisplayItems().stream().anyMatch(stack -> stack.is(BuildingFrame.ITEM))).count();
            boolean found = CreativeModeTabs.searchTab().getDisplayItems().stream().anyMatch(stack -> stack.is(BuildingFrame.ITEM));
            qa.check("the creative inventory lists the frame once", tabs == 1 && found, tabs + " " + found);
        });
    }

    private void placesWhatTheGhostShows() {
        hold(player -> filled(BuildingFrame.ITEM, new ItemStack(Items.OAK_PLANKS, 8), new ItemStack(Items.STONE, 8),
                new ItemStack(Items.STICK, 8), new ItemStack(Items.BRICK_STAIRS, 8), new ItemStack(Items.POWDER_SNOW_BUCKET)));
        List<String> wrong = new ArrayList<>();
        List<Block> placed = new ArrayList<>();
        for (int x = 600; x < 612; x++) {
            standAt(x);
            qa.look(x + 0.5, -60, ROW + 0.5);
            ItemStack before = held();
            Map<BlockPos, BlockState> shown = ghost();
            if (x == 603) {
                qa.picture("frame-ghost");
            }
            clickFloor(x);
            BlockState state = blockAt(at(x));
            placed.add(state.getBlock());
            if (!Map.of(at(x), state).equals(shown) || count(held()) != count(before) - 1
                    || count(held(), state.getBlock().asItem()) != count(before, state.getBlock().asItem()) - 1) {
                wrong.add(x + ": " + shown + " " + state);
            }
        }
        qa.check("the ghost shows the block that is placed, and one of it leaves the frame", wrong.isEmpty(), wrong);
        qa.check("the blocks change from click to click", placed.stream().distinct().count() > 1, placed);
        qa.check("only blocks are placed", count(held(), Items.STICK) == 8 && count(held(), Items.POWDER_SNOW_BUCKET) == 1, held().getComponentsPatch());
        ItemStack onClient = qa.context.computeOnClient(client -> client.player.getMainHandItem().copy());
        qa.check("the client holds the same frame as the server", ItemStack.matches(onClient, held()), onClient.getComponentsPatch() + " " + held().getComponentsPatch());
        qa.picture("frame-mixed-row");
    }

    private void mixesByCount() {
        BlockPos spot = at(614);
        standAt(614);
        hold(player -> filled(BuildingFrame.ITEM, new ItemStack(Items.STONE, 64), new ItemStack(Items.STONE, 64),
                new ItemStack(Items.STONE, 64), new ItemStack(Items.ANDESITE, 64)));
        Map<Block, Integer> survival = server(player -> placeMany(player, spot, 160));
        int left = count(held());
        hold(player -> filled(BuildingFrame.ITEM, new ItemStack(Items.STONE, 48), new ItemStack(Items.ANDESITE, 16)));
        qa.command("gamemode creative @a");
        Map<Block, Integer> creative = server(player -> placeMany(player, spot, 1000));
        qa.command("gamemode survival @a");
        qa.check("160 blocks leave the frame, about three in four of them stone", left == 96 && survival.values().stream().mapToInt(Integer::intValue).sum() == 160
                && Math.abs(survival.getOrDefault(Blocks.STONE, 0) - 120) < 20, survival + " left " + left);
        qa.check("over 1000 blocks the mix is three to one", Math.abs(creative.getOrDefault(Blocks.STONE, 0) - 750) < 50
                && creative.size() == 2, creative);
        System.out.println("[joinery-qa] frame mix, three to one: " + survival + " " + creative);
    }

    /** Clicks the floor again and again as the server does it for a player's click, clearing the spot each time. */
    private static Map<Block, Integer> placeMany(ServerPlayer player, BlockPos spot, int times) {
        Map<Block, Integer> placed = new HashMap<>();
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(spot.below()).add(0, 0.5, 0), Direction.UP, spot.below(), false);
        for (int time = 0; time < times; time++) {
            player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            placed.merge(player.level().getBlockState(spot).getBlock(), 1, Integer::sum);
            player.level().setBlockAndUpdate(spot, Blocks.AIR.defaultBlockState());
        }
        return placed;
    }

    private void choosesShapes() {
        standAt(617);
        hold(player -> filled(BuildingFrame.ITEM, new ItemStack(Items.OAK_PLANKS, 8), new ItemStack(Items.STONE_BRICKS, 8), new ItemStack(Items.DIRT, 64)));
        qa.context.getInput().holdKey(InputConstants.KEY_V);
        qa.context.waitTicks(5);
        qa.picture("frame-wheel");
        double scale = qa.context.computeOnClient(client -> (double) client.getWindow().getGuiScale());
        int width = qa.context.computeOnClient(client -> client.getWindow().getGuiScaledWidth());
        int height = qa.context.computeOnClient(client -> client.getWindow().getGuiScaledHeight());
        // The last of ten entries lies up and to the left.
        qa.context.getInput().setCursorPos((width / 2.0 - 37) * scale, ((height - 32) / 2.0 - 51) * scale);
        qa.context.waitTicks(3);
        qa.picture("frame-wheel-itself");
        qa.context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        qa.context.getInput().releaseKey(InputConstants.KEY_V);
        qa.context.waitTicks(5);
        qa.check("leaving the switcher changes nothing", !BuildingFrame.isPutDown(held()) && BuildingFrame.shapeOf(held()) == null, held().getComponentsPatch());

        scroll(2, "frame-strip-stairs");
        qa.check("the switcher sets the shape and the frame keeps its contents", held().is(BuildingFrame.ITEM)
                && BuildingFrame.shapeOf(held()) == ShapeKind.STAIRS && count(held()) == 80, held().getComponentsPatch());
        List<Block> placed = new ArrayList<>();
        for (int x = 617; x < 623; x++) {
            standAt(x);
            clickFloor(x);
            placed.add(blockAt(at(x)).getBlock());
        }
        qa.check("blocks inside are placed as stairs, and dirt, which has none, is left out", placed.stream().allMatch(block ->
                block == Blocks.OAK_STAIRS || block == Blocks.STONE_BRICK_STAIRS) && count(held()) == 74 && count(held(), Items.DIRT) == 64, placed);
        qa.picture("frame-stairs");

        for (ShapeKind kind : ShapeKind.values()) {
            hold(player -> {
                ItemStack frame = filled(BuildingFrame.ITEM, new ItemStack(Items.COBBLESTONE_SLAB, 8));
                frame.set(BuildingFrame.SHAPE, kind);
                return frame;
            });
            qa.command("setblock 624 -60 %d air".formatted(ROW));
            standAt(624);
            clickFloor(624);
            Block expected = Block.byItem(Shapes.familyOf(Items.COBBLESTONE).get(kind));
            qa.check("a slab inside is placed as " + kind.id(), blockAt(at(624)).is(expected) && count(held()) == 7, blockAt(at(624)));
        }
        qa.context.runOnClient(client -> client.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(client.player)));
        hoverHotbar(0);
        qa.picture("frame-tooltip");
        qa.context.setScreen(() -> null);
    }

    private void hoverHotbar(int slot) {
        double scale = qa.context.computeOnClient(client -> (double) client.getWindow().getGuiScale());
        int width = qa.context.computeOnClient(client -> client.getWindow().getGuiScaledWidth());
        int height = qa.context.computeOnClient(client -> client.getWindow().getGuiScaledHeight());
        qa.context.getInput().setCursorPos(((width - 176) / 2 + 16 + slot * 18) * scale, ((height - 166) / 2 + 150) * scale);
        qa.context.waitTicks(4);
    }

    private Cell cellAt(BlockPos pos) {
        return qa.game.getServer().computeOnServer(server -> CellLevel.of(server.overworld()).get(pos));
    }

    private void sharesSpaces() {
        BlockPos spot = at(627);
        standAt(627);
        hold(player -> filled(BuildingFrame.ITEM, new ItemStack(Items.LANTERN, 8), new ItemStack(Items.CANDLE, 8), new ItemStack(Items.FLOWER_POT, 8)));
        List<String> wrong = new ArrayList<>();
        qa.context.getInput().holdKey(InputConstants.KEY_LALT);
        for (double[] quarter : new double[][] {{0.25, 0.75}, {0.75, 0.75}, {0.25, 0.25}, {0.75, 0.25}}) {
            double x = 627 + quarter[0];
            double z = ROW + quarter[1];
            qa.look(x, -60, z);
            Map<BlockPos, BlockState> shown = ghost();
            qa.click(x, -60, z);
            boolean there = shown.size() == 1 && shown.containsKey(spot)
                    && qa.piecesAt(spot).stream().anyMatch(piece -> piece.state().is(shown.get(spot).getBlock()));
            if (!there) {
                wrong.add(shown + " " + qa.piecesAt(spot));
            }
        }
        qa.context.getInput().releaseKey(InputConstants.KEY_LALT);
        qa.check("with shared placing a frame fills the quarters with what the ghost shows", wrong.isEmpty() && qa.piecesAt(spot).size() == 4
                && count(held()) == 20, wrong + " " + qa.piecesAt(spot) + " " + count(held()));
        qa.picture("frame-quarters");

        standAt(629);
        hold(player -> {
            ItemStack frame = filled(BuildingFrame.ITEM, new ItemStack(Items.OAK_PLANKS, 8), new ItemStack(Items.STONE_BRICKS, 8));
            frame.set(BuildingFrame.SHAPE, ShapeKind.VERTICAL_SLAB);
            return frame;
        });
        qa.click(629.5, -60, ROW + 0.9);
        qa.click(629.5, -60, ROW + 0.2);
        qa.check("upright slabs from a frame fill up a space without a key", cellAt(at(629)) != null && qa.piecesAt(at(629)).size() == 2
                && count(held()) == 14, qa.piecesAt(at(629)) + " " + count(held()));
    }

    private void nothingToPlace() {
        standAt(631);
        hold(player -> new ItemStack(BuildingFrame.ITEM));
        qa.look(631.5, -60, ROW + 0.5);
        Map<BlockPos, BlockState> shown = ghost();
        clickFloor(631);
        qa.check("an empty frame places nothing and says so", blockAt(at(631)).isAir() && shown.isEmpty()
                && actionBar().equals("The building frame is empty"), blockAt(at(631)) + " " + shown + " " + actionBar());
        qa.picture("frame-empty");
        hold(player -> filled(BuildingFrame.ITEM, new ItemStack(Items.STICK, 3)));
        clickFloor(631);
        qa.check("so does one without a block", blockAt(at(631)).isAir() && actionBar().equals("There are no blocks in the building frame"), actionBar());
        hold(player -> {
            ItemStack frame = filled(BuildingFrame.ITEM, new ItemStack(Items.DIRT, 3));
            frame.set(BuildingFrame.SHAPE, ShapeKind.STAIRS);
            return frame;
        });
        clickFloor(631);
        qa.check("and one with nothing in the chosen shape", blockAt(at(631)).isAir() && count(held()) == 3
                && actionBar().equals("Nothing in the building frame comes in this shape: Stairs"), actionBar());
    }

    private void movesOnFromWhatDoesNotFit() {
        standAt(633);
        hold(player -> filled(BuildingFrame.ITEM, new ItemStack(Items.POPPY, 60), new ItemStack(Items.STONE, 20)));
        int clicks = 0;
        while (blockAt(at(633)).isAir() && clicks < 40) {
            clickFloor(633);
            clicks++;
        }
        qa.check("a flower that can't stand on stone doesn't hold up the stone", blockAt(at(633)).is(Blocks.STONE)
                && count(held(), Items.POPPY) == 60 && count(held(), Items.STONE) == 19, clicks + " " + blockAt(at(633)));
    }

    private void creative() {
        qa.command("gamemode creative @a");
        hold(player -> filled(BuildingFrame.ITEM, new ItemStack(Items.STONE, 4), new ItemStack(Items.ANDESITE, 4)));
        for (int x = 635; x < 638; x++) {
            standAt(x);
            clickFloor(x);
        }
        qa.check("in creative the frame keeps its blocks", !blockAt(at(635)).isAir() && !blockAt(at(636)).isAir() && !blockAt(at(637)).isAir()
                && count(held()) == 8, count(held()));
        qa.command("gamemode survival @a");
    }

    private void toBlocks() {
        hold(player -> {
            ItemStack carried = filled(BuildingFrame.ITEM, new ItemStack(Items.OAK_STAIRS, 9));
            carried.set(BuildingFrame.SHAPE, ShapeKind.SLAB);
            player.getInventory().setItem(20, carried);
            return filled(BuildingFrame.ITEM, new ItemStack(Items.OAK_STAIRS, 9));
        });
        qa.context.getInput().pressKey(InputConstants.KEY_B);
        qa.context.waitTicks(8);
        ItemStack carried = server(player -> player.getInventory().getItem(20).copy());
        qa.check("the key for blocks reaches into a carried frame as into a shulker box, and leaves the frame", carried.is(BuildingFrame.ITEM)
                && BuildingFrame.shapeOf(carried) == ShapeKind.SLAB && count(carried, Items.OAK_PLANKS) == 9, carried.getComponentsPatch());
        qa.check("and leaves the held one alone", count(held(), Items.OAK_STAIRS) == 9, held().getComponentsPatch());
        qa.command("clear @a");
    }

    private void dispensed() {
        BlockPos dispenser = at(640);
        qa.command("setblock 640 -60 %d dispenser[facing=up]".formatted(ROW));
        qa.game.getServer().runOnServer(server -> ((net.minecraft.world.Container) server.overworld().getBlockEntity(dispenser))
                .setItem(0, filled(BuildingFrame.ITEM, new ItemStack(Items.STONE, 3))));
        qa.command("setblock 641 -60 %d redstone_block".formatted(ROW));
        qa.context.waitTicks(10);
        qa.check("a dispenser puts a frame down as it does a shulker box", blockAt(dispenser.above()).is(BuildingFrame.BLOCK), blockAt(dispenser.above()));
    }

    private ItemContainerContents placedContents(BlockPos pos) {
        return qa.game.getServer().computeOnServer(server -> server.overworld().getBlockEntity(pos) instanceof ShulkerBoxBlockEntity box
                ? box.collectComponents().get(DataComponents.CONTAINER) : null);
    }

    private void putDown() {
        BlockPos spot = at(644);
        standAt(644);
        hold(player -> {
            ItemStack frame = filled(BuildingFrame.ITEM, new ItemStack(Items.OAK_PLANKS, 8), new ItemStack(Items.STONE_BRICKS, 9));
            frame.set(BuildingFrame.SHAPE, ShapeKind.SLAB);
            return frame;
        });
        ItemContainerContents contents = BuildingFrame.contentsOf(held());
        // From the slab, the fourth entry, back over the first to the last.
        scroll(-4, "frame-strip-itself");
        qa.check("the entry with the X keeps the shape for later", BuildingFrame.isPutDown(held()) && BuildingFrame.shapeOf(held()) == ShapeKind.SLAB,
                held().getComponentsPatch());
        clickFloor(644);
        qa.check("with it, a click puts the frame itself down with its contents", blockAt(spot).is(BuildingFrame.BLOCK) && held().isEmpty()
                && contents.equals(placedContents(spot)), blockAt(spot) + " " + held() + " " + placedContents(spot));
        qa.look(644.5, -59.4, ROW + 0.2);
        qa.picture("frame-closed");
        clickFloorBlock(644);
        qa.context.waitTicks(12);
        String title = qa.context.computeOnClient(client -> client.gui.screen() == null ? "" : client.gui.screen().getTitle().getString());
        boolean open = server(player -> player.containerMenu instanceof ShulkerBoxMenu
                && player.containerMenu.getSlot(1).getItem().is(Items.STONE_BRICKS) && player.containerMenu.getSlot(1).getItem().getCount() == 9);
        qa.check("the frame opens like a shulker box, with its contents and its own name", open && title.equals("Building Frame"), open + " " + title);
        qa.picture("frame-open-screen");
        // The lid is up as long as someone looks inside, so the picture is taken with the screen out of the way.
        qa.context.runOnClient(client -> client.gui.setScreen(null));
        qa.context.waitTicks(4);
        qa.picture("frame-open");
        server(player -> {
            player.containerMenu.getSlot(5).set(new ItemStack(Items.BRICKS, 11));
            player.closeContainer();
            return null;
        });
        qa.context.waitTicks(20);

        qa.command("give @a iron_pickaxe");
        qa.context.waitTicks(4);
        qa.look(644.5, -59.4, ROW + 0.2);
        qa.context.getInput().holdKey(options -> options.keyAttack);
        for (int tick = 0; tick < 200 && blockAt(spot).is(BuildingFrame.BLOCK); tick++) {
            qa.context.waitTick();
        }
        qa.context.getInput().releaseKey(options -> options.keyAttack);
        qa.context.waitTicks(4);
        ItemStack dropped = droppedNear(spot);
        qa.check("breaking it in survival drops the frame with its contents, back in the shape it built", dropped.is(BuildingFrame.ITEM)
                && count(dropped, Items.OAK_PLANKS) == 8 && count(dropped, Items.BRICKS) == 11 && count(dropped) == 28
                && BuildingFrame.shapeOf(dropped) == ShapeKind.SLAB && !BuildingFrame.isPutDown(dropped), dropped + " " + dropped.getComponentsPatch());
        qa.command("kill @e[type=item]");
        qa.command("clear @a");

        qa.command("gamemode creative @a");
        hold(player -> {
            ItemStack frame = filled(BuildingFrame.ITEM, new ItemStack(Items.STONE, 7));
            frame.set(BuildingFrame.PUT_DOWN, net.minecraft.util.Unit.INSTANCE);
            return frame;
        });
        clickFloor(644);
        server(player -> player.gameMode.destroyBlock(spot));
        qa.context.waitTicks(4);
        dropped = droppedNear(spot);
        qa.check("and so does a filled one in creative", dropped.is(BuildingFrame.ITEM) && count(dropped) == 7 && !BuildingFrame.isPutDown(dropped),
                dropped + " " + dropped.getComponentsPatch());
        qa.command("kill @e[type=item]");
        qa.command("gamemode survival @a");
    }

    private void clickFloorBlock(int x) {
        qa.click(x + 0.5, -59.4, ROW);
    }

    /** The one item lying around or already picked up. */
    private ItemStack droppedNear(BlockPos pos) {
        return server(player -> {
            List<ItemEntity> lying = player.level().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4));
            if (!lying.isEmpty()) {
                return lying.getFirst().getItem().copy();
            }
            for (int slot = 0; slot < 36; slot++) {
                if (player.getInventory().getItem(slot).is(BuildingFrame.ITEM)) {
                    return player.getInventory().getItem(slot).copy();
                }
            }
            return ItemStack.EMPTY;
        });
    }

    private void sneaking() {
        standAt(647);
        hold(player -> filled(BuildingFrame.ITEM, new ItemStack(Items.STONE, 6)));
        qa.context.getInput().holdKey(options -> options.keyShift);
        qa.context.waitTicks(4);
        clickFloor(647);
        qa.check("sneaking places a block from inside all the same", blockAt(at(647)).is(Blocks.STONE) && count(held()) == 5, blockAt(at(647)));
        // On a block that would open, sneaking builds against it, as with any block in hand.
        qa.command("setblock 648 -60 %d chest".formatted(ROW));
        qa.click(648.5, -59.13, ROW + 0.5);
        qa.context.getInput().releaseKey(options -> options.keyShift);
        qa.context.waitTicks(4);
        qa.check("also against a chest", blockAt(at(648).above()).is(Blocks.STONE) && count(held()) == 4, blockAt(at(648).above()));
    }

    private void reopened() {
        BlockPos spot = at(650);
        standAt(650);
        hold(player -> {
            ItemStack frame = filled(BuildingFrame.ITEM, new ItemStack(Items.STONE, 6));
            frame.set(BuildingFrame.PUT_DOWN, net.minecraft.util.Unit.INSTANCE);
            return frame;
        });
        clickFloor(650);
        hold(player -> {
            ItemStack frame = filled(BuildingFrame.ITEM, new ItemStack(Items.ANDESITE, 7));
            frame.set(BuildingFrame.SHAPE, ShapeKind.STEP);
            return frame;
        });
        var save = qa.game.getWorldSave();
        qa.game.close();
        qa.game = save.open();
        qa.game.getConnection().waitForChunksRender();
        qa.context.waitTicks(20);
        ItemContainerContents inside = placedContents(spot);
        qa.check("a frame in the world and one in the hand are the same after the world was closed", blockAt(spot).is(BuildingFrame.BLOCK) && inside != null
                && inside.copyOne().is(Items.STONE) && inside.copyOne().getCount() == 6 && count(held(), Items.ANDESITE) == 7
                && BuildingFrame.shapeOf(held()) == ShapeKind.STEP, inside + " " + held().getComponentsPatch());
        client(config -> config.visualHelper = true);
    }

    /** On a dedicated server, seen from the client alone. The scenario "remote-frames", which needs {@code run_server.py}. */
    void remote() {
        qa.console("gamemode survival @a", "clear @a", "fill -2 -61 0 8 -61 8 stone", "fill -2 -60 0 8 -58 8 air", "tp @a 0.5 -60 1.2 0 30",
                "item replace entity @a weapon.mainhand with joinery:building_frame[container=[{slot:0,item:{id:'minecraft:oak_planks',count:8}},"
                        + "{slot:3,item:{id:'minecraft:stone_bricks',count:8}}]]");
        client(config -> config.visualHelper = true);
        List<String> wrong = new ArrayList<>();
        for (int x = 0; x < 6; x++) {
            qa.console("tp @a %d.5 -60 1.2 0 30".formatted(x));
            if (x == 3) {
                scroll(3, null);
                qa.check("the shape is chosen on the server", BuildingFrame.shapeOf(heldByClient()) == ShapeKind.SLAB, heldByClient().getComponentsPatch());
            }
            qa.look(x + 0.5, -60, 3.5);
            Map<BlockPos, BlockState> shown = ghost();
            qa.click(x + 0.5, -60, 3.5);
            qa.context.waitTicks(10);
            BlockPos pos = new BlockPos(x, -60, 3);
            BlockState there = qa.context.computeOnClient(client -> client.level.getBlockState(pos));
            if (!Map.of(pos, there).equals(shown) || count(heldByClient()) != 15 - x) {
                wrong.add(x + ": " + shown + " " + there + " " + count(heldByClient()));
            }
        }
        qa.check("on a dedicated server the ghost is what is placed, one by one", wrong.isEmpty(), wrong);
        qa.picture("remote-frame");
        // From the slab, the fourth entry, back over the first to the last.
        scroll(-4, null);
        qa.console("tp @a 7.5 -60 1.2 0 30");
        BlockPos spot = new BlockPos(7, -60, 3);
        qa.click(7.5, -60, 3.5);
        qa.context.waitTicks(10);
        qa.check("and the frame is put down", qa.context.computeOnClient(client -> client.level.getBlockState(spot).is(BuildingFrame.BLOCK)
                && client.player.getMainHandItem().isEmpty()), heldByClient());
        qa.click(7.5, -59.4, 3);
        qa.context.waitTicks(15);
        qa.check("and opens with the rest", qa.context.computeOnClient(client -> client.player.containerMenu instanceof ShulkerBoxMenu menu
                && menu.getItems().subList(0, 27).stream().mapToInt(ItemStack::getCount).sum() == 10), "");
        qa.context.setScreen(() -> null);
        client(config -> config.visualHelper = false);
    }

    private ItemStack heldByClient() {
        return qa.context.computeOnClient(client -> client.player.getMainHandItem().copy());
    }

    /** With Vanilla+ Features beside it, which opens boxes where they are carried. */
    private void openedFromTheInventory() {
        hold(player -> filled(BuildingFrame.ITEM, new ItemStack(Items.STONE, 6), new ItemStack(Items.ANDESITE, 7)));
        int slot = server(player -> player.getInventory().getSelectedSlot());
        qa.context.runOnClient(client -> client.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(client.player)));
        hoverHotbar(slot);
        qa.context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        qa.context.waitTicks(10);
        boolean open = server(player -> player.containerMenu instanceof ShulkerBoxMenu && player.containerMenu.getSlot(1).getItem().is(Items.ANDESITE));
        qa.check("Vanilla+ Features opens a frame from the inventory", open, server(player -> player.containerMenu.getClass().getName()));
        // Vanilla+ Features 1.3.3 calls it "Shulker Box"; its 1.4.0 gives another mod's box its own name.
        String title = qa.context.computeOnClient(client -> client.gui.screen() == null ? "" : client.gui.screen().getTitle().getString());
        qa.check("under its own name", title.equals("Building Frame"), title);
        qa.picture("frame-open-from-inventory");
        server(player -> {
            player.containerMenu.getSlot(2).set(new ItemStack(Items.BRICKS, 5));
            player.containerMenu.broadcastChanges();
            return null;
        });
        qa.context.waitTicks(4);
        server(player -> {
            player.closeContainer();
            return null;
        });
        qa.context.waitTicks(10);
        qa.context.setScreen(() -> null);
        qa.check("and what is put in stays in it", count(held()) == 18 && count(held(), Items.BRICKS) == 5, held().getComponentsPatch());
        standAt(653);
        clickFloor(653);
        qa.check("and it goes on building", !blockAt(at(653)).isAir() && count(held()) == 17, blockAt(at(653)));
        qa.context.runOnClient(client -> client.player.setXRot(-60));
        qa.context.waitTicks(2);
        qa.context.getInput().pressKey(options -> options.keyUse);
        qa.context.waitTicks(10);
        open = server(player -> player.containerMenu instanceof ShulkerBoxMenu);
        System.out.println("[joinery-qa] a right click in the air with Vanilla+ Features opens the frame: " + open);
        server(player -> {
            player.closeContainer();
            return null;
        });
        qa.context.waitTicks(5);
    }
}

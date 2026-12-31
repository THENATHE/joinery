# Joinery

A building mod for Minecraft 26.4 (Fabric). It puts several small blocks in one block space and lets a stack of blocks
change shape in your hand. Needed on both the server and every client.

## Keys

All of them can be changed under Options > Controls > Joinery.

| Key | What it does |
|---|---|
| Left Alt (hold) | Place into a shared space, or hang a frame or painting off the grid. A ghost shows where it goes. |
| J | Turns the same thing on or off without holding a key. |
| V (hold) | Change the shape of the held stack. Point at a shape and let go, or scroll to step through them. |
| V (hold), holding a building frame | Choose the shape the frame places, or the entry with the X to put the frame itself down. |
| V (hold), holding a painting | Choose the size of the paintings you hang, or Auto for the largest that fits. |
| Sneak + use on an item frame, empty hand, with Left Alt or J | Make the frame invisible, or visible again. |
| B | Turn all carried shapes back into blocks and stack them. |
| Not set | Visual building helper on or off. |
| Not set | Open the settings. |

Without a key held or switched on, clicks place blocks as they always have.

## What it does

- **Shared spaces.** Small decorative blocks take a quarter, half or whole of a space. Each piece is mined on its own
  and gives back what was placed. A piece that loses what it stands on or hangs from drops, and the rest of the space
  stays. Fences and panes in the quarters of a space are posts, four at most. Posts up to a block and a half apart, as
  far as the opposite corners of two spaces side by side, share a rail, straight where they are in line and diagonal
  where they are not, also from one space to the next and over the corner of four blocks. An ordinary fence beside them
  joins in the same way. Posts that already hang together get no extra rail, so four in a square have nothing across.
  With a connected textures mod such as Continuity, panes in quarters take their textures from what they are joined to.
  The rails block the way like the arms of any fence. Walls in quarters join the same way, with each other and with an
  ordinary wall. Like any wall they are lower and thinner where they run straight on, and keep their posts at ends and
  corners. Plants only stand on the ground they grow on. Candles and flower pots work as usual when you click them.
  Things stand on and hang from a shared space as they would from its pieces. An explosion that takes one block of a
  space takes them all. Blocks that hold or do something, such as chests or string, can't share yet.
- **Shared walls and ceilings.** A wall is split in quarters like the floor. Click a quarter of a side face, or of a
  vertical slab in the space, and torches, buttons, levers, end rods and the like hang there, several to a wall and
  beside whatever else is in the space. The same goes for ceilings, with hanging lanterns. A ladder takes a whole wall
  and shares the rest of the space. Blocks that only stand, such as pots and candles, go on the floor as before. Each
  piece drops when what it hangs on goes.
- **Redstone.** Levers and buttons share a space and go on working, on the floor, a wall or the ceiling: click the
  one you look at. Redstone dust shares a space too, on a slab or under and around other pieces, and stays ordinary
  dust to the game and to mods that speed redstone up. Dust on a slab runs down the step to dust beside it. A lever
  or button powers dust in its own space. A redstone torch takes a quarter, or hangs on a wall of the space, and powers all
  redstone in its space while it is lit: full-size dust, small lines, and small repeaters and comparators whichever way
  they face. It goes out when the block it stands on or hangs from is powered. What it lights in its own space doesn't
  put it out; a lever or button there does.
- **The redstone rule.** "Redstone" in the world rules is the master switch for everything here that has to do with
  redstone. Off, redstone parts only place as they do without the mod, and what is already built rests: levers and
  buttons in shared spaces can't be used, torches there power nothing, small lines and lines on walls are dark, small
  repeaters, comparators and observers do nothing, and the probe does nothing. Every piece stays where it is and can be
  mined. Switched on again, all of it goes on from where it stopped. Ordinary redstone outside shared spaces, and
  the client setting that only draws lines over edges, don't go by this rule. A torch that rests still burns and gives light.
- **Small redstone.** With shared placing on, redstone dust, repeaters and comparators go into the quarter you aim
  at, at half size, on the floor or on a slab or carpet in the space. Small dust joins the small dust half a block
  away, in the same space or the next, and carries a signal fifteen blocks as usual: it loses one step of strength
  for every two quarters. A small piece also joins the one in the next quarter when that stands up to half a block
  higher or lower, from the floor onto a carpet or a slab and from a slab onto the next whole block, and the dust is
  drawn running up the step. At the edge of its space a small line powers, and is powered by, whatever full-size dust
  lying there would: dust, lamps, pistons, solid blocks, repeaters. A lever or button in the same space powers the
  small dust beside it. Full-size dust and small dust never power each other through a solid block, as dust never
  does. Small repeaters take their delay from clicking and can be locked from the side, and lock a full-size repeater
  beside them; small comparators compare, subtract and read a container or an item frame behind them. A repeater or
  comparator that is waiting when the world is closed goes on from there. Water washes small redstone
  away. Small dust, repeaters and comparators are walked through; only the small observer is solid. One setting
  switches between small and full size. A network of small lines is settled in one go, the way
  Alternate Current does it for the game's dust, so long small lines and clocks cost the server less than the game's
  own dust does without that mod.
- **Redstone probe.** Flint, a gold ingot and redstone dust, in any arrangement as for flint and steel. It never wears
  out.
  - *Right click* gives a spot one redstone tick of power at strength 15. Dust, a repeater, a comparator or a redstone
    torch is powered itself, and a small piece without the others in its space. Any other block is powered as by a button on
    the clicked face for that long: the block, what it passes the power on to, and what lies around the button. The
    click goes to the probe, so it doesn't open a chest or switch a lever.
  - *Left click* says in the chat what is there: the power of dust, the delay and lock of a repeater, the mode and output
    of a comparator, whether a block is strongly or weakly powered, and the signal it gets and gives on each side. In a
    shared space it reads the piece you look at. It never breaks the block, also in creative mode.
  - A world rule turns the probe off. Adventure mode can read but not power; spectators can do neither.
- **Redstone on walls.** With shared placing on, click a wall or ceiling to lay dust there, small or full size, or a small
  repeater or comparator, which points the way you look along the wall. Wall dust joins dust on the same wall, around
  corners to the next one, down to the floor and over the top of the block, also where the game's own dust lies there,
  and powers the block it lies on and what it runs into. It needs a whole, sturdy face, as dust does on the floor. A
  world rule, "Redstone on walls", is on by default; it needs "Redstone" as well.
- **Redstone over edges.** Dust is drawn without a break up towers of slabs and other steps the game leaves bare, and
  a small line is drawn over to the middle where it meets full-size dust. That is looks only, a setting of your own
  ("Draw redstone over edges", on by default). A world rule, "Redstone joins over edges", lets small lines also run
  up and down whole blocks as full-size dust does. It is off by default because it joins lines that are already built.
- **Small observers.** With small redstone, an observer goes in at an eighth of a space. It watches the eighth in front
  of it, be that a block or a single piece, and gives its pulse out of its back to small lines, full-size dust or
  whatever is there. It goes by "Redstone", like the small repeater.
- **Carpets.** A carpet lies under and around almost anything that leaves some floor free: top slabs, upside-down
  stairs, corner pieces, fence posts, scaffolding and beds. Blocks that keep things inside, such as chests, are left out.
- **Shapes.** Blocks, stairs, slabs and walls of one material are one family and swap one for one. Every slab also
  gets a vertical slab, and every stairs a step, corner piece (upright stairs) and vertical step. They take their looks from the
  block itself, so modded blocks and resource packs work without extra files.
- **No shape recipes.** Crafting and stonecutting recipes for shapes in a family are removed.
- **One entry in the creative inventory.** A family is listed once, as its block: oak planks, with no oak stairs or
  slab beside it. A family without a block is listed as its first shape. There is no Joinery tab.
- **Stacking.** A picked-up shape joins a stack of its family you already carry, in that stack's shape. B covers the
  inventory, bundles, shulker boxes and an open container. It skips the held stack, the offhand, and anything renamed.
- **Building frame.** A shulker box and scaffolding make a building frame, with whatever was in the box. Hold it and
  right-click: it places a block picked at random from inside, more often the more there is of it, so mixed walls and
  paths mix themselves. The ghost shows which block comes next wherever it is set to show: with shared placing as it comes, or for
  every click with "Visual building helper". Hold V to have everything placed as stairs, slabs or
  any other shape; blocks without that shape are left out. Choose the entry with the X to put the frame itself down,
  open it like a shulker box and refill it, then break it to take it along. Sneaking changes nothing. It works with
  shared placing, and with [Vanilla+ Features](https://github.com/THENATHE/vanilla-plus-features) 1.4.0 or newer it
  opens from the inventory under its own name and can be made from a Turtle Shell Box.
- **Copper.** Copper shapes weather, wax and scrape like the copper they are made of, also inside a shared space. Tools
  and honeycomb change the piece you point at.
- **Frames and paintings off the grid.** Item frames go anywhere on a surface, such as between blocks, on a slab or on
  a post. Paintings do too, and also lie on floors and ceilings. A frame needs something behind its middle and a
  painting needs something behind all of it. The largest painting that fits around the spot is hung.

## Settings

Open them from Mod Menu (optional) or with the settings key. Your own choices are the ghost, the snap distance for
frames and paintings, wheel or strip, and what the B key covers. The ghost has a choice for each kind of thing (small
blocks, shapes, other blocks, frames and paintings): only with shared placing, or always. "Visual building helper"
shows all of them for every ordinary click, whatever those choices and "Show the ghost" say, and turns nothing else on.
It also works on a server without Joinery. "Place anywhere in the space" puts a block wherever there is room in the
space you click, without aiming at a quarter. "Redstone with shared placing" chooses between small redstone in a
quarter and full-size dust that takes the whole space. Operators can also turn shared spaces, off-grid hanging or the
redstone probe off for the whole world and limit how many blocks fit in a space. That leaves everything already built
as it is. Only the redstone rule also stops what is built, for as long as it is off.

The files are `config/joinery-client.json` and `config/joinery-server.json`.

## Known gaps

- Redstone: pressure plates and full-size repeaters and comparators can't share a space; the small repeater and
  comparator are there for that, on walls too. The floor of a space takes full-size dust or small redstone, not both.
- Signs can't share a space, because they keep their text in a part of the block that only one block in a space can have.
- Slab towers only carry redstone upwards, as in the game. Drawing them joined doesn't change that.
- /clone, structure blocks and mods that copy blocks only copy one block of a shared space. The other pieces stay behind.
- A fence in a quarter beside full-size dust can still be jumped over: the game only looks at the dust there.
- Two walls in quarters and nothing else are both ends of a row, so they look like two posts side by side. A wall in a
  quarter doesn't join a pane or fence gate in a quarter or beside it.
- A lily pad has no ghost on water, and the ghost doesn't know when a click would open or use a block instead.
- The redstone probe doesn't change what a full-size comparator reads from a container behind it. With its rule off the recipe
  still shows in the recipe book, but gives nothing.
- The always-on ghost outlines a painting hung the ordinary way at its size when you picked one. Left on Auto it
  outlines the face you click, because the game only picks the painting when it is hung.

Probably eventually, not now: real snow in shared spaces, fences passing through slabs, Iris support.

Not planned: pistons moving shared spaces.

## For other mods

`com.thenathe.joinery.api.JoineryApi` says what is in a shared space. It is optional to use and safe from any thread,
except for the outline with rails. A space with small redstone holds the invisible block `joinery:redstone_port` in the
world; `isSmallRedstonePort` knows it, and `sizeOf` tells small pieces from full-size ones.

A block placed into a shared space goes through Fabric's `UseBlockCallback` and the game's own `BlockItem.place`, so mods
that protect land there need nothing extra.

With [Jade](https://modrinth.com/mod/jade) installed, its box names the piece you are looking at in a shared space. Jade is optional.

**Before removing the mod:** the new shapes and the extra pieces in shared spaces disappear from the world with
it, building frames disappear with everything in them, carried or put down, and frames and paintings hung off the
grid move back to it or drop. Empty your building frames first.

## Building

`./gradlew build` with Java 25.

## Credits

- Several blocks side by side in one space: idea by lukeolafp (Olaf's Relatively Placed Blocks)
- Blocks on and inside other blocks: idea by tazer (Offgrid)
- Carpets under other blocks: idea by Dooji (Underlay)
- Frames and paintings anywhere on a surface: idea by tazer (Offgrid)
- One item per block family with switchable shapes: idea by tazer (Clutter No More)
- A box that builds with a random block from inside: idea by ukrech (Building Frames)
- Small redstone follows [Alternate Current](https://github.com/SpaceWalkerRS/alternate-current) by Space Walker (MIT) in
  how it works, which does the same for the game's own dust: lines are linked to the lines they are joined to, a whole
  network is settled in one pass from a queue sorted by strength, each line changes once, and each block around the
  network is told once, air not at all. This was written anew for lines that share a space; no code was copied.
- The House look follows the menu styling of VoxelSprout UI, the library inside Buildprint and Sorted, with written
  permission from its author, L4stIdi0t: its colours, measurements and the way its panels and controls are drawn are
  closely modelled on that library. No files or assets from those mods are included.

Apart from the House look, which follows VoxelSprout UI as closely as described above, Joinery is written from scratch
and contains no code or art from these mods. MIT licensed, see [LICENSE](LICENSE).

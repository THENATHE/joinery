# Changelog

## 0.9.1+26.4

- Joinery has an icon in mod lists. It is drawn by `tools/icon.py`.
- The mod's credits name ukrech (the idea of Building Frames) and L4stIdi0t (the menu styling of VoxelSprout UI, with permission).
- Nothing in play changes.

## 0.9.0+26.4

- The building frame, a new item made of any shulker box and scaffolding; it keeps the box's contents. A right-click places a random block from inside, more often the more there is of it.
- The shape key sets which shape a frame places; blocks without that shape are left out. The entry with the X puts the frame down as a shulker box to refill. Sneaking changes nothing.
- The ghost shows the block a frame places next, wherever the ghost is set to show.
- A dispenser puts a frame down as it does a shulker box. Hoppers and comparators treat a frame that was put down as a shulker box.
- With Vanilla+ Features, a frame 1.4.0 or newer, a frame opens from the inventory like a shulker box and can be made from a Turtle Shell Box.

## 0.8.2+26.4

- Fences, panes, bars and walls in quarters join every post of their kind within reach: straight where they are in line, diagonally where they are not. That goes for posts in the same space, over the border to the next one and over the corner of four blocks. The furthest that join are the opposite corners of two spaces side by side, a block and a half along and half a block across.
- Posts that already hang together by shorter rails get no extra one, so a square has nothing across it. Where two rails would cross, the shorter one stays.
- An ordinary fence, pane or wall joins a post in a quarter beside it, or over the corner, with one rail from post to post. Before, there was a gap where its arm turned.
- Diagonal rails can be aimed at and block the way like any other.
- Posts up to a block and a half apart in one row now join. Where a gap of that width was left open on purpose, it closes.
- With connected textures (Continuity), panes in quarters and their rails are textured by what they are joined to sideways, not by the blocks their spaces happen to be kept under.
- Asking a fence what it blocks costs about what it does in the game itself, in a space with posts and beside one. The answer is kept until a block changes.
- Small dust, repeaters and comparators no longer block the way, on floors, walls and ceilings. Only the small observer does.
- The creative inventory lists each family once, as its block (oak planks, not oak stairs, slabs or the upright shapes), or as its first shape where there is no block. The Joinery tab is gone. Pick block still gives the shape you look at.
- Fixed: every space with small redstone had a thin, invisible post in its middle that could be bumped into.

## 0.8.1+26.4

- Small redstone costs the server far less, with and without Lithium or Alternate Current. Long small lines take about half the time, and many small clocks about a third.
- What a pulse changes in small redstone goes to players in one packet for each chunk, not one for each space.
- Many redstone torches that share a space with dust cost less when they switch at once, except with Alternate Current, where they were cheap already. While they rest beside Lithium or Alternate Current they cost a little less.

## 0.8.0+26.4

- Fixed: the ghost of a bed, door or tall plant only showed one of its two blocks.
- The ghost of scaffolding shows where the scaffolding goes, not the block you click.
- A client setting, "Visual building helper": the ghost shows for everything you hold, for ordinary clicks, without shared placing. It never changes where a block goes. A key can be set for it.
- The redstone probe, a new item made of flint, a gold ingot and redstone dust. It never wears out. A right click gives a spot one tick of redstone power, a left click shows what the redstone there is doing.
- A world rule, "Redstone probe". Off, the recipe gives nothing and the item does nothing. It needs "Redstone" as well.
- Walls and ceilings are shared in quarters like the floor: several torches, buttons, levers, end rods or hanging lanterns to one, beside whatever else is in the space. Ladders share a space too, and are climbed there.
- Redstone on walls: dust of either size and small repeaters and comparators go on walls and ceilings. Lines run on around corners, to the floor and over the top of the block. A world rule, on by default.
- Redstone is drawn without a break up slab towers and other steps, and a small line is drawn over to full-size dust it meets. Looks only; a setting of your own, "Draw redstone over edges", on by default.
- Small lines can run up and down whole blocks. A world rule, "Redstone joins over edges", off by default because it joins lines that are already built near each other.
- Small observers, with small redstone: an eighth of a space, watching a block or a single piece in front.
- Torches, candles and other pieces that sparkle or smoke do so where they stand, also beside dust.
- Fixed: the game could crash while drawing small lines that were being changed at that moment.
- Fixed: dust on a slab drew its strip up to the next block too high.
- Small lines that feed a lot of full-size dust cost far less, and so does ordinary dust near shared spaces. Buttons and torches in shared spaces switch faster too.
- "Redstone" in the world rules is now the master rule for every redstone change. Off, what is already built rests as well: it gives no signal and can't be switched, but stays in place. On again, it goes on from where it stopped.

## 0.7.0+26.4

- A redstone torch shares a space with dust and small redstone. It takes one quarter and powers all redstone in its space. It goes out when the block it is attached to is powered, and burns out as usual.
- Walls in quarters join each other, also across spaces, and join an ordinary wall beside them. Their rails have an outline and block movement.
- Fixed: with ScalableLux on the client and not on the server, a lantern sharing a space with a larger block gave no light. With it on the server, a lantern beside full-size dust gave none.
- Fixed: after a light mod was added to a world, lanterns that share a space stayed dark until something beside them changed.
- Fixed: switching a lever in the space of dust with another source left the dust next to it dark.
- Fixed: with Lithium or Alternate Current, full-size dust missed some levers and buttons that share a space nearby.
- An explosion takes everything in a space, not just one block of it. Each piece drops as it does on its own.
- Water washes small redstone away and leaves a slab that shares its space.
- A candle in a shared space can be lit and put out, and a flower pot there takes and gives its plant.
- Wooden shapes burn like the slab or stairs they are made from.
- Two players can mine two pieces of one space at the same time. Cracks, sound and bits come from the piece being mined, also for others who watch.
- Land protection and other mods are asked before a block goes into a shared space or a frame is hung off the grid. Such blocks count for statistics and advancements.
- String no longer goes into a shared space, where it did nothing.
- A player who becomes an operator can edit the world rules at once.
- Large builds with many shared spaces load faster, and redstone near them costs less.
- For other mods: `JoineryApi` tells small redstone from full size, names the block that stands for it, and has the outline with fence rails.
- Fixed: torches, rails, lanterns, dust and frames on a shared space dropped when dust went in below or beside what held them. Things can also stand on two different slabs in one space.
- Fixed: the second of two buttons of one kind in a space could leave the first pressed for good. Buttons stuck like that spring back when the world is loaded.
- Fixed: mining a carpet under a bed, door or tall plant broke the other half.
- Fixed: a space could stay changed, with dust that did nothing, when mining was broken off.
- Fixed: water in a space was lost when a lever there was used or a carpet mined.
- Fixed: fences and walls in a space with dust, small redstone or a slab could be jumped over.
- Fixed: a copy of a space made with /clone or a structure block left an invisible obstacle.
- Fixed: a torch beside dust at the edge of the loaded world kept loading chunks.

## 0.6.0+26.4

- Small redstone climbs half a block, onto a slab or carpet, with a drawn riser.
- Full-size dust and small lines meet the way dust meets dust: nothing is powered through a block, and dust goes dark at once when its line does.
- A small repeater's wait is saved with the world. Small repeaters and comparators lock a full-size repeater; small comparators read item frames.
- A space with small redstone gives the light of its brightest piece, also with ScalableLux.
- Full-size dust on a slab draws its step down to dust beside it.
- A piece drops when the block it is attached to goes. Levers and buttons on walls and ceilings share a space. A redstone torch shares a space.
- A fence placed beside corner posts takes its arm at once. Rails between posts have an outline and block movement.
- The always-on ghost outlines paintings hung the ordinary way.
- Tested with every combination of Lithium and Alternate Current.

## 0.5.0+26.4

- Small redstone: with shared placing on, dust, repeaters and comparators go into a quarter of a space at half size and work there, on Joinery's own wiring.
- Small dust joins small dust half a block away, reaches 15 blocks, and meets normal redstone and full blocks at the edges of its space.
- Small repeaters have the four delays and locking; small comparators compare, subtract, take side inputs and read containers.
- A setting, "Redstone with shared placing": Small or Full size.
- With Alternate Current, a lever now powers full-size dust in its own space.

## 0.4.0+26.4

- Levers and buttons work as pieces of a shared space.
- Redstone dust shares a space: on a slab, under a top slab, around other pieces.
- A world rule, "Redstone in shared spaces". Off, redstone parts only place the vanilla way.

## 0.3.1+26.4

- Fence and pane posts in the quarters of a space join each other with rails, also across spaces, and join an ordinary fence beside them.
- Fixed: a carpet flickered where a bed's feet or an end rod stood in it.

## 0.3.0+26.4

- The ghost has a setting for each kind of thing in the hand: only with shared placing, or always, also for whole blocks.
- "Place anywhere in the space": a click puts the block wherever the space has room.
- Carpets go under top slabs, upside-down stairs, corner pieces, scaffolding and beds.
- Vertical stairs are now called corner pieces. Worlds keep the ones already built.
- Paintings: hold the shape key to choose the size, or Auto. Frames and paintings hang on more firmly.
- Item frames can be made invisible with sneak + use while shared placing is on, which also outlines the invisible ones.
- Jade names the piece you look at.
- Copper counts the copper pieces in shared spaces around it when it ages.
- Fixed: a fence put into a quarter of a space went to the middle when it had a neighbour to join, and a fifth post fitted.
- Fixed: flowers could stand on slabs, steps and lanterns, or float where short grass had been.
- Fixed: with ScalableLux, a lantern sharing a space with a larger block gave no light.

## 0.2.1+26.4

- Fixed: worlds would not open or be created beside a mod or data pack whose recipe makes stairs, slabs or walls from a tag of items, such as Vanilla+ Features' woodcutting.

## 0.2.0+26.4 (first public release)

- Copper shapes weather, and can be waxed and scraped. Copper in a shared space does the same, piece by piece.
- Fixed: a shared space fell apart when its main block weathered or was waxed.
- Item frames and paintings can hang anywhere on a surface, and paintings on floors and ceilings.
- A settings screen, from Mod Menu or a key, with rules for the whole world that operators can change.
- An API for other mods to ask what is in a shared space.

## 0.1.0+26.4 (first draft, not published)

- Several small blocks in one block space: up to four lanterns, a lantern standing on a slab, carpet round a fence post.
- Two different slabs in one space.
- Vertical slabs, steps, vertical stairs and vertical steps for every vanilla and modded slab and stairs.
- A wheel and a scroll strip that change the shape of the held stack, one for one. The recipes for shapes are gone.
- Picked-up shapes join a stack of the same family. One key turns all shapes back into blocks and stacks them.

# Ideas for later versions

## Town Square as a real building (owner's idea, 20 Nov 2026)

The square becomes a MineColonies building of its own, with a blueprint and levels, instead of the festival
marker block. The Decorator is employed at his workshop and works the square too, the way the Courier serves the
Warehouse. He decorates the square for the current season and festival, or in a style the player orders in the
square's window ("follow the season" or a chosen theme).

Why it fits:
- every later festival (Spring Bloom, Harvest Fair, Night of Lanterns) gets its own square set on the same spot;
- the square's blueprint can carry position tags (tree, stalls, lantern posts), so pieces go where they are meant
  to go instead of being fitted round a marker;
- square levels give a bigger, richer square, as the workshop's levels give a bigger tree now.

To check before designing: how MineColonies ties one worker to two buildings (Courier and Warehouse, the quarry
workers), and how a square building coexists with the existing festival marker and the ledger.

Proposed for 0.2.0, with the next festival before its real date. A short design round first.

Owner's addition (20 Nov 2026): when Trade Post for MineColonies is installed, the square can tie into it and help
the colony earn money (for example festival market stalls on the square). It must stay optional: a runtime bridge,
no compile dependency, the mod loads and works without Trade Post.

## Forester and the festival tree (owner, 20 Nov 2026)

The festival tree must not count as a tree for MineColonies' Forester, or he cuts it (free logs, and the Decorator
puts it back the next day). Planned fix S10c for 0.1.0: our own trunk block that looks like a spruce log but is not in
#minecraft:logs, the pieces rebuilt with it, and a rig probe with a Forester whose area holds the tree. The same rule
applies to the Town Square tree in 0.2.0.

## The Decorator stuck under the tree (owner, 20 Nov 2026, in-game test)

In the third in-game test the Decorator got stuck under the festival tree. To fix in S10c with the Forester issue:
never place a block with collision into a cell an entity occupies (check entity bounding boxes, wait or skip), keep the
Decorator standing outside the piece box while he builds, tends or hosts, and free a citizen found inside the tree.

## Street decorations, snowmen and a marking wand (owner, 20 Nov 2026)

The owner asked for streets to be decorated too: automatically, or with custom pieces such as snowmen, or with a wand
like Structurize's tag tool to mark where decorations may go around town. Proposal for 0.2.0, with the Town Square:
- A Decorator's wand: the player clicks spots in the colony and picks what belongs there (snowman, lantern post,
  garland across a street, seasonal planter). The Decorator decorates those spots every festival and takes them down
  by the ledger rule. Player-chosen spots may hold blocks with collision, like the marker and the square.
- New custom blocks: snowmen in a few variants, a festive lantern post; also craftable by players.
- Automatic street decoration is not recommended as a default: MineColonies has no road graph (only path blocks), and
  solid pieces on streets can block colonists. If wanted: a setting, off by default, with thin no-collision
  decorations only (lights on existing fences and posts along path blocks).

## Supply order and the storage room (owner, 20 Nov 2026) [B]

For 0.1.0 (chunk S10e, after S10d): the Decorator takes decorations first from his own storage (last year's, taken down), then finished decorations the colony already has in its warehouse, and only for the rest orders the kit ingredients and makes them. The Workshop gets a visible storage room for them (an attic from level 3, a cellar or corner at levels 1 and 2) with MineColonies racks and crates of decorations; taken-down decorations go there for next year. The exterior look A stays as picked.
The owner added (20 Nov 2026): the storage can be upgraded like the MineColonies Warehouse: more racks with each hut level, and an "Upgrade storage" button in the hut window with the same price and steps as the Warehouse's storage upgrade (read them from MineColonies' code).

## Snowed-over ground in winter, without real snow (owner, 4 Dec 2026)

Built in 0.3.0 (chunk SN1): README "Snow in winter", `docs/CHANGELOG.md`. Below, the idea as it was written down.

In winter the ground looks as if it has snowed: grass, dirt, paths and leaves (perhaps roofs) are drawn white. It is
a look only, on the client. The world does not change: no snow layers, no block updates, nothing to shovel, nothing
melts, farms and colonists are unaffected, and at the end of winter it is simply gone.

How it can be built (checked 4 Dec 2026, nothing built yet):
- Client only. The season already reaches every client in `SeasonStatePayload` (season, day of year, year length),
  on servers and with the Serene Seasons bridge too, so the protocol needs nothing new.
- Wrap the baked models of the chosen blocks in `ModelEvent.ModifyBakingResult`. The blocks come from a block tag, so
  packs can add their own. The wrapper decides per position in `getModelData(level, pos, state, data)`: open sky above
  (sky light 15 in the cell above, and nothing in that cell that would cover the ground). In `getQuads` it draws the
  up-facing quads with the game's own `block/snow` texture and without the biome tint; a grass block also takes its
  vanilla snowy side. Working on the up-facing quads keeps it generic: full blocks, paths, slabs and stairs alike.
- The pack's renderer is Sodium for NeoForge 0.8.13 with Iris 1.8.14. Sodium's `NeoForgeModelAccess` calls NeoForge's
  `getModelData`, `getRenderTypes` and `getQuads(state, side, random, modelData, renderType)`, so a wrapped model is
  meshed there as in the vanilla renderer. This was read from the jar; it has not been seen running. The result is
  ordinary chunk geometry with a vanilla texture, so shader packs light it like any block. How Complementary treats a
  path or a leaf block with a white top needs a look in the game.
- Coming and going: a coverage share that grows over the first days of winter and shrinks over the last ones, with a
  hash per position so it arrives in patches. When the share changes (the packet of a new day), the loaded sections
  are re-meshed a few at a time, never all at once.
- A client setting `winterGround = off | light | full` in the client config.

To settle in the build:
- A plain tint (pale grass and leaf colours) is the cheap fallback, but dirt and paths stay brown and vanilla grass
  turns grey, not white.
- Roofs: MineColonies styles mostly use Domum Ornamentum shingles, which have dynamic models of their own. Check that
  the wrapper can sit on them before white roofs are promised.
- Biomes without rain or snow (desert, savanna, badlands) should stay bare, which needs the biome on the meshing
  thread.
- Sky light passes through glass, so a glass roof would get snow under it: use the height map or look upwards.
- Plants on the ground (short grass, flowers) stand in the cell above: the ground under them still turns white, and
  the plants keep their colour or get a pale tint.
- Blocks that are white already, real snow, water, farmland and crops, carpets and our decorations stay as they are.
- With Serene Seasons installed, that mod places real snow in winter: this look defaults to off there.
- It must read as the game's snow, so it sits well next to real snow layers.

Owner's choices (4 Dec 2026) [B]:
- Look: the white layer with the game's snow texture, not the tint.
- Surfaces: natural ground under the open sky (grass, dirt, sand, gravel, stone), tree leaves, and house roofs.
  Paths and paved streets in the colony stay clear, as if the colonists had shovelled them.
- When: all the time while the Winter Festival is active, whatever the in-game season. Outside the festival only in
  the in-game winter: it arrives in patches over two in-game days and melts the same way at the end of winter.
- Roofs are wanted, so the Domum Ornamentum check comes early. If its models cannot be wrapped, tell the owner before
  spending on a workaround.

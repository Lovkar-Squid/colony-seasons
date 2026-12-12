# Supporter looks for the Decorator (0.4.0-beta.1)

Build plan, 11 Dec 2026. Branch `supporter-styles`, base 0.3.0-beta.1 (753e848). Target: 0.4.0-beta.1 before 20 Dec 2026.
Publishing waits for the owner's word and is not part of this plan.

## 0. What the owner decided (binding)

- Supporter looks for the colony's festive decorations. **Cosmetic only**: no amount, cost, speed or behaviour changes.
- Tiers come from Lovkar's shared supporter list, `https://supporters.lovkarsquid.com/supporters.json` v2:
  `{ salt, supporters: [ { h, tier, aura, colossus, tag? } ] }`, `h = sha256(salt + ":" + uuid)`, tiers `waker | colossus | titan`
  (Discord boosters already arrive mapped to a tier; `waker` + `tag: booster` counts as waker).
- The tier that counts is the **colony owner's**. The choice is made in a new **Style** tab of the Decorator hut window.
  Rows the owner may not use show a lock and the tier needed. The server validates every choice. The choice is saved per
  colony. If the owner stops supporting, the colony shows Classic, the choice is kept, and it comes back with the tier.
- Looks:
  - **Classic**: everyone, today's look, the default.
  - **Waker and up**: one of 4 colour palettes for the decorations (wreath bow and berries, garland bows, lantern-string
    glass, fairy-light bulbs, the baubles of `ornament_leaves`, tinsel).
  - **Colossus and up**: also **Gold**, gold skins for all decorations AND the tree (gold tinsel, gold baubles, gilded
    pieces). Also a choice of special **tree star shapes**: 3 shapes besides the classic star, for both the small
    `tree_star` and the 2-block `large_star`. Also **New Year fireworks in the shape of a tier emblem**: server particles
    in a point pattern from a small bitmap, with a Colossus mark and a Titan mark (only Titans may pick the Titan mark).
  - **Titan**: also **Mantle**, the whole tree in Mantle's style (dark needles, teal signal ornaments, a signal star).
    Also a **plaque** block by the tree reading "With the support of <colony owner's Minecraft name>" in gold and white,
    switched on or off in the tab. It uses the account name, so no approval queue is needed.
- README and the CurseForge page must say that the mod reads supporters.lovkarsquid.com and that the looks are cosmetic only.

### Source of the looks

All textures, hex palettes, star shapes, emblem bitmaps and the plaque model come from the design pass in
**`D:/Claude/colony-seasons/design/supporter/`** (`NOTES.md`, textures, renders). Use its final textures and hex palettes.
When this plan was written (11 Dec) the folder did not exist yet. **If a piece is missing there, the builder draws it with
the existing pipeline** (the `design/src/make_textures.py` and `tools/textures/*.py` style: 16x16, hand-picked palettes of
4-6 colours). The builder then lists it in section 12 of this file ("Looks still to be seen by the owner") and in the
chunk's report. Nothing from that folder is copied as a machine path into README, changelogs or `release/` (`check_public.py` rule 3).

## 1. Checked facts this plan builds on

Each fact below was checked against the code on 11 Dec. Line numbers are from 753e848.

- `DecorPlacer.place` (`decor/DecorPlacer.java:363`) is the one place that sets decoration blocks.
  - It calls `normalise(slot.state(), slot.pos())` (`:298`) and `ledger.record`, then `setBlock(..., PLACE_FLAGS)`.
  - If the world keeps another state of the same block, the entry follows it (`ledger.restate`, `:390-396`).
  - `PLACE_FLAGS = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE` (`:154`).
- `normalise` has 6 call sites: `DecorPlanner:226/276/368`, `DecorWork:700`, `PieceLoader:400`, `StreetWork:276`.
  The comparisons outside `place` are by block (`DecorPlanner:369`) or by ledger entry against the world (`PieceLoader:402`).
  So a style applied only inside `place` does not make the planners see our styled block as foreign.
- `DecorLedger.blockChanged` (`decor/DecorLedger.java:935`) follows a change only when nothing but `lit` differs.
  Every other change forgets the entry. `restate` (`:306`) replaces a recorded state and keeps `paid`. `isOurs` (`:333`)
  is an exact-state match.
- The tree pieces (`tools/tree_pieces.py:29-34`) use these blocks:
  - needles: `minecraft:spruce_leaves[persistent=true]`
  - trunk: `colony_seasons:festival_trunk`
  - ornaments, tinsel and stars: `ornament_leaves[lit=false]`, `tinsel_leaves[lit=false]`, `tree_star[lit=false]`, and the two `large_star` halves.
  - Gift piles and the crate come as fixtures (`DecorWork.winterFixtures`, `:383`).
- `OrnamentLeavesBlock` is not a `LeavesBlock` (no distance, no random tick). It has only `lit`, and its blockstate picks one
  of 3 random models per `lit` value.
- `LargeStarBlock.updateShape` (`:98-110`) copies `lit` from the partner half, and only reacts toward its partner.
- The wall blocks come from code: `DecorPlanner.planDoor` (`:250-252`) and `lightsFor` (`:105`).
- The client-to-server payload template is `network/UpgradeStoragePayload.java`.
  - Checks: range 15, chunk loaded, colony, building, `MANAGE_HUTS` (`:103`), `BuildingDecorator`.
  - `SeasonsNetwork.PROTOCOL_VERSION = "3"`. A new packet bumps it.
- Module and tab wiring: `colony/DecoratorModules.java` and `DecoratorSetup.java:87-91`. The storage tab is the template:
  `DecoratorStorageModule`, `DecoratorStorageModuleView`, `client/DecoratorStorageWindow`, `gui/decorator_storage.xml`.
- `SeasonsConfig` is the server spec, with sections calendar, festivals, decorator, events, effects, links, compat.
  `SPEC` is built at `:261`. The csconfig probe keeps the defaults in `DEFAULTS` and `SEEDED` (`tools/csconfig/CsConfig.java:73/82`).
- Fireworks (`festival/Fireworks.java`):
  - `show(level, colony, count, what, byDecorator)` (`:591`) and `midnight(...)` (`:447`), which is gated by `SeasonsConfig.midnightShow()`.
  - The mod has no particle-pattern code. Its only particles are the gift hearts (`Gifts.java:208`).
  - `docs/design.md:222` says "the mod has no particles of its own". The emblem is a later owner decision and that line changes with it (S5).
- `tools/check_decor.py` rule 2: only `DecorPlacer` sets blocks in the packages `decor`, `ai` and `command`.
- `tools/check_blocks.py` has the exception lists `NO_ITEM` (trunk) and `NO_DROP` (storeroom and street pieces).
- No supporter code, HTTP code or Slovenian lang file exists in the repo. The design folder `.../design/supporter/` does not exist yet.

## 2. Data model

### 2.1 Ids (stable, saved as strings, never renumbered)

| Part | Ids | Rank needed (1 waker, 2 colossus, 3 titan) |
|---|---|---|
| `style` | `classic` | 0 |
| | `palette_1`, `palette_2`, `palette_3`, `palette_4` | 1 |
| | `gold` | 2 |
| | `mantle` | 3 |
| `star` | `classic` | 0 |
| | `shape_1`, `shape_2`, `shape_3` | 2 |
| `emblem` | `none` | 0 |
| | `colossus` | 2 |
| | `titan` | 3 |
| `plaque` | boolean, default `true` | 3 |

- The display names live in `en_us.json` only, under `com.colony_seasons.style.<part>.<id>`.
  - S1 wrote placeholder names ("Palette 1" and so on).
  - S3 replaced them with the design's names, in the order of its `NOTES.md`: `palette_1` Sea green, `palette_2` Ice blue,
    `palette_3` Plum, `palette_4` Copper; `shape_1` North star, `shape_2` Snow crystal, `shape_3` Sunburst. Ids stay put,
    so saves never change.
- Tier names (Waker, Colossus, Titan) are proper nouns and are written as they are.
- The star also has a block-only value `signal`. It cannot be chosen: with style `mantle` the star is always `signal`, and the
  Star rows show "Signal star (Mantle)" instead.
- The rule table is one class, `me.lovkar.seasons.styles.StyleRules`. It has one `Row(part, id, rank)` per line (the
  CaW `WagonStyles.TABLE` pattern). One more look is one more line.

### 2.2 The effective look

`record Look(String style, String star, String emblem, boolean plaque)`, with `Look.CLASSIC = (classic, classic, none, false)`.

`StyleRules.effective(Choice choice, int rank)` clamps each part on its own. A part whose rank is above the owner's falls
to its Classic value. It does not fall to a lower paid value: a Waker who once chose `gold` gets `classic`, not a palette.
An id the table does not know counts as Classic and is kept in the save. `plaque` counts only when the rank is 3 and the
choice is on.

`SupporterStyles.look(ServerLevel level, IColony colony)` gives the look in force. It is the one function every consumer calls:
1. With `supporterLooks` off, the look is `Look.CLASSIC`.
2. During the **start grace**, the look is the saved `shown` look of the colony (2.3). The grace lasts while the list has not
   been read since this server started (`!Supporters.listRead()`) and less than `GRACE_MS = 10 min` has passed since
   `ServerStartedEvent`. A restart therefore never flips every styled colony to Classic and back.
3. Otherwise the look is `StyleRules.effective(choice, Supporters.rank(owner))`. The owner is
   `colony.getPermissions().getOwner()`, with the null-safe pattern of CaW `CaravanLookModule.ownerOf`.

So an unreadable list means nobody is a supporter after the 10-minute grace, which is the CaW rule, and a failed refresh
keeps the last good listing. `Supporters` only replaces `listing` on a good read.

### 2.3 Saved choice: `StyleData` (new SavedData, one file per level)

- `FILE = "colony_seasons_styles"`, `VERSION = 1`, in the colony's own level, like `DecorLedger`. Get it with `level.getDataStorage().computeIfAbsent`.
- Layout:

  ```
  version: 1
  colonies: [ { id: int, style: str, star: str, emblem: str, plaque: byte,
                shown: { style: str, star: str, emblem: str, plaque: byte } } ]
  ```

- A colony without a row is Classic with the plaque on (the default choice). A row is written only after a first choice.
- Unknown id strings are kept as written. A file with `version > 1` is read with one warning, and the keys it does not know
  are ignored. The rule is the ledger's: "each version only adds", and the rule is written in the class doc.
- The row of a colony that MineColonies deletes is dropped. Hook this into the existing colony-removal path in `DecorEvents`
  if one is there; otherwise drop rows whose colony is missing when the file is loaded.
- `shown` is the look last applied to the world. The start grace uses it (2.2), and the sweep (3.4) compares against it.

### 2.4 The supporter reader

`me.lovkar.seasons.supporters.Supporters` copies `D:/Claude/caw-040/repo/src/me/lovkar/war/supporters/Supporters.java`:
- Server only. It fetches on a single daemon thread named `colony_seasons-supporters`, at `ServerStartedEvent`, then every
  10 minutes, or every minute until the first good read.
- It allows 1 MiB at most, an 8 s connect timeout and a 10 s request timeout.
- Every failure is swallowed into a debug log line.
- It has `listingForTests`, `fetchesStarted()`, `listRead()` and `mayFetch()`, which is `listingForTests == null && SeasonsConfig.supporterLooks()`.
- It holds no names, salt or hash. Nothing about the list is sent to a client except what the tab needs (3.5).
- Register it from `ColonySeasons` next to the other game-bus listeners.

## 3. How a look reaches placed blocks

### 3.1 Block properties (recommended route: one block id per piece, look as a blockstate property)

| Block | New property | Values |
|---|---|---|
| wreath, garland, lantern_string, fairy_lights, ornament_leaves, tinsel_leaves | `style` (`StyleProps.STYLE`, EnumProperty) | classic, palette_1..4, gold, mantle |
| tree_star, large_star, gift_pile, firework_crate | `finish` (`StyleProps.FINISH`) | classic, gold, mantle |
| tree_star, large_star | `shape` (`StyleProps.SHAPE`) | classic, shape_1, shape_2, shape_3, signal |
| **new** `festival_needles` | `finish` | classic, gold, mantle |

- Every default is `classic`, so the blueprints, the items and hand placement stay exactly as today.
- **Why one block id**:
  - Items, recipes, loot tables, the `#minecraft:leaves` tag, `DecorDrops`, `itemOf` and the kits stay untouched.
  - A styled block drops and costs exactly what the Classic one does. That is the "cosmetic only" rule, kept by construction.
- **`festival_needles`** is new: the tree's needles in a non-vanilla look (Mantle's dark needles, and gold-tipped needles if
  the design asks for them; otherwise Gold keeps green needles).
  - It is not a `LeavesBlock`. It copies `OrnamentLeavesBlock`: no distance and no random tick, `onRemove` calls
    `blockChanged`, `getDrops` goes through `DecorDrops.filter`, and it is in `#minecraft:leaves`.
  - It has no item.
  - Its loot table drops `minecraft:spruce_leaves` with shears or silk touch, and nothing otherwise, like vanilla leaves
    for this purpose.
  - `DecorPlacer.itemOf` maps it to `Items.SPRUCE_LEAVES`, like the trunk to a spruce log, so it costs the same as the
    needles it replaces.
  - It goes into `check_blocks.py` `NO_ITEM` and into `check_decor.py` `PLACEABLE`.
- `LargeStarBlock.updateShape` copies `finish` and `shape` from the partner as well as `lit`, so a half never differs from its partner.
- The street pieces (snowmen, lantern post, street garland, street lights), the trunk and the storeroom dressing are **not
  styled** in 0.4.0. See owner question Q2.

### 3.2 Mapping a look to a state: `Styles.apply(BlockState s, Look look)`

`Styles.apply` is a pure function in the `styles` package. It keeps `lit` and every other property. It applies these rules
in order:

| Rule | When | Result |
|---|---|---|
| 1 | `s` has `STYLE` | `look.style` |
| 2 | `s` has `FINISH` | `gold` for style gold, `mantle` for style mantle, `classic` otherwise. A palette does not change the stars, gifts or crate. |
| 3 | `s` has `SHAPE` | `signal` when the style is mantle, `look.star` otherwise |
| 4 | `s` is `minecraft:spruce_leaves` and the needles finish is not classic | `festival_needles[finish=…]`. Gold maps to gold-tipped needles: the owner asked for them on 11 Dec, so `StyleRules.NEEDLES_GOLD` is true (it is the one switch). |
| 5 | `s` is `festival_needles` and the finish becomes classic | `DecorPlacer.normalise(spruce_leaves[persistent=true])` |

- Under `mantle` the wall decorations use the Mantle palette (rule 1), so the colony matches its tree. See owner question
  Q1: if he wants Mantle on the tree only, that is one line in `apply`.
- A unit test `tools/unit/StyleRulesTest.java`, run by `checks.sh` like the other unit tests, proves:
  - the rank table and the clamps
  - that `apply` keeps `lit`, facing, `half` and `variant`
  - that `apply(apply(s, a), CLASSIC)` gives back `s` for every block and every look (round trip)

### 3.3 New placements

`DecorPlacer.place` reads `SupporterStyles.look(level, colony)` once per call. It uses
`Styles.apply(normalise(...), look)` for owners of kind `BUILDING` and `SQUARE` (walls, the tree and the square fixtures)
and leaves every other kind alone. Rule 2 of `check_decor.py` stays true: only `DecorPlacer` sets blocks.

The builder greps the six `normalise(` call sites and confirms that each compares by block or by ledger entry. Any that
compares full states gets the same `apply`.

### 3.4 Restyling what is already up: `decor/StyleSweep` + `DecorPlacer.restyle`

**Trigger.** `StyleSweep` checks every 100 server ticks, for every level and every colony with a `StyleData` row, whether
`SupporterStyles.look(...)` still equals `shown`. If it differs, `shown` becomes the new look (`setDirty`) and the colony is
queued. A choice made through the packet queues its colony at once. Turning `supporterLooks` off at runtime makes every
look Classic, which queues every styled colony.

**Sweep.** For the queued colony, the sweep snapshots the positions of its ledger groups of kind `BUILDING` and `SQUARE`.
It then works through them at `RESTYLE_PER_TICK = 32` blocks per server tick over all colonies, as a constant documented in
the class. For each position:
- An unloaded chunk is skipped and counted as `waiting`. A sweep that ends with waiting cells is queued again after 1200
  ticks. Chunks are never loaded for this.
- A position where the world is not exactly the recorded entry is skipped. The ordinary rules already deal with it.
- A position where `Styles.apply(recorded, look)` equals the recorded state is left alone.
- Otherwise `DecorPlacer.restyle(level, ledger, pos, recorded, target)` runs.

At the end of a `SQUARE` group, the sweep calls `DecorPlacer.followLeaves(...)` so that spruce needles put back by a Mantle
to Classic change settle their `distance` into the ledger, as after a normal placement.

**`DecorPlacer.restyle`** works like this:
1. `ledger.restate(pos, target)` runs first.
2. `level.setBlock(pos, target, PLACE_FLAGS)`.
3. The world is read back. If it settled into another state of the same block, the entry follows, as in `place`. If
   something else stopped it, the entry is forgotten, again as in `place`.

`paid` is kept, so take-down drops and refunds exactly as before.

**One new branch in `DecorLedger.blockChanged`:** `if (at.entry().state() == now) return;`. The ledger already records the
new state because the placer restated it before setting the block. A player can never produce this case with a state that
was not already recorded, so the take-down rule is unchanged. The comment says so.

**The gift pile's block entity** survives a state change of the same block, and the probe asserts that.

**Blocks a player placed by hand are never restyled.** They are not in the ledger, and the design rule (`design.md:81`) is
that the Decorator never touches a decoration a player placed. An item always places Classic, and a styled block always
drops the plain item, so a supporter look cannot be copied out of a colony.

### 3.5 The Style tab and its packet

**Server module.** `colony/DecoratorStyleModule` extends `AbstractBuildingModule`. It has no NBT of its own because the
choice lives in `StyleData`. `serializeToView` writes, in this order:
1. bool `supporterLooks`
2. varint `min(1, rank)`: only whether the owner supports at all, never which tier (the CaW privacy rule)
3. utf owner name (for the plaque line preview)
4. For each of `style`, `star` and `emblem`: utf chosen, utf effective, varint row count, then rows of (utf id, varint rank, bool unlocked)
5. bool plaque chosen, bool plaque effective, bool plaque unlocked
6. varint cells still to restyle, 0 when idle

**Client side.**
- The view is `DecoratorStyleModuleView`. Its `getDesc()` is `com.colony_seasons.gui.style.tab`, and its icon is a vanilla
  MineColonies texture, as the storage tab uses.
- The window is `client/DecoratorStyleWindow`, with the layout `gui/decorator_style.xml`.
- The window has four groups: Look, Tree star, New Year fireworks, Plaque.
  - A row is a button with the look's name. The chosen row is marked.
  - A locked row shows a lock and "Colossus" (the tier needed) and is greyed.
  - With `supporterLooks` off, one line says the server has supporter looks turned off.
  - A short footer says the looks are cosmetic and that the tier is the colony owner's.
  - With style `mantle`, the star rows read "Signal star (Mantle)" and are not clickable.
  - While a sweep runs, one line reads "Changing the decorations: N left".

**Wiring.** `DecoratorModules.STYLE` is the producer `"decorator_style"`, and `DecoratorSetup` gets one
`addBuildingModuleProducer` line. A Decorator hut from 0.3.0 gets the module on load with nothing to read.

**Packet.** `network/ChooseStylePayload(BlockPos hut, String part, String value)` goes from client to server. Both strings
are read with `readUtf(32)`. `PROTOCOL_VERSION` becomes `"4"`, and the class comment says why. The server handler
(`apply`, returning a `Result` enum like `UpgradeStoragePayload`) checks:
1. range 15
2. the chunk is loaded
3. the colony and the building
4. `MANAGE_HUTS`, the same as the other hut actions; see owner question Q3
5. the building is a `BuildingDecorator`
6. `supporterLooks` is on
7. the part and value are known
8. `plaque` takes `on` or `off`
9. the row is unlocked for the **owner's** rank
10. a rate limit of one choice per player per 10 ticks

A refusal changes nothing and answers with one lang line, for example "Gold needs the colony owner to be a Colossus
supporter." A good choice saves to `StyleData`, queues the sweep, marks every Decorator hut of the colony dirty so open
windows refresh, and logs one info line.

`check_packets.py` and `check_windows.py` must stay green. Both check the new pair automatically.

## 4. The plaque (Titan)

**Block.** `supporter_plaque` is a `HorizontalDirectionalBlock` with `FACING`. It is a small standing board on a short
post, a model from the design (`NOTES.md`). The fallback is a dark-wood board with a gold frame, 14x10 px, on a 2 px post.
- Collision is a thin box at the post only, and it breaks like a sign.
- It has no item and `noLootTable()`, and it is added to `check_blocks.py` `NO_DROP`.
- `onRemove` calls `blockChanged`. `getDrops` goes through `DecorDrops.filter` (it drops nothing anyway).
- It goes into `check_decor.py` `PLACEABLE`.

**Block entity.** `SupporterPlaqueBlockEntity` holds `name` (at most 16 characters of `[A-Za-z0-9_]`; anything else is
cleaned on load) and syncs to clients through `getUpdateTag` and `getUpdatePacket`. The type is registered beside
`GIFT_PILE_ENTITY`.

**Renderer.** `client/SupporterPlaqueRenderer` is registered from the client-only init, the `DecoratorClient` or
`SeasonsClient` path, so `csclient` stays green. It draws two lines on the board face like a sign:
- line 1, translated `com.colony_seasons.plaque.line1` ("With the support of"), in white
- line 2, the name, in gold

The hex values come from `NOTES.md`; the fallbacks are `#F4F1EA` and `#F0C030`. A long name is scaled down to fit. The
renderer does no lighting tricks and adds no glow, unless `NOTES.md` asks for it.

**Placement.** The plaque is a soft fixture of the square's group. It is added in `DecorWork.fixtures` only while the
effective look has `plaque` true and the Winter set is up:
- On a Town Square, it takes the first free cell beside the `gift` tag cell, on the paving, facing away from the tree.
- At a festival marker, it takes the cell in front of the marker, one beyond the piece's footprint.
- A soft cell is like `foot()`: when occupied it is skipped and counted nowhere, so it never blocks the tree (design 4.x, the 10 % rule).

After placing, `DecorPlacer` writes the owner's account name into the block entity:
`colony.getPermissions().getOwnerName()`, refreshed by the sweep when it changes. Writing block-entity data is not setting
a block, but the helper sits in `DecorPlacer` anyway.

The sweep only visits colonies that have a row in the styles file, and a Titan colony that never chose has none (the plaque is
on by default). So the first plaque of such a colony makes its row (`SupporterStyles.noteShown`, the look shown, no choice
saved), and from then on the sweep takes the plaque down when the owner drops below Titan and refreshes its name when the
colony's owner or the owner's account name changes. A group that was finished before the plaque switched on, or before a
cell freed up, is open again (`DecorWork.squareDone` asks `plaqueOpen`), so the next visit puts the plaque up.

When the effective plaque turns off, the sweep takes the plaque down with the exact-state rule, through
`DecorPlacer.remove` on that one position, or a small `removeAt` beside it if no overload fits. It comes down with the
square at take-down like any square piece.

## 5. Tree star shapes (Colossus)

- `SHAPE` sits on both stars (3.1). The models come from `tools/textures/tree.py`, which already extrudes the star from a
  bitmap, with one bitmap per shape.
  - The small star uses 16x16 bitmaps. `large_star` uses 16x32, split into halves.
  - There are three design shapes plus `signal`, for Mantle.
  - Every shape exists in each `finish` and in both `lit` states. The lit models keep their glowing element, as
    `check_blocks.py` demands.
- Combinations that cannot happen (`signal` outside Mantle, Mantle with another shape) still need a blockstate entry. They
  point at the nearest real model, so `check_blocks.py` "every model used" and "every variant resolves" hold.
- The tab's Star choice reaches the star through `Styles.apply` rule 3, and the sweep restyles a star that is already up.

## 6. Emblem fireworks (Colossus and Titan)

- The class is `festival/Emblems.java`. It holds two bitmaps, `COLOSSUS` and `TITAN`, as `String[]` rows: `.` is empty,
  and the letters `a`–`d` index a palette of at most 4 colours.
  - The rows come from the design's emblem PNGs, written by `tools/emblems.py`, which prints the Java rows.
  - Without design PNGs, the builder draws placeholder marks: a pillar mark for Colossus and a crown mark for Titan.
  - A bitmap has at most 24x24 cells and at most 220 lit points.
- **When.** The emblem appears once at the end of each **New Year** firework show of the colony: the New Year dusk shows
  and the midnight show. It is never in another festival.
  - It fires about 30 ticks after the show's last rocket left the queue (`Fireworks.tickQueue`).
  - It fires only if the show launched at least one rocket. So it follows every existing setting by construction:
    `festivals.newYear.enabled`, `events.midnightShow`, `decorator.needsMaterials` (no rockets, no show, no emblem), and
    the Decorator's own launch rules.
  - It costs no rocket and adds no rocket.
  - It needs the effective look's emblem not to be `none`, so `supporterLooks` must be on and the owner's tier must allow it.
- **How.**
  - Server particles, `DustParticleOptions(colour, 1.6f)` per lit point, plus a `FIREWORK` spark on one point in four.
  - They are sent with `ServerLevel.sendParticles(ServerPlayer, options, true, ...)` to each player within 160 blocks of
    the launch site (`Fireworks.site`).
  - The pattern is a vertical plane centred above the site, at the height where the show's rockets burst. The builder
    measures the existing rockets' flight on the rig and writes the number into a constant with a comment. One cell is
    0.5 blocks, so the image is about 12 blocks wide.
  - The plane faces each player: its normal is the horizontal direction from the site to that player, so everyone sees it head-on.
  - It is drawn 4 times, 5 ticks apart, so it hangs for about 1.5 s.
  - A counter `Emblems.bursts()` is there for the probe.
- `docs/design.md:222` changes to say that the mod's own particles are the gift hearts and the supporter emblem at New
  Year (owner, 11 Dec 2026). It has no client switch, and vanilla's particle setting applies.
  (Correction found in the S5 review: with the limiter overridden, as above, vanilla's client draws the emblem whatever the
  particle setting is. design.md says so.)

## 7. Config

One new server section, `supporters`, with one key. It goes into `SeasonsConfig` with a `DEFAULT_SUPPORTER_LOOKS = true`
constant and a getter that falls back to it:

```
[supporters]
# true: the server reads Lovkar's public supporter list (https://supporters.lovkarsquid.com, salted hashes, no names)
# every 10 minutes, and a colony whose owner supports his mods may choose cosmetic decoration looks in the Decorator's
# Style tab. The looks change nothing but how the decorations look. false: nothing is read and every colony shows the
# Classic look; the choices are kept.
supporterLooks = true
```

- There is no new key for the fireworks. The emblem follows the existing firework and festival keys (section 6).
- There is no client key.
- `design.md` section 9 gets the row `supporters | supporterLooks (true)`.
- `tools/csconfig/CsConfig.java`:
  - `Expected` gets the field.
  - `DEFAULTS` gets `true` and `SEEDED` gets `false`.
  - `rigconfig/colony_seasons-server.toml` seeds `supporterLooks = false`.
  - `checkDefaultConstants` checks `DEFAULT_SUPPORTER_LOOKS`.

## 8. Probes and checks

**New probe `tools/csstyles`.** It is modelled on `csstorage` (a hand-built colony with a Decorator's hut) and on
`csdecorgate` (placing and the ledger). It sets `Supporters.listingForTests` with its own salt and hashes, and nothing real
goes in the repo. Its modes:

| Mode | Chunk | What it proves |
|---|---|---|
| `tiers` | S1 | Parse: v2 list, booster tag, unknown tier, a broken entry, a short hash, `merge` max. The hash matches a hand-computed SHA-256. Rank by UUID. `effective` clamps per part. Grace: `shown` holds before the first read and for at most 10 min. `supporterLooks=false` gives `fetchesStarted()==0` and Classic everywhere. |
| `choose` | S1 | Every `ChooseStylePayload.apply` result: too far, unloaded, no colony, not a Decorator, no permission, unknown part, unknown value, locked (rank too low), looks off, rate limit. A refusal saves nothing. A good choice is saved, and the hut is marked dirty. The module's view bytes round-trip through the view's `deserialize`. |
| `restart-save` / `restart-load` | S1 | Through `bash tools/restart.sh csstyles`: the choice and `shown` survive. An unknown id is kept. A hand-written `version: 2` file reads with one warning. |
| `place` | S2 | A Gold colony gets gold wall decorations, a gold tree, gold gifts and crate. A palette colony gets the palette on the walls and Classic stars. A Classic colony gets exactly today's states. A Mantle colony gets `festival_needles`. Costs are the same items as Classic. Hand-placed blocks stay Classic. |
| `restyle` | S2 | Changing the choice restyles every listed block within the throttle, and `lit` is kept on a lit tree. The ledger equals the world after it. `paid` is kept. The gift pile's block entity is kept. Both `large_star` halves agree. An unloaded chunk is waited for and done later. Take-down then removes every styled block, so nothing is left. The owner's tier dropping gives Classic, and the tier coming back gives the old choice. A player-placed wreath is untouched. |
| `plaque` | S4 | Titan with the plaque on gets a plaque on the square with the owner's name in its block entity (and the client tag). With the plaque off, or a lower tier, it comes down. An occupied cell skips it without blocking the tree. It goes with the square at take-down. |
| `emblem` | S5 | The New Year dusk and midnight shows fire the emblem once per show, only for a tier that allows it, and never in the winter festival. It fires with no rockets, `midnightShow=false` or the festival off. The point count equals the bitmap's lit cells. No extra rocket is taken. |

**Kept green** (run by the chunks that touch them):
- `csblocks`: it gains `festival_needles` and `supporter_plaque` in its expectations. Fix the stale "eleven" header while there.
- `cspaste`: blueprints unchanged. The manifest must not move, because the property defaults are Classic.
- `csdecorgate` (all modes), `csfullcycle`, `csfestival` (including `newyear` and `square`), `csclient`, `csconfig defaults`
  and `csconfig seeded`.

**Static checks.**
- `check_decor.py`:
  - `PLACEABLE` gains `festival_needles` and `supporter_plaque`.
  - Rule 2 also covers the new `styles` package: `Styles` and `StyleRules` are pure, and `SupporterStyles` sets no blocks.
- `check_blocks.py`: `festival_needles` in `NO_ITEM` (it drops spruce leaves), `supporter_plaque` in `NO_DROP`.
- `check_lang.py` catches the new keys. `checks.sh` gains the `StyleRulesTest` unit test.

## 9. Docs and version

- `resources/META-INF/neoforge.mods.toml` becomes `version="0.4.0-beta.1"`, and the jar becomes `colony_seasons-0.4.0-beta.1.jar`.
- New `CHANGELOG-0.4.0-beta.1.md`, an entry in `docs/CHANGELOG.md`, and the build's lines in `BUILDING.md` (the csstyles commands).
- `docs/design.md`: the config row (section 9), the particles sentence (`:222`), and a short "Supporter looks" section that
  points here.
- `README.md` and `release/curseforge-description.md` get a short "Supporter looks" section. It must pass
  `check_public.py`: no hype words, no emoji, no em dashes, no machine paths. Draft:

  > Colonies whose owner supports Lovkar's mods can give the Decorator's work a different look in the Style tab of his
  > hut: colour palettes, gold decorations and a gold tree, other tree stars, a mark in the New Year fireworks, and more.
  > The looks are cosmetic only; they change nothing else. To know who supports, the server reads the public list at
  > supporters.lovkarsquid.com every 10 minutes (it holds salted hashes, no names). Server owners can turn this off with
  > `supporterLooks = false` in `colony_seasons-server.toml`.

- `release/VERIFY.md`: in-game checks for the owner. Open the Style tab as a non-supporter and see the locks. As a supporter,
  pick each look and see the walls and the tree change within a minute. Look at the plaque and at the New Year emblem.
- Renders for the owner come from `tools/render_decor.py`: every style on the wall set and the tree, and every star shape.
  They go in `docs/renders/supporter/`.

## 10. Chunks (build order)

| Id | Title | Builder | Needs design | Depends on |
|---|---|---|---|---|
| S1 | Supporter reader, saved choice, Style tab, packet, config | opus | no | none |
| S2 | Styled blocks and the restyle sweep (placeholder looks) | opus | no | S1 |
| S3 | The looks: palettes, Gold, Mantle tree, star shapes | sonnet | yes | S2 |
| S4 | The plaque | sonnet | yes (fallback drawn) | S2 |
| S5 | Emblem fireworks | sonnet | yes (fallback drawn) | S1 |
| S6 | Release text, version, VERIFY, renders | sonnet | no | S3, S4, S5 |

S4 and S5 can run beside S3. S6 is last. Each chunk's brief is in the workflow's chunk list. The briefs repeat sections
2–9 for their part.

## 11. Questions for the owner (the build goes on with the default shown)

- **Q1.** Mantle on the wall decorations too? Default: yes, with Mantle's palette, so the colony matches its tree. Tree-only
  is a one-line change.
- **Q2.** Street pieces (snowmen, lantern posts, street garland and lights) stay Classic in 0.4.0. Should they get the looks later?
- **Q3.** Who may change the look? Default: anyone with the hut-managing right (as for the other hut settings). The tier is
  always the owner's. Owner-only is a one-line change.
- **Q4.** Gold needles: answered on 11 Dec, gilded needle tips too (`StyleRules.NEEDLES_GOLD = true`).
- **Q5.** Plaque default: on for a Titan colony until switched off (default), or off until switched on?

## 12. Looks still to be seen by the owner

Everything below was drawn by the builder because the design folder (`design/supporter/` of the main checkout) does not have it.
Every other texture, palette, shape and model comes from the design: the palette table is `tools/textures/styles.py`, and a
check against the design's PNGs found all 103 wall, ornament, tinsel and needle textures and all eight star textures
pixel-identical. Renders are in `docs/renders/supporter/` (made by `bash tools/render_decor.sh supporter`).

### S3 (the looks)

| Piece | File | Render |
|---|---|---|
| Gold needles: green needles with gold tips (the owner's wish of 11 Dec; 16 tips of two pixels each on 160 needle pixels, doubled from 8 on the owner's word of 12 Dec; four hand-picked greens close to the game's spruce tint, so they sit beside the tinted ornament leaves without a visible seam, and none of them a tinted or raw spruce-leaf pixel; the needle layout is the one of the design's `mantle_leaves`) | `textures/block/gold_leaves.png` (from `styles.py` `gold_leaves()`), models `festival_needles_gold`, `festival_needles` blockstate | `2026-12-12-s3-gold-needles.png` (the design's Gold row above, the mod's Gold row below), `2026-12-12-s3-tree-gold.png` |
| Gold gift piles: three boxes in yellow gold, white gold and bronze with white gold, yellow gold and purple velvet ribbons | `gift_red_gold.png`, `gift_green_gold.png`, `gift_blue_gold.png`, model `gift_pile_gold` | `2026-12-12-s3-pieces-gold.png` |
| Gold firework crate: gold boards, a purple burst, gold straw and rocket paper | `firework_crate_side_gold.png`, `firework_crate_top_gold.png`, `firework_tube_gold.png`, model `firework_crate_gold` | `2026-12-12-s3-pieces-gold.png` |
| Models of the stars: the design's star textures are used as drawn, but the models are built by `tools/textures/tree.py` (a slab per plane with a few core boxes, as the Classic star), not the design's one box per pixel row | `tree_star_<shape>[_lit]`, `large_star_{lower,upper}_<shape>[_lit]` | `2026-12-12-s3-sheet-stars.png` |
| The festival needles' blockstate and the Mantle models of the ornament and tinsel leaves (the design only has the Mantle needle texture) | `festival_needles.json`, `festival_needles_mantle.json`, `*_mantle*.json` | `2026-12-12-s3-tree-mantle.png`, `2026-12-12-s3-tree-mantle-night.png` |

Decisions to look at: the Gold finish does not change the stars (the Classic star is already in the design's gold palette);
Mantle shows the Classic gift pile and crate (the design keeps them as shipped); the Mantle planter in polished blackstone
and the soul lanterns of the design's Mantle tree are vanilla swaps in a Titan blueprint and are not part of S3.
`mantle_leaves.png` is the design's texture: the game's spruce-leaf layout in six dark tones.

### S4 (the plaque)

The design folder's plaque (`plaque.png` and the models in `models/<style>/`) is an off-white board with a gold frame and
brown text, drawn for a picture with the name baked in. The owner's binding words are gold and white, so the mod does not
use that board: the text colours are white `#F4F1EA` and gold `#F0C030` (the fallbacks of section 4), and they need a dark
board to read on. The builder drew the fallback of section 4 instead.

| Piece | File | Render |
|---|---|---|
| The plaque block: a dark-wood board with a gold frame (14 x 10 px) on a 2 px post, drawn by `tools/textures/plaque.py` (called from `make_all.py`) | `textures/block/supporter_plaque.png`, model `supporter_plaque`, blockstate `supporter_plaque` (four facings) | `docs/renders/supporter/2026-12-12-s4-plaque.png` (by the small spruce), `2026-12-12-s4-plaque-face.png` (the board with the two lines for a short and a 16-character name: the vanilla font and the renderer's own layout, a layout preview, not an in-game capture) |
| The two lines of text: white "With the support of" (`com.colony_seasons.plaque.line1`) above the owner's account name in gold, scaled down to fit a long name; drawn in the game's font by `client/SupporterPlaqueRenderer` | none (drawn when the block is rendered) | the face preview above |

Decisions to look at: gold and white on a dark board against the design's brown on off-white; the plaque stands one cell
beyond the tree at a marker (on a Town Square beside the gift cell, never on the side towards the tree) with no pad under it, where the design's picture has a
3-block blackstone pad; no glow; half a pixel of dark wood between the text and the frame.

### S5 (the emblem)

The design folder has three emblem point maps (`textures/fireworks/emblem_colossus.png`, `emblem_crown.png`, `emblem_signal.png`),
so nothing was drawn by the builder: `tools/emblems.py` turns two of them into the rows of `festival/Emblems.java`.

| Piece | Source | Note |
|---|---|---|
| The Colossus mark: a colossus head in purple `#A46CF0` points with white eye slits (17 x 22 cells, 36 points; 97 dense, see below) | `emblem_colossus.png` | one lit pixel of the design's map is one cell and one point |
| The Titan mark: a gold `#F7D055` crown with white jewels (21 x 17 cells, 38 points; 148 dense, see below) | `emblem_crown.png` | the design drew a second Titan candidate, the Mantle signal (`emblem_signal.png`); the crown is the plan's own fallback for Titan. `python tools/emblems.py --write titan=<path to emblem_signal.png>` swaps it |

Decisions to look at: the design's maps are sparse (a spark every second pixel, the design's "2 px = 1 burst unit"), so at half
a block a cell the marks are a constellation of points about a block apart, 8.5 to 10.5 blocks wide and 8 to 11 high, not a filled picture; the
marks also follow the small dusk sparkle (three rockets) and not only the big show; the burst height the mark hangs at was
measured on the rig (`Emblems.BURST_HEIGHT`).

**The owner's answer (12 Dec 2026): denser marks.** He looked at the sparse previews and asked for denser points. The
marks keep their shapes, sizes and colours; `tools/emblem_maps/draw.py` draws them again as character grids with closed
lines, and `tools/emblems.py` now reads those maps by default (the design's sparse maps stay in the main checkout's design folder):

| Mark | Cells | Points | What changed |
|---|---|---|---|
| Colossus | 17 x 22 | 97 (was 36) | continuous dome, brim, sides and jaw; a ridge on the helmet, brows, a nose, a closed mouth; three-cell white eye slits |
| Titan | 21 x 17 | 148 (was 38) | continuous posts and three-peak outline, a jewel above each peak; a solid gold band with a white jewel cross in the middle and one jewel each side |

Both stay under the limits (24 x 24 cells, 220 points, 4 colours). A drawing now sends 97 or 148 points to each player in range,
four times over 1.5 seconds.

Layout previews of the two dense marks head-on (not in-game captures): `docs/screenshots/2026-12-12-s5-emblem-colossus.png` and `2026-12-12-s5-emblem-titan.png`, made by `python tools/emblems.py --preview <folder>`.

### S6 (release)

Nothing new was drawn. The owner looked at S3's gold needles on 12 Dec and chose "a little more gold": the generator now
gilds sixteen tips instead of eight (32 of the 160 needle pixels, exactly the 20 percent ceiling of `tools/check_models.py`,
the rest green); the three-row comparison (the design's Gold row, the eight tips, the sixteen) is
`docs/screenshots/2026-12-12-s6-gold-needles.png`, and the renders in `docs/renders/supporter/` that show the Gold needles
were made again (`bash tools/render_decor.sh supporter needles` for the trees, the walls and the comparison; the Gold tree
at night, `pieces-gold` and `sheet-looks` in the review). All final renders are in `docs/renders/supporter/`; the two emblem layout
previews are in `docs/screenshots/`. The owner's in-game checks are in `release/VERIFY.md`.

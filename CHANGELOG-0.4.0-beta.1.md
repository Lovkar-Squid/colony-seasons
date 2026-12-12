# Colony Seasons 0.4.0-beta.1

Supporter looks. For NeoForge 1.21.1 with MineColonies 1.1.1420 or newer in the 1.1 line, Structurize and Domum
Ornamentum. Serene Seasons and Trade Post for MineColonies are optional. Install it on the server and on every client;
the network protocol changed (it is now 4), so a client and a server of different versions will not connect.

Worlds of 0.1.0, 0.2.0 and 0.3.0 load unchanged. The choice of look is saved per colony in a new file,
`data/colony_seasons_styles.dat`, in the world's own data folder; a colony with no choice shows Classic, the look of
every earlier version, so nothing already standing changes by itself.

## New

- Supporter looks. A colony whose owner supports Lovkar's mods can give the Decorator's work a different look in the new
  Style tab of his hut window. The looks are cosmetic only: no amount, cost, speed or behaviour changes.
- Tiers. Everyone has Classic. Waker and up pick one of four colour palettes for the wreath, the garland, the lantern
  string, the fairy lights, the baubles and the tinsel. Colossus and up also get Gold (gold decorations and a gold tree
  with gilded needle tips), three other shapes for the small and the large tree star, and a mark of their tier in the New
  Year fireworks. Titan also gets Mantle (the whole tree in dark needles with teal ornaments and a signal star) and a
  plaque by the tree that reads "With the support of" and the owner's Minecraft name, which the tab switches on or off.
- The tier that counts is the colony owner's. Rows the owner may not use show a lock and the tier they need, and the
  server checks every choice again. If the owner stops supporting, the colony shows Classic, the choice is kept, and the
  look comes back with the tier. Anyone who may manage the hut can change the look.
- The New Year emblem. At the end of each New Year show of a Colossus or Titan colony, the server draws the tier's mark
  in the sky in points of light, four times over about a second and a half. It costs no rocket, follows the existing
  firework and festival settings, and is drawn whatever the player's particle setting is. The marks are closed
  outlines of points: a helmeted head for Colossus, a crown with a jewelled band for Titan.
- To know who supports, the server reads the public list at supporters.lovkarsquid.com every 10 minutes. It holds salted
  hashes and no names; the server only downloads the list and sends it no player data. New server setting `supporters.supporterLooks` (true) in
  `colony_seasons-server.toml`: false reads nothing and every colony shows Classic, the choices kept.
- The New Year fireworks now go up from the rooftops all over the colony instead of from one spot on the square, one
  rocket after another from a different place, and they fly higher. The lit tree's greeting still goes up from the
  square, and the supporter mark still comes last, now higher in the sky.
- Two new blocks: the festival tree needles (what a Gold or Mantle tree is made of in place of spruce leaves; they burn
  and break like spruce leaves and have no item) and the supporter plaque (no item and no drop; only the Decorator puts
  it up).
- Styled blocks keep their look in the blueprints' own states, so a Classic colony places exactly what 0.3.0 placed.

## Known limits

- The street pieces (snowmen, lantern posts, the street garland and lights) stay Classic in 0.4.0.
- The plaque is drawn for names up to 16 characters and is scaled down to fit; it has no glow.
- After a server start a colony keeps the look it last showed until the supporter list is read, for at most 10 minutes;
  if the list still cannot be read then, it shows Classic. A failed later read keeps the list read last.
- The limits of 0.3.0 still hold (one main Town Square, the Winter Festival and New Year only, English only).

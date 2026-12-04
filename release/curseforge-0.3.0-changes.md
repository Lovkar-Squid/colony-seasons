# CurseForge page: what 0.3.0 changes

For the owner's approval. `curseforge-description.md` as it stands is the page of 0.2.0. Everything below is NEW (text
added); no line of the old page becomes untrue. Nothing else is touched.

## NEW: a section between "Festival stalls" and "Clothes"

## Snow in winter

New in 0.3.0. In winter the colony looks as if it has snowed: the natural ground, the tops of the trees and the roofs of
the houses are drawn white, with the game's own snow texture. It is a look and nothing else, drawn by each player's own
game: no snow layers, no block changes, nothing to shovel, and farms and colonists never notice. Paths and paved streets
stay clear.

While the Winter Festival is on (1 December to 6 January) it is white all the time. Otherwise the snow comes in patches
over the first two days of the in-game winter and melts the same way over the last two. Biomes without rain or snow stay
as they are.

Each player chooses with `winterGround` in `colony_seasons-client.toml`: `auto` (the default), `full`, `light` (the
natural ground only) or `off`. `auto` means `full`, or `off` when Serene Seasons is installed, because that mod lays real
snow. The look goes by simple rules, so a street of plain stone or gravel two blocks deep, an open wooden deck or an
outside staircase can turn white too, and Distant Horizons' far landscape stays green.

## NEW: in "The Decorator's wand", before the sentence about `decorator.streetLights`

The lantern posts he puts up light themselves at dusk and go out at dawn; a post you place yourself stays as you set it.


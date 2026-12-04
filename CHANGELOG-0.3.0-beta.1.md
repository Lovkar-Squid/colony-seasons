# Colony Seasons 0.3.0-beta.1

Snow in winter, without the snow, and lantern posts that light themselves at dusk. For NeoForge 1.21.1 with MineColonies 1.1.1420 or newer in the 1.1 line, Structurize
and Domum Ornamentum. Serene Seasons and Trade Post for MineColonies are optional. Install it on the server and on every
client.

Worlds of 0.1.0 and 0.2.0 load unchanged, and this version saves nothing new. The snow is drawn by each client; the
lantern posts are switched by the server.

## New

- The snowed-over ground. In winter the natural ground, the leaves of the trees and the roofs of the houses are drawn
  white where they lie under the open sky, with the game's own snow texture. It is a look only: no snow layers, no block
  changes, nothing to shovel, and farms and colonists are not affected.
- It is there all the time while the Winter Festival is on (1 December to 6 January). Otherwise it comes in patches over
  the first two days of the in-game winter and melts the same way over the last two.
- Paths and paved streets stay clear, as if the colonists had shovelled them. So do farmland, crops, water, ice, carpets,
  rails, the mod's own decorations and the Town Square's paving, and biomes without rain or snow.
- Roofs of Domum Ornamentum shingles turn white, and so do stairs and slabs where they are a roof.
- A setting for each player, `winterGround` in `colony_seasons-client.toml`: `auto` (the default), `full`, `light` (the
  natural ground only) or `off`. `auto` is `full`, and `off` when Serene Seasons is installed, because that mod lays real
  snow in winter.
- Modpacks can add blocks with block tags (`colony_seasons:winter_ground/...`, listed in the README).
- The Decorator's lantern posts light themselves. A post he puts up on a marked spot is lit from dusk to dawn and out by
  day, whether the festival tree is lit or not; one put up at night comes on lit. The tree's lighting no longer switches
  them. A hand on a post still switches it until the next dusk or dawn, and a post a player placed himself stays fully
  manual. The fairy lights and the other street pieces are as before.
- A hand-edited `winterGround = "Full"` in the client config is read as `full` instead of being reset.

## Known limits

- The look goes by simple rules. Gravel and stone streets two blocks deep turn white, and so do a path of plain dirt, an
  open wooden deck and a bridge over a dry drop. Roofs of full blocks stay bare.
- Distant Horizons' far landscape stays as it is.
- Blocks another mod draws in its own way through Fabric's rendering API (frost on windows, some connected textures) are
  left to that mod and stay as they are.
- The limits of 0.2.0 still hold (one main Town Square, the Winter Festival and New Year only, English only).

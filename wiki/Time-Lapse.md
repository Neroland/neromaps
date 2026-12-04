# Time-Lapse

See your world as it looked on an earlier day: the field before the farm, the hill before the quarry. The server keeps
dated snapshots of the terrain it maps, and the world map gets a time slider to step back through them.

Time-lapse needs NeroMaps 1.0 on both the server and your game, server capture on, and the server's `timelapse`
policy on (it is by default). See [Server Policy](Server-Policy).

## Using it

Open the world map (**M**). When the server has kept at least one snapshot of the dimension you are in, a slider
appears at the bottom of the map.

- The **right end is Now**: the live map, as usual. The map always opens there.
- Slide left to pick an earlier day. Each step is a day on which some terrain was recorded, shown as `yyyy-MM-dd`.
- While a past day is shown, a **Viewing yyyy-MM-dd** banner sits above the slider, and the map shows only terrain
  from the server as it was on that day. Tiles load as you look around.
- Past days are shown at the closer zoom levels only; zooming out stops at the farthest level history supports.
- Slide back to **Now**, close the map or switch dimension to return to the live map.

The minimap always shows now. Time-lapse covers the dimension you are in, not one you are viewing from another
dimension.

## What a day shows

A tile's old look is kept when it changes, at most once every `timelapseIntervalDays` days (7 by default), stamped with
the day it was kept. Picking a day shows each tile as it last looked on or before that day. A tile that has not
changed since then, or was first mapped later, shows as it looks now.

## Who sees what

History is **terrain only**: heights, surface blocks, biomes and water. It has no owner and records nothing about
who changed the land. You see a past day only **inside your fog of war as it is today**, cut exactly like the live
map: a place you have not explored stays hidden in the past too. On a public-map server you see everything, as on the
live map. Terrain other players shared with you is not part of history.

Your game keeps at most 64 history tiles in memory while the map is open and never writes them to its map cache.

## For server operators

- Snapshots live in `<world>/data/neromaps/history/`, one folder per dimension and day.
- `timelapseMaxMegabytes` (256 by default) caps them for all dimensions together; when it is reached, the oldest days
  are deleted first. See [Config](Config).
- `/neromaps timelapse status` shows how many snapshots are kept and their size; `/neromaps timelapse clear` deletes
  them all. See [Commands](Commands).
- Turning `timelapse` off stops new snapshots and history answers. Snapshots already kept stay on disk until cleared.
- The server never loads a chunk for history: snapshots are taken only when capture rewrites a tile from a chunk that
  was already loaded. Snapshot files are written on the capture worker, never on the server thread.

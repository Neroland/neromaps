# Server Policy

Operators set the map policy in `config/neromaps.properties`. It is sent to every player when they join and after
`/neromaps reload`. A player cannot turn on what the policy forbids; their settings show why a control is locked.
The server also enforces every rule on its own side.

| Key | Default | What it does |
|-----|---------|--------------|
| `caveMode` | `true` | Allow the client-only cave-mode slice |
| `radarHostile`, `radarPassive`, `radarTamed`, `radarVehicles`, `radarItems` | `true` | Entity radar categories allowed. **Reserved**: there is no entity radar in 0.1.0 |
| `radarPlayers` | `false` | Show other players on the radar (never sneaking or invisible players). **Reserved**, as above |
| `waypointTeleport` | `false` | Allow operators to teleport to their own waypoints. **Reserved**: no teleport command ships in 0.1.0 |
| `deathWaypoints` | `true` | Record death points |
| `waypointLimit` | `256` | Waypoints per player (1-4096) |
| `publicMap` | `false` | Everyone sees all captured terrain, without fog of war. Players are told on join |
| `exploreRadiusChunks` | `8` | Chunks around a player that count as explored (1-32, capped by the view distance) |
| `serverCapture` | `true` | Capture terrain on the server for shared maps, merged atlases, wall maps, map tables and the companion app |
| `debugOverlays` | `false` | Allow the minimap's grid and chunk-border overlays |
| `fields` | `true` | Send heat-map fields (pollution, radiation, growth and the like) from the other Nero mods, cut to each player's fog of war, and for a field you must measure, to the chunks that player measured |
| `fieldsPublic` | `false` | Show [measured-only fields](Instrument-Maps#measured-only-fields) (the ones a player normally measures first, with a Survey Kit or a mod's instrument) wherever each player's fog of war allows, without measuring. Policy flag bit 20 |
| `ranges` | `true` | Send each player their own travel ranges (oxygen, battery, fuel) for the [Lifeline](Lifeline): at once when one starts or ends, a change at most once a second. Off: the Lifeline switches are locked with the reason |
| `systemChart` | `true` | Answer system-chart requests for the [Star Chart](Star-Chart): the worlds and each player's own stations and routes. Off: the Star Chart button shows why it is locked |
| `locatedAlerts` | `true` | Pass [located alerts](Located-Alerts) (a stalled duct, a hot reactor) to their owner's map while they are online |
| `markerCards` | `true` | Show [marker cards](Marker-Cards): what a mod's companion-app section shows that player for a selected marker, and the actions it lists |
| `mapInk` | `true` | Allow [map ink](Map-Ink): sheets players draw on their world map, sharing them by consent and printing them on wall maps. Off: the server takes no ink edits and sends no ink (stored sheets are kept) |
| `pings` | `true` | Allow [pings](Located-Alerts#pings): a marked spot sent to the players who share live positions with the sender both ways, for 30 seconds, within 512 blocks, never stored |
| `charts` | `true` | Allow [charts](Charts): reading a chart (its ground joins the reader's explored map, its mark becomes a waypoint) and drawing one at the Cartography Desk. Off: charts say so and do nothing, and the desk's Chart tab is locked. Policy flag bit 21 |
| `timelapse` | `true` | Allow [time-lapse](Time-Lapse): the world map's time slider over dated terrain snapshots, cut to each player's fog of war. Off: the server keeps no new snapshots and answers no history requests (snapshots already kept stay until `/neromaps timelapse clear`) |

With any of `fields` to `timelapse` (`pings` and `charts` included) off, the server sends nothing of that kind, and players' clients drop what they held.
`fieldsPublic` only widens `fields`: with `fields` off it does nothing.
Clients from before NeroMaps 1.0 get none of them either way.

`/neromaps policy` (operators) shows the live values. Edit the file, then run `/neromaps reload`.

## Fog of war

Each player has their own explored area: the chunks within `exploreRadiusChunks` of where they have been. The
server never shows terrain outside it, except terrain another player shared with them, or everything when
`publicMap` is on. Turning `publicMap` off again restores fog of war, because exploration is still recorded.

## Server capture

Server tiles are copied only from chunks that are **already loaded**; NeroMaps never loads, generates or keeps a
chunk loaded for the map. Capture runs only while something needs server tiles: a request in the last
`captureDemandMinutes`, a loaded wall map or map table, or [time-lapse](Time-Lapse) while at least one player is online
(`timelapse` on, and the server setting `timelapseCapture` on, as it is by default). Otherwise the server only notes
which chunks changed. See [Config](Config) for the tuning keys.

With `serverCapture` off, shared maps, merged atlases, wall maps and map tables show only what each player's own game
mapped, and the companion app says the server keeps no maps for it. The minimap and world map keep working from each
player's own client.

## The default policy

Out of the box: minimap on (a client setting), fog of war on, public map off, server capture on, players on radar off
(and no radar in 0.1.0), death waypoints on, waypoint limit 256, cave mode allowed, debug overlays off. Push
notifications in the companion app are off until each player turns them on in the app.

## Data the server keeps

- The `neromaps:players` saved data in the world's `data/` folder (and its backup): one record per player who used NeroMaps (waypoints, death
  points, explored chunks, shares, pending requests, privacy toggles), read through Neroland Core's corrupt-file
  recovery. It never holds a position or a position history. It is erased per player by Core's `/neroland data
  eraseme` and `/neroland data erase <uuid>`, and by Core's inactive-player retention.
- For a field you must measure (a mod's Geiger counter, for instance), which chunks each player measured, inside the
  same player record: no reading and no time. Ranges, the system chart, alerts and marker cards are never stored.
- Each player's [map ink](Map-Ink) sheets, inside the same player record: no times, never a position.
- Nothing about [charts](Charts): reading one only adds explored chunks and, for its mark, a waypoint to the reader's own
  record. A chart item holds a dimension, a square of chunks and at most one mark; never who drew or read it.
- `<world>/data/neromaps/tiles/`: terrain tiles only, capped by `serverTileDiskMb`. Safe to delete at any time.

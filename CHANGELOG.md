# Changelog

All notable changes to NeroMaps are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the project uses
[Semantic Versioning](https://semver.org/).

## [Unreleased]

### Fixed

- For contributors: `tools/launch.py`, which the Run, Debug and Server tasks use, also starts on Python 3.8.

## [1.6.0] - 2026-12-28

### Changed

- Block textures have new, slightly brighter shading, in one style shared by all Neroland mods. Every
  block keeps its own colours. The glowing parts look the same as before.
- Blocks of the other Neroland mods have their new shades on the map too. Blocks and Nerospace biomes that were added
  since the last update of the map colours now have their own entries.
- The map colours follow the latest block textures of the other Neroland mods. The seven Neroland Core ores that are
  drawn over stone or deepslate now show as that rock with a hint of the ore, not as plain rock.
- Requires Neroland Core 1.39.2.
- For contributors: block textures are finished by `tools/neroland_style.py` (`--check`), and
  `tools/art/gen_map_art.py --check` now compares every generated texture and model without writing anything.
- For contributors: the Run, Debug and Server tasks in the workspace now build the Neroland mods they need before the game
  starts, through `tools/launch.py`, and the Fabric jars Gradle asks for whichever loader you start. They also cover
  Minecraft 26.4.1.

## [1.5.1] - 2026-12-26

### Fixed

- Ships, berths and ship courses (NeroShips), lost packs (NeroStorage), habitats and cargo routes (Nerospace) and listed
  shops (NeroEconomy) have their own map icons. They were all drawn as the same plain dot.
- Crashes caused by another mod's broken mixin are no longer reported as NeroMaps'.

### Changed

- Requires Neroland Core 1.38.1.
- Dependencies: NeoForge 26.4.1.7-beta.

## [1.5.0] - 2026-12-24

### Added

- A NeroMaps exhibit in Neroland Core's demo world (Singleplayer, Nero Mods Demo) on Minecraft 26.3 and newer: a small
  landscape with a Map Table, a signpost and trail markers in it, a printed wall map that draws it, a Cartography Desk
  with supplies and a Planet Globe, each with a short sign. The maps follow fog of war as everywhere else, and the
  exhibit adds no waypoint and stores nothing about you.

### Fixed

- Wall Maps, Map Tables and globes could stay blank until the game or server restarted: one chunk that took longer to
  read than the whole capture time per tick stopped terrain capture for good. Capture now starts again within a few
  ticks.
- The Cartography Desk's tabs show their whole names, and its Inventory label no longer touches the name field. Labels too long for any NeroMaps button are drawn smaller before they are cut short.

### Changed

- Requires Neroland Core 1.37.3.
- Updated the Neroland build plugins to 0.6.1.
- Updated NeoForge, Forge and Fabric API to their latest builds.
- Crash reports name two tags differently (`mc_side` and `build`), because Sentry reserves the old names.
- Rewritten store page description: shorter, current, with a first-hour guide.

## [1.4.0] - 2026-12-20

### Added

- Minecraft 26.4.1 on NeoForge, Fabric and Forge.

### Changed

- The Minecraft 26.4 builds now declare 26.4 only; 26.4.1 has its own builds.
- Requires Neroland Core 1.37.0.
- Updated NeoForge for 26.4 to 26.4.0.34-beta and Forge for 26.4 to 26.4-67.0.8.

## [1.3.5] - 2026-12-20

### Fixed

- Below Minecraft 26.4: a map texture closed by the game's texture manager (for example when another texture was
  registered under the same id, as the world map and wall map pools could do before 1.0.0) no longer crashes the
  client with a `NullPointerException` in `MapTexture.copyToImage` when a map table, wall map or the world map draws.
  The texture is rebuilt under the same id and its owner redraws it; an upload never touches a closed image.

### Changed

- Built against Neroland Core 1.36.0.

## [1.3.4] - 2026-12-17

### Added

- Gallery images in `art/gallery/`, taken by the new `captureGallery` Gradle task (a Fabric 26.4 client game test that
  builds the gallery scene and saves 1920x1080 screenshots; see `art/gallery/README.md`).

## [1.3.3] - 2026-12-17

### Fixed

- Forge 1.21 and newer: block changes did not mark map tiles for a redraw. Forge reads mixin configs only from the jar manifest, which did not name them, so these mixins never ran there. The jar now lists them (Neroland convention plugins 0.6.0).

## [1.3.2] - 2026-12-14

### Fixed

- Creative inventory: on Forge, joining a server that does not run NeroMaps no longer crashes the creative tab. The
  minimap runs client-side, and registry sync removes NeroMaps' items on such a server; the NeroMaps tab now skips
  them instead.
- Memory: the minimap's tile saves no longer pile up while the disk or the world map's background work is busy. Each
  periodic save used to queue a fresh half-megabyte copy of every changed tile; now a tile has at most one save
  waiting, which writes its newest copy. This stops a slow out-of-memory crash on long sessions.

### Changed

- Dependencies: Neroland Core 1.35.2.

## [1.3.1] - 2026-12-14

### Changed

- Build: Gradle 9.9.4 and the Neroland convention plugins 0.5.0 (Stonecutter 0.10.1, Fabric Loom 1.20.2,
  ForgeGradle 7.0.42).
- Dependencies: NeoForge 26.4.0.31-beta, Forge 26.2-65.1.8, Forge 26.4-67.0.4, Fabric API 0.155.5+26.1.2, Fabric API
  0.161.2+26.2, Fabric API 0.169.4+26.3, Fabric API 0.169.4+26.4, Neroland Core 1.35.1, Sentry 8.68.0.
- CI: every GitHub Action now follows its latest major tag, so fixes and minor updates arrive without a change here.
- Tooling: markdownlint 0.42.2 for the local Gradle helper server.

## [1.3.0] - 2026-12-11

### Added

- Spawn points: the minimap and the world map mark the world spawn (a square with a star) and your own respawn point
  (a diamond with a bed: the bed or respawn anchor you last set), each in its own dimension. The world map names them
  on hover. The server sends your respawn point to you alone when it changes and stores nothing new. Turn the markers
  off with the new `spawnPointsShown` setting (Settings, Waypoints tab). Network protocol 3; a client or server on an
  older NeroMaps simply shows no spawn markers.

### Changed

- Dependencies: NeoForge 26.4.0.19-beta.

## [1.2.0] - 2026-12-11

### Changed

- Dependencies: Neroland Core 1.33.0.
- Map colours: the `nerospace:sentry_test` entry is gone from the Nerospace colour table (client and server copies).
  Nerospace no longer ships that block; Neroland Core's own `nerolandcore:sentry_test` keeps its colour in the Core
  table.
- Build: the main development target is now Minecraft 26.4 (settings plugin 0.4.0); older lines are backports.

## [1.1.3] - 2026-12-11

### Fixed

- NeoForge 26.4: the game no longer crashes at startup on current NeoForge 26.4 builds. NeoForge renamed its HUD
  layer classes (gui layers became hud layers) during the 26.4 beta, and the minimap HUD layer was registered through
  the old name.

### Changed

- Dependencies: NeoForge 26.4.0.16-beta, Forge 26.4-67.0.2.

## [1.1.2] - 2026-12-10

### Fixed

- Minecraft 26.4: creating or loading a world no longer stops on "Preparing for world creation". Minecraft 26.4
  accepts only its own command argument types, and this mod's commands used Brigadier's text and number arguments,
  which crashed the command setup. They now use Neroland Core's `CommandArguments`, which picks the right type for
  each Minecraft version; the commands work as before.

### Changed

- Dependencies: Neroland Core 1.32.0.
- Store page: the NeroLink app is out of beta, so the description now links to the app instead of the beta sign-up.

## [1.1.1] - 2026-12-10

### Fixed

- Crash reporting could crash the game: when another mod logged an error whose exception chain loops back on itself,
  the log listener followed the loop until the stack overflowed and the log call threw. It now walks each chain once,
  stops after 64 exceptions, and never lets its own failure reach the code that was logging.

### Changed

- Dependencies: Neroland Core 1.31.1.

## [1.1.0] - 2026-12-08

### Added

- Minecraft 26.4 on NeoForge, Fabric and Forge.
- The code is updated for the Minecraft 26.4 API (block sound sets, menu slot sections, the new screen, command permission and client registry calls).

### Changed

- Dependencies: Forge 26.4-67.0.0, NeoForge 26.4.0.4-beta, Fabric API 0.169.3+26.4, Neroland Core 1.31.0, Forge 26.2-65.1.7, Forge 26.3-66.1.11, the Neroland convention plugins 0.3.0.

## [1.0.1] - 2026-12-05

### Changed

- Time-lapse records history on its own: while the `timelapse` policy is on and at least one player is online,
  server capture runs without a NeroLink app request or a loaded wall map, in singleplayer and on servers alike. It
  keeps every existing limit: `captureBudgetMicros` per tick, a quarter of it while the server is behind, nothing below
  `captureMinTps`, only chunks that are already loaded, and scanning, encoding and writing on the capture thread. The
  new server setting `timelapseCapture` (on by default) turns this off; capture then runs only for tile requests and
  wall maps, as in 1.0.0.
- For time-lapse, the loaded chunks around each player are queued once per server session, so terrain explored
  before capture ever ran gets a first picture that later changes are compared with.
- `timelapseIntervalDays` now defaults to 1: a changed terrain tile keeps one snapshot a day. Existing config files
  keep the value they have.
- A snapshot now holds only a look that lasted into a new day: a tile that is first captured or fills in as players
  explore keeps nothing that same day.
- The world map shows "Time-lapse: no earlier days recorded yet" where the time slider goes while the server has no
  earlier day to show, instead of nothing.
- `/neromaps timelapse status` also says whether capture is running, paused or idle and why, how many earlier days
  are recorded, the snapshot interval and how many chunks wait for capture (numbers only).
- Requires Neroland Core 1.28.0 or newer.

### Fixed

- Time-lapse never recorded anything, and the world map showed no time slider, in singleplayer and on servers where
  nobody used the NeroLink app or a wall map: capture only ran for those, so no tile was ever captured and no snapshot
  kept.

## [1.0.0] - 2026-12-05

### Added

- The groundwork for Neroland Core 1.27.0's map additions, on the server and in the client's memory (the entries
  below draw them): lines and area height bands in layers, marker cards, fields (heat maps), travel ranges, the system
  chart and located alerts.
- Fields: the server offers every registered field and answers a client's request for one field over the bounds it
  views, cut to the chunks that player may see (their fog of war, or everything on a public map). For a field a player
  must measure, the answer is also cut to the chunks they measured themselves.
- Measured fields: when a mod reports that a player took a reading, NeroMaps records which chunks it covered in that
  player's own record (chunks only: no value, no time; at most 16 fields per player). `/neromaps export`, Core's
  `/neroland data exportme` summary, erasure and retention cover it. The player store's schema version is now 2; worlds
  saved by earlier versions load unchanged.
- Marker cards: a selected marker can show one section of a mod's NeroLink module, asked on the server as that player,
  and the actions the card lists. The card itself stays on the server; answers are capped at 16 KiB.
- Travel ranges: a range that starts or ends (or moves to another dimension) reaches its player within a quarter of a
  second; a change of value goes at most once a second; nothing is sent while nothing changes. The system chart goes
  on request and located alerts to an online owner. None of them is stored.
- Flow lines: the lines in map layers (a duct, a beam, a cargo route) are drawn on the world map and the minimap in
  their own colour, or a stable colour of their layer. A flowing line has dashes moving from its start to its end, an
  idle one is solid and dimmed, a stalled one has still amber dashes that pulse slowly. Hovering a line on the world
  map names it. At most 4096 pieces on the world map and 512 on the minimap, nearest first. The layer toggles hide
  them like the layer's markers.
- Lifeline: with a travel range (oxygen, battery, fuel), the minimap shows a ring at half the remaining reach (there
  and back), a readout line such as "Oxygen: 240 m", and the nearest safe point as a mark on the map or an arrow on
  the rim, with its distance. The ring turns amber at the range's warning distance and pulses red when the nearest safe
  point is further than the whole reach. The world map shows the ring, every safe point and a legend. The state is
  also written in the readout, never shown by colour alone.
- Settings **Lines on minimap**, **Map animations**, **Lifeline ring** and **Safe point arrow** (all on by default)
  on a new **Lines & Alerts** tab. **Map animations** off (or **Reduce motion** on) stills the moving dashes and
  every pulse. The range toggles are locked, with the reason, when the server's `ranges` policy is off.
- Server policy keys `fields`, `ranges`, `systemChart`, `locatedAlerts` and `markerCards` (all on by default);
  `/neromaps policy` lists them. With one off, the server sends nothing of that kind.
- Located alerts: an alert a mod raises for you at a place (a stalled duct, a hot reactor) shows on the world map as a
  ring in its severity's colour (blue, amber, red; the more severe, the faster it pulses) with an edge pin when it is off screen, and on
  the minimap as a mark or a rim arrow (setting **Alerts on minimap**). A new alert plays one soft chime, at most every
  5 seconds (setting **Alert sound**). An **Alerts** panel on the world map lists them, newest first, with a **Go**
  button that centres the map on one. An alert goes when its time is up (5 minutes if the mod gives none) or when the
  mod clears it. Alerts are held in memory only, on the server and the client.
- Pings: press the **Ping** key (unbound by default) to mark the block you look at, or middle-click the world map, and
  the players who share live positions with you both ways see it on their maps with your name for 30 seconds. Within
  512 blocks of you, in your dimension, at most 3 showing at once, one every 2 seconds; never from spectator mode.
  Nothing about a ping is stored. New server policy key `pings` (on by default, policy flag bit 19).
- Marker cards on the world map: click a marker that has a card to open it beside the marker. It shows the mod's
  section as rows (nested values flattened, long text cut) and a button for each action the card lists; the result
  of an action (done, refused with the reason, or unavailable) shows on the card, which then refreshes. Escape, a
  click elsewhere or a change of dimension closes it.
- Map ink: sheets of lines, areas and notes you draw on the world map (an **Ink** panel with Pen, Zone, Note and
  Eraser tools, seven colours and three pen widths; right or middle drag pans while a tool is active). Each sheet
  belongs to one dimension. Lines and area outlines also show on the minimap (setting **Ink on minimap**, on by
  default). Up to 16 sheets per player, 256 items and 4096 points a sheet, 64 points a line or area; a drawn line is
  simplified before it is sent.
- Ink is kept in the player's record (schema 2; records without ink load unchanged), and `/neromaps export`, Core's
  `/neroland data exportme` summary, erasure and retention cover it.
- `/neromaps share ink <player> <id>` and `/neromaps unshare <player> ink`: a sheet is seen by another player only
  after they accept, read-only and kept up to date. Deleting a sheet or erasing either player's data ends its shares.
- Printing a sheet on a wall map: use a printed wall map with an empty hand. The wall keeps an anonymous copy of the
  lines, area outlines and note dots on its area, shown to everyone who sees it, while it shows the same print.
- Server policy key `mapInk` (on by default, policy flag bit 17). With it off the server takes no ink edits and sends
  no ink; stored sheets are kept. Ink edits are rate limited (8 additions and 4 other edits a second per player).
- Time-lapse: the server keeps dated snapshots of captured terrain tiles, and the world map has a time slider (the
  right end is **Now**) to see your own dimension as it looked on an earlier day, with a "Viewing <date>" banner. A
  tile's old look is kept when it changes, at most once per `timelapseIntervalDays` (default 7); history is cut by
  your fog of war today exactly like the live map, holds no player and is kept under
  `<world>/data/neromaps/history/`, capped at `timelapseMaxMegabytes` (default 256 MB, oldest days dropped first).
  The client keeps at most 64 history tiles in memory and never writes them to its map cache. Past days are shown at
  the closer zoom levels only. The minimap always shows now.
- Server policy key `timelapse` (on by default, policy flag bit 18), and `/neromaps timelapse status` and
  `/neromaps timelapse clear` for operators. History requests are rate limited like live tile requests (dates once a
  second).
- Instrument maps: the world map's **Layers** panel has a **Fields** section listing every field the server offers
  (radiation, pollution, ore richness and the like) with its unit. Pick one (or **None**) to lay it over the terrain
  as a heat map, one translucent cell per chunk, coloured on the field's own ramp across its range. A legend shows
  the field's name and unit, the ramp from minimum to maximum, and the value under the cursor ("Not measured here"
  where a measured-only field has not been surveyed). The client asks for the part of the map in view, nearest first,
  within the server's rate limit, keeps the answers in memory only and asks again after 30 seconds.
- Settings **Field opacity** (60 % by default) and **Field on minimap** (off by default) on the **Instruments &
  Floors** tab. With **Field on minimap** on, the picked field also shows on the minimap, under lines, ink and markers.
- Survey Kit (`neromaps:survey_kit`): use it to measure every measured-only field in your chunk and the eight chunks
  around it, in the dimension you are in; your map then shows those fields there. Two second cooldown; the item
  holds no data. Crafted from an amethyst shard, two copper ingots, a compass, redstone and two sticks.
- Server policy key `fieldsPublic` (off by default, policy flag bit 20): shows measured-only fields wherever a
  player's fog of war allows, without measuring first. Fog of war still applies.
- Star Chart: the system other mods describe (stars, planets, moons, stations and the links between them, with their
  flow), opened by scrolling out once more past the world map's widest zoom, by the world map's **Star Chart**
  button, or by the **Open the Star Chart** key (unbound by default). Bodies sit on rings by their orbit, moons on
  small rings about their planet, stations as diamonds; the layout is the same every time and drifts slowly unless
  **Map animations** is off. "You are here" marks the body of your dimension. Clicking a visited body (or scrolling
  in over it) opens the world map on its dimension when you have a map of it; bodies not yet visited are dimmed. The
  chart is asked for on open and every 10 seconds while open, and is held in memory only. With the server's
  `systemChart` policy off the button shows why it is locked; with no mod providing a chart it is not offered.
- Charts (`neromaps:chart`): a small map of one 32 x 32-chunk square of a dimension and at most one marked place.
  Use one to read it: its ground joins your explored map and its mark becomes a waypoint (skipped, with a message,
  when your waypoint list is full). A chart is not used up, reading it again adds nothing twice, and it can be read
  once every 2 seconds. Its tooltip shows the chunk count, the mark's name and the dimension, never coordinates. A
  chart holds no one's identity and no time; damaged or unknown data shows as "Unreadable chart" and does nothing.
- Chart fragments (`neromaps:chart_fragment`): numbered pieces of one chart that other mods can put in their loot
  through a documented data component. Join every piece on the Cartography Desk's new **Join** tab (3 x 3 grid; all
  pieces are used); the tab names the missing pieces.
- Cartography Desk **Chart** tab: paper and the 32 x 32 chunks around you make a chart of the ground you explored
  yourself, with one of your own waypoints in that square as its mark if you pick one.
- Server policy key `charts` (on by default, policy flag bit 21): with it off, charts say so and do nothing and the
  desk's Chart tab is locked.
- Floor plans: inside a building another mod maps floor by floor (layer areas with height bands), the minimap dims the
  terrain, shows the rooms of your floor filled and outlined, hides the other floors and adds a "Floor 2 of 4" readout.
  Rooms of one layer within 96 blocks of each other are one building; bands that overlap by more than half are one
  floor. The minimap leaves the plan 2 seconds after you step outside every room, with a quarter-second fade (none
  with **Map animations** off). Nothing about it is stored.
- World map floor selector: over such a building, pick one floor or **All floors** (every room as an outline). It
  starts on your own floor when you are inside that building.
- Setting **Floor plans** (`floorPlans`, Auto or Off) on a new **Instruments** settings tab, which also holds
  the field settings.
- Planet Globe: a desk globe (light level 7) that shows a world as a slowly turning sphere, drawn from the same map
  feed as a Wall Map and under the same rules, so each viewer sees only the ground they may already see; the rest is a
  plain grey. Use it with an empty hand to turn it to the next world you have explored at least one chunk of
  (checked on the server; it stays put if there is no other); sneak-use opens the world map on the world it shows.
  The globe stores only which world it shows. It turns and wears a faint ring only with **Map animations** on; it is
  drawn within 48 blocks, at most 8 globe images are kept, each refreshed at most every 30 seconds. Recipe: a glass
  pane above, glass pane, empty map, glass pane in the middle, iron nugget, Nero Alloy ingot, iron nugget below.
- Pinned charts: use a Chart on a printed Wall Map to pin its ground to the whole array (the chart is not used up).
  Everyone who looks at that wall then sees the pinned ground there, on top of what they may already see; it never
  reaches anyone's own explored map, minimap or world map. Only the chart's chunks inside the wall's printed area are
  pinned, at most 64 regions of 32 x 32 chunks per array, and the wall keeps no record of who pinned what. Pinning
  needs the `charts` policy and permission to build at the wall; a chart of another world is refused. Sneak-use the
  wall with an empty hand to take every pinned chart off it.
- Survey Office for NeroColonies (1.0.0 or later): a colony building in three levels (7 x 7, 9 x 9, 11 x 11) with a
  Cartography Desk, a Wall Map array on its chart wall (one panel, then two, then three by two) and, at level III, a
  Planet Globe. Data only: NeroMaps does not need NeroColonies, and NeroColonies places the blocks empty.
- Link module schema 2 for the NeroLink companion app: new `lines`, `ranges`, `alerts`, `system`, `fields`, `ink` and
  `history` sections, each scoped to the paired player, cut exactly as in game (fog of war, own readings, consent) and
  locked by the matching policy key; an `ink_visible` action; and player-scoped `ink`, `alerts` and `fields` events with
  no names or coordinates. Ink sheets can be offered with `share_offer` (`INK_SHEET`). The schema 1 sections are
  unchanged. The app screens that use the new sections come in a separate NeroLink app release.
- `/neromaps gallery` and `/neromaps gallery clear` (operators in creative): a labelled showroom of every NeroMaps block
  and item beside you, which writes nothing to the player store.
- The Neroland frame, the new default minimap border: a 4 px hull bezel (starsteel lip, dark body, void groove) with a
  plasma conduit in its groove, a pulse running clockwise round it every 6 seconds, a gold north prism and starsteel
  E, S and W ticks that turn with a rotating map, four docking clamps whose lights breathe in turn, and a soft glow
  outside it. It draws itself in clockwise when the minimap appears. It reacts to the map's state: amber with a
  Lifeline warning, red with a faster pulse past the point of no return, void purple indoors on a floor plan, a short
  white ripple when an alert or ping arrives, and the clamp nearest an alert off the map holds that alert's colour.
  State changes fade over 0.3 seconds; nothing flashes faster than 3 times a second, and with **Map animations** off
  (or **Reduce motion** on) the frame stands still. Round and square maps, every size, rotating or not.
- The world map and the Star Chart wear the same frame: a bezel round the view with corner clamps, a conduit pulse
  along the top edge and a "NEROMAPS" title plate with the dimension or chart name. The world map's side panels get the
  frame's edge and header lines. No control moves.
- Settings **Frame glow** and **Frame reactions** (both on) on the **Style** tab, beside **Border**, which moved there
  from the Minimap tab. Both are part of map presets. The settings preview shows the border as you pick it.

### Changed

- The old Nero border is now called **Classic**. A settings file whose border was still the one an untouched built-in
  preset (Compact, Explorer or Builder) set moves to the Neroland frame; a border picked by hand is kept. The Compact,
  Explorer and Builder presets now use the Neroland frame. High contrast still draws its plain white rule.
- Requires Neroland Core 1.27.0. The NeoForge (1.21.1, 26.1.2, 26.2, 26.3), Forge 26.3 and Fabric API (1.20.1,
  1.21.1, 1.21.11, 26.1.2, 26.2, 26.3) pins follow Core's.
- Network protocol 2. A NeroMaps 1.0 client announces itself after the server's hello; older clients keep getting the
  protocol-1 payloads (without lines, cards, fields, ranges, the chart or alerts). On Forge before 1.20.5 and NeoForge
  1.20.2 and 1.20.3, whose channels number messages by position, the channel version is now 2, so client and server
  need matching NeroMaps versions there.
- The 1.0 serverbound payloads (desk chart mark, ink edits, additions and prints, time-lapse, fields, the system chart,
  cards, pings and wall tiles) are refused from a client that has not announced protocol 2.
- Map buttons wear the Neroland style on the world map, the Star Chart, the settings screen, the ink, waypoint and
  signpost screens and the Cartography Desk: a dark plate with a starsteel edge; teal when on, with a bar on the left;
  amber when a click needs confirming; lighter under the pointer, with a white outline when focused; flat and dim when
  disabled. Text that cannot be clicked (the page number, the waypoint count) is drawn as plain text, and text fields
  and sliders sit on a plate. The world-map toggles read **Map** and **Mini** when off.
- The minimap's default size is 128 GUI pixels (was 96), as is the Explorer preset's. A size already saved is kept.
- Map ink: the eraser removes everything it is dragged over; a right click removes an item whatever ink tool is
  active; the Ink panel has **Undo**, **Clear sheet** and **Delete sheet**, and clearing or deleting a sheet asks for
  a second click within three seconds (the button turns amber and reads **Confirm?**). Every removal still goes
  through the server's existing ink edits, with no new message.

### Fixed

- Player records loaded without an explored map no longer share one empty map in memory, so exploring could not
  spill into another such record before the next save.
- Map textures made for different screens and blocks no longer share names, so one could not replace another in the
  texture manager.
- World map layout: the toolbar and the "NEROMAPS" title share a dark top bar and the map starts below it; the side
  panel fits inside the screen with a margin, its plate is drawn under its controls (they no longer look disabled),
  and the Layers, Waypoints, Ink and Alerts buttons form the panel's tab strip with the open one lit. On toggles, the
  picked field, the ink tool and the sheet in use are lit in the Neroland core colour. Long layer names end in an
  ellipsis and show in full on hover; panel hints show inside the panel. The cursor readout sits on a plate inside the
  frame.
- Settings screen: the tab column is as wide as its labels (two tabs are now **Lines & Alerts** and **Instruments**),
  help notes wrap to the controls column, and the minimap's readouts start below the whole frame (glow and docking
  clamps included), on the HUD and in the live preview.
- The minimap no longer blinks squares of fog over terrain it had drawn: a slot keeps its terrain until a newer tile
  arrives, changing the cave slice keeps the tiles of the area on show, and a slot is redrawn when any of its four
  neighbours changes (the fog edge reads all four).
- The world map no longer turns black after deleting an ink sheet (or after any screen opened from it closes) while
  another dimension is on show: the view reopens the dimension it showed. An ink item with too few points is skipped
  instead of drawn.

## [0.4.3] - 2026-12-03

### Changed

- Build: the Gradle scripts use neroland-gradle 0.2.0. Maven Central dependencies are fetched through Google's
  mirror first, so release builds stall less often when Maven Central is slow (`-Pneroland.centralMirror=false`
  turns the mirror off).
- The GitHub wiki copy of each page now opens with a link to the same page on nerolandmc.net (wiki publish workflow only; the mod is unchanged).

## [0.4.2] - 2026-12-03

### Fixed

- The minimap's biome, dimension, facing and light readouts now switch to the new language as soon as the client
  language changes, instead of keeping the old language until the player re-entered the world (#2).

## [0.4.1] - 2026-12-02

### Changed

- Build: the Gradle scripts now use the shared Neroland convention plugins (`za.co.neroland.*` from
  [neroland-gradle](https://github.com/Neroland/neroland-gradle)), so they hold only what NeroMaps does differently.
  The jars are unchanged.
- Build: every Gradle script is now Kotlin DSL (`settings.gradle.kts`, `stonecutter.gradle.kts` and each loader's
  `build.gradle.kts`). The conversion is one to one: the jars, their contents and the build tasks are unchanged. The
  inert root `build.gradle` is now an inert `build.gradle.kts`, kept so Dependabot finds the Gradle project.

## [0.4.0] - 2026-11-27

### Added

- Minecraft 1.21.3, 26.1 and 26.1.1 on Fabric, Forge and NeoForge, and 1.20.2 and 1.20.3 on NeoForge (20.2.93 and
  20.3.8-beta), with Neroland Core 1.25.0 or newer.

### Changed

- The map colours for every Nero ore now sit under their Neroland Core ids (`nerolandcore:`), since the ores moved to
  Core 1.25.0. Requires Neroland Core 1.25.0 or newer.
- The in-game time readout under the minimap is now on by default, and part of the default Explorer preset.
- Settings files from earlier versions that still use the untouched default look (preset Explorer) get the
  minimap and the time readout switched on once. Settings you changed by hand are kept as they are.

### Fixed

- Map colours now match the blocks in game. Each block's colour is read on the client from the texture it is
  actually drawn with (the top face of its model, through your resource packs), so modded blocks and resource
  packs show their real colours instead of an approximate map colour. Grass, leaves and water use the colours your
  client gives each biome, modded and planet biomes included; constant tints such as spruce and birch leaves are
  kept; cut-out and see-through pixels are left out. Water is drawn as its texture tinted by the biome, as in game.
  The colours are worked out once per block and cached, and tiles already on the map redraw with them. A
  `map_colours` file in a resource pack still overrides single blocks.
- Your own player marker is always drawn: on the minimap it always sits on top of every marker (it can no longer
  be pushed out by a full marker list) and also shows on the fallback minimap some 1.21.6 to 1.21.11 setups use; on
  the world map it is drawn last, over every layer, waypoint and line, shows while the map's tiles are still
  loading, and stays pinned to the edge of the screen, pointing your way, when you pan away from yourself.

## [0.3.1]

### Added

- Minecraft 1.20 through 1.20.4 on Fabric and Forge, and 1.20.4 on NeoForge.
- Minecraft 1.20.5 on NeoForge 20.5.21-beta, with Neroland Core 1.24.0 or newer.

## [0.3.0] - 2026-11-26

### Added

- Minecraft 1.20.5 on Fabric and 1.20.6 on Fabric, Forge and NeoForge.

### Changed

- Requires Neroland Core 1.23.0 or newer.

## [0.2.0] - 2026-11-22

### Added

- A summary of your NeroMaps record is now part of Neroland Core's `/neroland data exportme` (Core 1.20.1):
  waypoints, death points, explored chunks per dimension, sharing settings and shares by scope. It never names
  another player and leaves out the explored-map bitsets; `/neromaps export` still gives the complete record.

### Fixed

- Crash reports no longer go silent when another mod starts Sentry. NeroMaps now reports through its own
  isolated Sentry client instead of the shared global one, with the same opt-out, filtering and scrubbing.

### Changed

- Requires Neroland Core 1.20.1 or newer.

## [0.1.1] - 2026-11-26

### Added

- Player-scope progression gates for trophy and quest packs: `neromaps:explored/1000`, `neromaps:explored/10000`
  and `neromaps:explored/50000` open when that many chunks are revealed in a player's fog of war (counted from the
  explored map they already have, so earlier exploration counts on their next move), and
  `neromaps:first_shared_waypoint` opens for the sharer when a waypoint share is accepted, in game or in the app.
  Only the player UUID reaches Core's progression store.

## [0.1.0] - 2026-11-21

### Changed

- Transitioning to stable versions: the alpha/beta label is dropped from the version number, so this release is **0.1.0** (previously 0.1.0-beta.3). Nothing else changes with the version label.

## [0.1.0-beta.3]

A fix release for NeoForge. Requirements are unchanged from 0.1.0-beta.2.

### Fixed

- NeoForge: no longer crashes on the first client tick with `UnsupportedOperationException`. The map colour
  table now registers with the resource reload during startup instead of after it, so it also follows
  resource pack changes again.

## [0.1.0-beta.2]

A fix release for the minimap HUD and the world map. Requirements are unchanged from 0.1.0-beta.1.

### Changed

- Minimap readouts are drawn as a panel matching the frame: edged, centred, with the coordinates as labelled
  `X` / `Y` / `Z` values and the other lines in the quieter text colour. High contrast stays plain black and white.

### Fixed

- Waypoint beams and distance labels no longer jump as you turn or move: they are projected from the camera the world
  was drawn with that frame (interpolated position and rotation, live field of view) and placed at sub-pixel positions,
  instead of from the player's last-tick values rounded to a whole GUI pixel.
- World map on Minecraft 26.3: left-drag pans again and right-click places a waypoint again. 26.3 renumbered the mouse
  buttons, so a left click was being read as a right click (opening the new-waypoint screen) and nothing panned.
- Settings screen: the live preview well now holds the readouts too, so the "Live preview" caption no longer overlaps
  them, and the north tab sits inside the well.
- Waypoints (beams, labels, map markers) no longer go missing after joining a world: the server's hello and
  waypoint list could be handled just before the client noticed the new connection, and were then wiped as "the old
  server's" state until the next sync.
- World map no longer flickers when zoomed out: a level-of-detail tile whose area changed was dropped from memory at
  once and left a hole until it was rebuilt, on every chunk scan near you. The tile on screen now stays until its
  replacement is ready, and replacements are rebuilt in the background a few times a second at most.
- World map: tiles of another dimension (the Map button) are now installed as they load.
- World map toolbar no longer overlaps at high GUI scales or in small windows: buttons size to their labels and wrap
  onto extra rows, and the side panels start below however many rows the toolbar took.

## [0.1.0-beta.1]

The first feature release. **Requires Neroland Core 1.19.0 or newer** (the map layer API); Core 1.19.0 must be
released before this version can be installed. Built for Minecraft 1.21.1, 1.21.4, 1.21.5, 1.21.8, 1.21.10, 1.21.11,
26.1.2, 26.2 and 26.3 on Fabric, NeoForge and Forge.

### Changed

- Neroland Core requirement raised from 1.17.6 to **1.19.0** (accepts any Core from 1.19.0 below 2.0).

### Added

- Compliance:
  - `/neromaps export`: everything NeroMaps holds about you (your record, shares others gave you, offers you made)
    is sent to your own game, which saves it as JSON under `neromaps/exports/` only when you click **Save** on the chat
    line that announces it (an export the server sends unasked writes nothing; the ten newest files are kept).
    Nothing is written on the server; once a minute.
  - Erasure now also resyncs the erased player if online (empty waypoints, shares and positions), ends in-flight tile
    answers and layer state for everyone who shared with them, forgets their link and rate state, and tells the app
    (a new record id), all in the same tick. Core's `ErasureConformance` passes; retention runs through the same eraser
    from Core's sweep.
  - Each player record carries a random record id (no identity) that changes when the record is erased.
  - Tests: Core's erasure conformance, a two-player export, a simulated world folder scanned for a session position
    and an erased player's identity before, during and after a session, a source log sweep and a runtime INFO+ log
    capture, and telemetry checks.
- NeroLink link module `neromaps`, schema 1: sections `dimensions`, `tiles`, `palette`, `waypoints`,
  `layers`, `position`, `shares`; actions `waypoint_add`, `waypoint_edit`, `waypoint_delete`, `share_offer`,
  `share_accept`, `share_decline`, `share_revoke` (20 a minute, offline-safe, no teleport or world change); events
  `waypoints`, `shares`, `deaths` and coarse `tiles`, with push copy (no names or coordinates) only for share requests
  and death points.
  - Tiles: a cursor/want-mask protocol over 8 x 8-tile blocks, fog-checked on every read (a hidden tile answers
    exactly like a missing one), partly visible tiles masked, pages capped at 256 KiB, 8 MiB per player per minute.
    The server thread only assembles pre-encoded base64 strings that the capture worker prepares.
  - Fog masks are now built region by region (55 times faster than per chunk), so the link can serve LOD 0-4.
  - Just after a server start, the tile index and the palette answer a pending shape with `retryMs` instead of an
    error while the on-disk tile etags are learned and the colour table is built: the index lists each visible tile it
    has not learned yet with the placeholder etag `"pending"` (never `null`, so a client keeps what it holds), and the
    palette answers `{"v":"","pending":true,"retryMs":...}`.
  - Tests for the `layers` section: each requester gets only their own entries, a stranger gets nothing, nearby-only
    layers follow the requester's server-side position and never the requested bounds, and an answer holds at most
    1 024 items and stays inside one 256 KiB page.

- Client map engine:
  - Tile format and codec (schema 1) with round-trip, fuzz and size tests. A corrupt or unknown-schema tile is
    dropped and recaptured without a log line per tile.
  - Off-thread chunk scans from immutable snapshots, triggered by chunk loads and coalesced block changes, through
    a bounded queue.
  - Region textures updated a 16 x 16 patch at a time, with at most one upload batch per frame.
  - A disk cache for each server, world and dimension, with a size cap and least-recently-used eviction. It holds
    terrain only.
- Block and biome colour tables built by `tools/build_colour_table.py` from vanilla and Nero block textures. They
  ship in `assets/` and `data/` and can be overridden by resource packs. Blocks missing from the table fall back to
  the vanilla map colour.
- Minimap, on by default:
  - Square or round, in any corner or at a free position inside a safe-area margin. The default is top-right,
    below the status effects.
  - Size, zoom, opacity, three border styles, and north-locked or rotating.
  - Day / Night, Biome, Height-shaded, Flat and High-contrast styles, plus grid and chunk-border overlays.
  - Readouts for coordinates, facing, biome, dimension, time and light, each toggled separately.
- World map screen (M): pan, zoom with level-of-detail tiles, dimension switcher, follow-me and distance measure.
- Cave mode, a client-only slice that is never written to disk, gated by the `caveMode` server policy (default
  allowed). Roofed dimensions get a scan that skips the ceiling.
- Key mappings: M (world map), Y (toggle minimap), = / - (zoom), U (new waypoint here, or at the spyglass target),
  plus three unbound actions (toggle waypoint beams, cycle preset, open settings).
- `/neromaps perf`: an overlay showing frame cost, queue depth, texture memory and NeroMaps allocations. Also
  `/neromaps perf reset` and `/neromaps perf dump`. On servers without NeroMaps the client-only form is
  `/neromaps-client perf` (a client root named `neromaps` would block the server's subcommands on Fabric).
- Subtitle, block and item names for the art set.
- Waypoints, stored on the server in the one player store (`neromaps:players`, schema 1, read through Neroland
  Core's corrupt-file recovery): create, edit and delete, sets per dimension, a per-player limit (default 256), the
  last three death points (players can turn them off), temporary waypoints kept in client memory only, beams and
  distance labels drawn on the HUD, and a waypoint editor (key U, or right-click the world map).
- One name filter and 32-character limit for waypoint names, also used for atlas labels and signpost labels (24
  characters), with a server deny list (`nameDenyList`).
- Spyglass marking: press U while looking through a spyglass to drop a waypoint where you look.
- Waypoint Compass: locks onto your waypoints and death points in the current dimension, using vanilla's lodestone
  needle. Crafted from a compass, an empty map and redstone.
- Server policy in `config/neromaps.properties` (cave mode, radar categories, players on radar, waypoint teleport,
  death waypoints, waypoint limit, public map, explore radius, server capture, debug overlays), sent to clients in
  a hello payload at login, on dimension change and after `/neromaps reload`, with lock explanations.
- NeroMaps' own payload channel `neromaps:main`: every serverbound payload is validated against the sender and
  rate-limited per player; codec round-trip and hostile-input tests.
- Server commands: `/neromaps waypoint add|list|remove`, `share`, `unshare`, `privacy`, `policy` and `reload`
  (operators), and `perf` (the client overlay, plus server counters for operators).
- Server terrain capture: dirty marks from block changes and newly explored chunks; snapshots of already-loaded
  chunks only, within `captureBudgetMicros` per tick (a quarter while the server is behind, none below
  `captureMinTps`) and only while something needs server tiles; one worker scans, encodes, rebuilds the LOD 1-4
  pyramid and writes tiles atomically under `<world>/data/neromaps/tiles/` with a disk cap, eviction and
  corrupt-tile recovery.
- Fog of war: each player's explored chunks (one bit per chunk) gate every server terrain read; a public-map
  policy with a notice on join.
- Consent-only sharing of a waypoint, an explored map or a live position with a named player: offer, accept,
  decline and revoke by a server-issued request id. Live positions are relayed at most once a second, memory only,
  never while the sharer sneaks, is invisible or spectates; revocation ends everything at once. Shared terrain is
  masked to the sharer's exploration and kept in client memory only.
- Map layers from other mods through Neroland Core's map API: bounded per-player queries (on a schedule and on
  change hints), delta sync, a Layers panel on the world map with world-map and minimap toggles per layer, and icons
  resolved from `assets/neromaps/map/map_icons.json` with a generic fallback.

- Survival cartography:
  - Atlas (blank and filled): records your own explored map of the current dimension, nearest regions first; using a
    filled atlas merges its coverage into the reader's map; sneak-use re-records. Page Packs (+16 regions each) and
    a Binding Ring (allows up to eight packs) fit with the atlas in the other hand. An atlas holds coverage only,
    never an identity.
  - Cartography Desk: copy, merge and label atlases, print a Wall Map of an atlas's area (paper), or make a Signpost
    (a sign). The desk holds nothing; its slots return to you when you close it.
  - Wall Map: panels join into arrays up to 8 x 8 with connected frames; a printed panel brings its area (32, 64 or
    128 blocks per panel). Each viewer sees only their own explored part of the area.
  - Map Table: a flat map of its surroundings in its glass top (32, 64 or 128 blocks across; use to change).
  - Signpost: a public waypoint with a label, symbol and colour; anyone within 128 blocks sees it on their map
    (layer `neromaps:signposts`). Sneak-use adds a plate (up to three).
  - Trail Marker: a stake that shows as a dot on the map of anyone within 64 blocks (layer
    `neromaps:trail_markers`); use to change its colour.
  - Recipes with recipe-book unlocks, loot tables, `minecraft:mineable/pickaxe` and `neroland:highlight/*` tags, and
    creative tab entries (the tab icon is now the atlas).
  - A NeroQuests chapter, "Charting the World" (seven quests), shipped as inert data.
- Settings screen: tabs for the minimap, style, readouts, waypoints, presets and accessibility, a live
  preview that is the real minimap, a tooltip on every control, and locked controls that say which server policy
  locked them. Open it with its key (unbound by default) or from the world map.
- Presets: Compact, Explorer (the default look), Builder, Cinematic and Off, plus your own (saved in
  `config/neromaps-presets.json`); the cycle-preset key switches them in play; export and import a preset as JSON
  text through the clipboard (only display settings; every value is checked and clamped).
- The art set's minimap frames: the square bezel as a nine-slice, the round bezel and its turning tick ring for 64, 96,
  128 and 160, minimal and high-contrast variants and the north tab. A missing texture falls back to the drawn
  frame.
- Fog edge: a two-step ordered dither and a rim on the explored side of the fog boundary (white edge in high
  contrast).
- World map: a search field in the waypoint list, a Go button that centres on a waypoint, click a waypoint marker to
  edit it, and a Settings button.
- Accessibility: two colour-blind-safe marker palettes (Okabe-Ito, the default, and Tol bright), named colours in
  every colour picker, a keyline and solid-plate option, reduce motion, and a night-darkening switch. The waypoint
  colour picker uses the seven marker colours of the art direction (the dark blue is gone; old waypoints keep it).
- NeroEvents war zones now carry a side badge (a glyph, not only a colour) on the world map.
- `/neromaps unshare` accepts an offline counterparty's handle with or without its leading `#` (a command word cannot
  start with one).
- Map layers of NeroMaps' own: `neromaps:signposts` (within 128 blocks) and `neromaps:trail_markers` (within 64).
- Sibling layers that ship with this release, each in its own mod's next version (all need Core 1.19.0): Nerospace
  2.2.1 (stations, launch pads, nearby pads, rockets, terraforming, star-chart badges), NeroPower 0.3.2-beta.1 (power,
  nearby power, scorch zones), NeroLogistics 0.7.4-beta.1 (drone ports, train stations), NeroColonies 0.8.1-beta.1
  (colony border, buildings, outposts), NeroFactions 0.7.1-beta.1 (outposts within 48 blocks, with a standing badge),
  NeroEconomy 0.5.2-beta.1 (your shops), NeroSecurity 0.7.1-beta.1 (installations, devices, fields), NeroEvents
  0.9.1-beta.1 (events, war zones, storm badges), NeroRuins 0.5.2-beta.1 (discovered ruins), NeroCreatures
  0.5.1-beta.1 (your creatures), NeroCompanion 0.7.1-beta.1 (companions, home Bays). The wiki's Layers page lists what
  each shows and to whom.
- The companion app's maps module (2D map, 3D terrain view, waypoints, shares, map data) ships in the NeroLink app;
  tile traffic uses the NeroLink bridge's bulk budget, which ships in the NeroLink release after 1.2.2.
- Wiki: Getting Started, Minimap, World Map, Customising, Waypoints, Sharing and Privacy, Atlases and the Desk, Wall
  Maps and Signposts, Layers, Server Policy, Performance, Adding a Layer, Commands, Config, Link Module and The 3D Map.

### Security

- Fog of war holds for change signals, not only for terrain: everything a viewer can read about a partly visible tile
  (its etag, the index `changed` bits, the cursor, the pending mask, the in-game tile answer and the `tiles` events)
  is derived from the masked bytes that viewer receives, so building or block activity in a chunk outside their fog
  changes nothing they can observe. Rescans that leave a chunk's pixels as they were no longer rewrite the tile.
- The in-game tile path has a per-player byte budget (8 MiB a minute), at most 64 tiles in flight per player, a cap on
  tile jobs on the capture worker so capture always keeps room, and a lower request rate (4 a second).
- Tile and store requests are only served for dimensions the server has, and for tiles inside the world border.
- A share sender may have at most three offers waiting on one player and can no longer push other players' offers out
  of a full inbox; a map share from the app must name `*` or one of the server's dimensions.
- `/neromaps share revoke` with nothing to revoke no longer resyncs either player.
- Signposts can only be edited by players who may build at that spot (not spectators or adventure mode, and spawn
  protection and protection mods apply).

### Cut

- **Survey Kit** (first in the cut order): not registered. Its art and lang name stay in the resources, unused.
- **Entity radar**: not built. The `radar*` policy keys are reserved and do nothing yet; no mob, item or player is ever
  drawn unless a player shares their live position.
- Map Table holographic relief: the table ships the flat map in its glass top.
- The wall-map area picker screen: the printed area is the atlas's explored extent, centred, at the span chosen on
  the desk's Print tab.
- The atlas reading view (the folio screen): an atlas is used, merged and copied, not browsed.
- The Radar and Sharing tabs of the settings screen: sharing lives in the world map's waypoint panel and the
  `/neromaps share` commands; layers are toggled in the world map's Layers panel.
- Layers left out for privacy or accuracy: NeroLogistics storage networks, drive bays and rocket flights (no owner is
  recorded, so any list would map every base); Nerospace meteor sites and cargo routes; NeroCreatures altars;
  NeroAgriculture farms; other players' NeroEconomy shops by proximity (a shop has an owner).

### Seams and deferrals

- Waypoint beams are drawn on the HUD from a projection of the player's view, not as textured beams in the world.
- `waypointTeleport` is a policy key only; no teleport command ships.
- Link module: the waypoint `minimap` flag is not stored (always `true`); `position` answers need the requester online
  too; shares carry no `since`; death points are ids `d0`-`d2` and can be deleted but not edited; a tile larger than
  one page is never offered (real terrain never is); layers are never `locked` (there is no per-layer policy yet).
- The first tile request for a dimension after a server start reads every stored tile's 16-byte header once, on the
  capture worker.
- Offers can be made to online players only. Offline counterparts are shown as `#` plus eight hex digits.
- The shared-map read path, wall maps, map tables and the desk preview serve tiles of level of detail 0-2; the
  per-viewer masked-tile cache is not built (masks are rebuilt per request).
- Server tile eviction is least-recently-read across all levels of detail (not level 0 first).
- The server policy also travels in NeroMaps' hello payload, which can arrive up to a second after joining.
- Trail markers change colour by use, not with dye; their in-world cap glow is not tinted per colour yet (the map
  dot is).
- The Waypoint Compass needle does not turn on 1.21.1 (no item model definitions before 1.21.4); it shows a static
  frame there.
- Map textures use `DynamicTexture` on every line; their CPU copy counts against the texture budget.
- Biome colours come from the biome nearest the surface of each 4 x 4 column. World-map hillshade at a chunk edge
  refreshes when that chunk changes (the minimap also follows its neighbours).
- NeroEvents war-zone sides reuse the hostile / friendly / neutral badge glyphs; side-specific art comes later.
- The 3D view in the app is a surface height map: no overhangs, interiors or caves.
- The NeroQuests chapter is validated by NeroMaps' own copy of NeroQuests' sibling-pack checks until NeroQuests lists
  NeroMaps among its sibling packs.

### Handovers (work for other mods)

- **Nerotech**: pollution readings are stored without a dimension, so a pollution layer could draw a reading in the
  wrong world. Record the dimension with each reading, then add the layer.
- **NeroFactions**: a persistent "discovered outposts" layer needs `OutpostVisits` to store where each visit happened.
- **NeroEconomy**: an opt-in "list my shop on maps" flag per shop, then a public `listed_shops` layer.
- **NeroRuins**: an expedition-target layer needs a read-only accessor for the Surveyor's Compass reading (direction
  and range band only), drawn as a fixed-distance chevron, never a pin.
- **NeroCreatures**: a discovered lairs and habitats layer needs a per-player record of discovered sites (new location
  data, with erasure, export and retention).
- **NeroQuests**: add `neromaps` to the sibling packs its pack test validates.

## [0.0.1-alpha.1]

### Added

- Project scaffold: one entry point per loader (Fabric, NeoForge, Forge) across 27 builds (Minecraft 1.21.1,
  1.21.4, 1.21.5, 1.21.8, 1.21.10, 1.21.11, 26.1.2, 26.2 and 26.3).
- Hard dependency on Neroland Core 1.17.6 (accepts any Core from 1.17.6 below 2.0).
- The NeroMaps creative tab (empty for now).
- `config/neromaps.properties` with the `telemetryEnabled` opt-out.
- Anonymous, opt-out crash reporting, inert in this build (no reporting project is configured yet).
- Player-data erasure registration with Neroland Core (no player data is stored yet).

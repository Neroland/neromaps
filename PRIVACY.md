# NeroMaps privacy notice

NeroMaps follows the Neroland family's privacy rules (POPIA and GDPR): store as little as possible, keep it no
longer than needed, and let every player export, erase and opt out.

## Location

Where a player is, has been or has built is personal data, and NeroMaps treats it as the most sensitive thing it
touches. A player's position is never written to disk: no trails, no position history, no last-seen location.
Nobody sees another player's position, explored map or bases without that player's consent or the server
operator's stated policy.

## What NeroMaps stores about players

NeroMaps has **one** player store, `neromaps:players`, saved in the world's `data` folder (`neromaps_players.dat`) and
read through Neroland Core's corrupt-file recovery. For each player it holds only:

- **Waypoints** the player made: name (at most 32 characters, filtered), colour, icon, set, dimension, position, and
  whether its beam and distance label show. You add, edit and delete them yourself; at most 256 per player by
  default (`waypointLimit`).
- **Death points**: where you last died, the last three only, newest first. Turn them off with
  `/neromaps privacy deathpoints false` (this also deletes the stored ones). Operators can turn them off for
  everyone (`deathWaypoints`).
- **Your explored map** (fog of war): which 16 x 16-block chunks you have been near, as one bit per chunk, grouped
  in 32 x 32-chunk regions. It has no times and no order, so it is not a trail. At most `maxExploredRegions`
  (default 4096) regions per dimension are recorded.
- **Where you measured a field** (NeroMaps 1.0): some mods offer a map field you only see where you took a reading
  yourself (radiation from a Geiger counter, for instance). For each such field, NeroMaps records which chunks your
  reading covered, as the same one-bit-per-chunk regions as the explored map: no reading, no value, no time, no order.
  At most 16 fields per player and 1024 regions per field and dimension. It is recorded only while the `fields`
  policy is on, and it is part of your record, so export, erasure and retention below cover it. A Survey Kit reading
  records the same thing, for the chunks around you. With the `fieldsPublic` policy on, the server shows such fields
  everywhere you have explored instead; that stores nothing new.
- **Map ink** (NeroMaps 1.0): the sheets you draw on the world map, each with a name (filtered like a waypoint name),
  a dimension, a colour, whether it shows, and its lines, areas and notes (block coordinates, a colour, a width and,
  for a note, up to 32 filtered characters). At most 16 sheets, 256 items and 4096 points per sheet. Ink has no times
  and no order beyond how you drew it, and it is never written from your position: only what you draw is kept. You
  make, rename, clear and delete sheets yourself; with the `mapInk` policy off the server neither takes nor sends ink.
- **Consent lists**: the shares you gave (what, and to whom, by their UUID) and the share requests waiting for you
  (who offered what, a random request id and the day it was made). Requests expire after 7 days.
- **Two privacy toggles**: death points on or off, and whether you accept share requests at all.
- **A record id**: a random number made when your record is created. It identifies nothing; it only changes when your
  record is erased, which tells the companion app to delete what it cached from this server.

It stores **no names**, no chat, no timestamps beyond a request's day, and **never your position**.

Temporary waypoints stay in your client's memory and are gone when you log out. They never reach the server.

The world also gets `neromaps_world.dat`, a random id for the save (so your client keeps separate map caches for
separate worlds on one server). It identifies the world, not anyone.

### Never stored: ranges, the system chart, alerts, pings and marker cards

Your travel ranges, your system chart, located alerts (a stalled duct, a hot reactor) and marker cards are worked
out from the other mods each time and passed to your game only. The server keeps the last ranges it sent you, in
memory, with the server tick it went out on, until you log out or change dimension, and keeps each marker's card pointer beside the marker it last sent you, in memory. An
alert raised while you are offline is dropped, never queued. None of it is written to disk or logged. A marker card
shows what that mod's companion-app section already shows you, asked as you; an action on a card runs only if the card
offers it, and the mod still checks that you may do it.

The Star Chart is drawn from that system chart and the field values a map shows are drawn from what the server
sends; your game keeps both in memory only and writes neither to disk.

Alerts, pings and cards are transient and per viewer. Your game holds your alerts in memory only (at most 64, each for
its own lifetime of 5 seconds to 10 minutes) and forgets them when they expire, when you leave the server or when the
server turns the policy off. A card's answer and the result of a card action live only on the open card.

**Pings.** A ping you send (the Ping key, or a middle click on the world map) carries the spot you marked and your name
to the players who share live positions with you **both ways**, checked when you send it, and to nobody else. It
shows for 30 seconds and is limited to your own dimension, 512 blocks from you, three showing at once and one every
2 seconds. The server keeps only the expiry times of your showing pings and a running ping number, in memory, and
forgets them when you leave, when your data is erased and when the server stops. No ping is written to disk, logged or
put in telemetry. Operators can turn pings off for everyone (`pings`).

**Spawn points.** The maps mark the world spawn and your own respawn point (your bed or respawn anchor). The server
reads both from the game's own spawn data and sends your respawn point to you alone, when it changes. NeroMaps stores
nothing for this: the respawn point is the one the game already keeps for you, and it is never logged, put in telemetry
or sent to anyone else. Your game holds both in memory only and forgets them when you leave the server.

### Server terrain tiles

When something needs server-side terrain (shared maps, wall maps, map tables, the NeroLink app, and time-lapse while a
player is online), the server copies the surface of chunks that are **already loaded** into tiles under
`<world>/data/neromaps/tiles/`. For time-lapse it also queues the loaded chunks around players once per server session;
that queue is a set of chunk numbers in memory with no player attached, and it is gone when the server stops. Tiles hold
terrain only (heights, surface blocks, biomes, water depth): no entities, no block contents, no sign text, no
player. They are not player data, are capped at `serverTileDiskMb` (default 2 GB, least recently read go first) and
can be deleted at any time; they are recaptured as needed. The server never loads or generates a chunk to map it.

### Time-lapse history

With the `timelapse` policy on, the server keeps dated snapshots of those terrain tiles under
`<world>/data/neromaps/history/`, so the world map can show how the land looked on an earlier day. A snapshot is
world data, not a `SavedData` and not player-keyed: it holds the same terrain as a live tile and a date (the UTC day
it was kept), with no player, no owner and nothing about who changed the land. It is capped at
`timelapseMaxMegabytes` (default 256 MB; the oldest days go first) and an operator can delete all of it with
`/neromaps timelapse clear`. A player sees history only inside their fog of war as it is today, cut exactly like the
live map, so a past day never shows a place they have not explored. Players' clients keep at most 64 history tiles in
memory while the world map is open and never write them to disk.

### Atlases, charts, wall maps, map tables, planet globes, signposts and trail markers

These are items and blocks, and **none of them holds an identity**: no UUID, no player name, no owner, no time.

- An **atlas** holds the explored-chunk bits of one dimension, copied from the map of whoever recorded it (nearest
  regions first, up to its capacity), plus its upgrades and an optional label (filtered like a waypoint name). Using
  it merges that coverage into the reader's own explored map. Handing someone an atlas is sharing that coverage with
  them, the way handing over a paper map would be.
- A **chart** holds a dimension, which chunks of one 32 x 32-chunk square it covers, and at most one mark (a
  position and its name). A chart drawn at the Cartography Desk covers only chunks **its drawer explored themselves**
  (never ground shared with them, merged from an atlas or shown by a public map), and its mark can only be one of the
  drawer's own waypoints, with its name; the drawer is told on the desk that whoever reads the chart gets that ground.
  It holds no UUID, no name of who drew or read it and no time. A **chart fragment** is one numbered piece of a chart
  that another mod put in its loot (a set id, its number and the chart); its mark is always a translated label, never
  player text. Reading a chart writes only to the reader's own record, data that export, erasure and retention already
  cover: its covered chunks are added to their explored map and its mark becomes one of their waypoints (within their
  waypoint limit). Nothing records that a chart was read. Operators can turn charts off (`charts`).
- A **wall map** (printed at the Cartography Desk) and a **map table** store an area and a dimension only. They draw
  server terrain through the same fog-of-war check as the world map, **for each viewer separately**: everyone sees
  only the parts of the area they have explored themselves (or everything, on a public-map server). A wall map can
  never show you terrain you could not already see, except the ground of charts pinned to it (next point). A wall
  map array counts as demand for server terrain while it is loaded.
- **Charts pinned to a wall map** (using a chart on a printed wall map) add the chart's chunks inside the wall's
  printed area to a pool stored in the wall's panels: one dimension and the chunk bits, at most 64 regions of 32 x 32
  chunks. The pool has **no owner, no list or count of who pinned what and no time**. The wall draws pooled chunks to
  **every** viewer, on top of what each may already see; that is what pinning is for, and the chart's tooltip and the
  message on pinning say so. The pool never reaches anyone's explored map, minimap, world map or the NeroLink app.
  It is world data, like the print, so it **stays when the person who pinned a chart erases their data** (there is
  nothing of theirs in it to find); anyone allowed to build there can clear it (sneak-use with an empty hand), and a
  print of another dimension drops it. Pinning needs the `charts` policy.
- A **planet globe** stores a dimension id only (nothing when it shows the dimension it stands in). It draws each
  viewer's own fog-checked terrain, like a wall map. Turning it to another dimension checks, on the server, that the
  user has explored a chunk there; nothing about who turned it is stored or logged.
- A **signpost** stores its label, symbol and colour and whether it shows on maps. When shown, anyone within 128
  blocks sees it and its label on their map. Nothing records who wrote it.
- **Ink printed on a wall map** is a copy of the lines, areas and notes of one sheet that fall on the wall's area,
  with no sheet name, no id and no author. Anyone who can see the wall map sees it. It is world data, like the print,
  so it **stays when the person who printed it erases their data**; anyone allowed to build there can clear it from
  the wall map's ink screen, or print over it.
- A **trail marker** stores only its colour. Anyone within 64 blocks sees it as a dot on their map.

### Floor plans

The minimap's floor plans and the world map's floor selector are worked out on your own computer from the layer areas
your game already received; the floor you are on is never stored, logged or sent anywhere.

### Map milestones

NeroMaps records four one-off milestones as player-scope Neroland Core progression gates, so other mods (such as
trophies) can recognise them: `neromaps:explored/1000`, `/10000` and `/50000` (that many chunks revealed in your
own fog of war, counted from the explored bits above; no new counter is kept) and
`neromaps:first_shared_waypoint` (someone accepted a waypoint you offered). Only your UUID is stored, in Core's
progression store, which Core's erasure removes. No coordinate, dimension, waypoint name or other player is part of
a gate.

### Your client's map cache

Your client keeps the terrain it has drawn under `neromaps/cache/` in your game folder, one folder per server
(named by a hash of the server address, never the address itself), world and dimension. It holds terrain only, is
capped at `cacheMb` in `config/neromaps-client.properties` (default 256 MB, least recently used goes first), and
deleting the folder clears it. Cave-mode slices and terrain shared with you by other players are kept in memory
only and never written there.

## Sharing, consent and revocation

Nobody sees your waypoints, your explored map or your position unless you share them with that **named** player
and they accept:

- `/neromaps share waypoint <player> <id>`, `/neromaps share map <player> [here]` or
  `/neromaps share position <player>` sends an offer. The other player accepts or declines it
  (`/neromaps share accept|decline <request>`, or the buttons in chat and on the world map's Waypoints panel).
  Only the person the offer was made to can accept it.
- `/neromaps share ink <player> <id>` (or **Offer** on a sheet's screen) offers a read-only view of one of your map
  ink sheets the same way. They see it, labelled with your name while you are online, only after they accept, and
  they see later changes to it. Deleting the sheet ends every share of it. They can hide it on their own maps without
  you being told.
- There is no "share with everyone" for live position.
- Either side can end a share at any time with `/neromaps unshare <player> [waypoints|map|position|ink]`. It ends at
  once: the grant is deleted, the other player's view of your position stops, and terrain they saw through your
  share is dropped from their client.
- Your live position is sent at most once a second, only to players you share it with, only while you are both
  online, and never while you are sneaking, invisible or in spectator mode. It is held in server memory only.
- `/neromaps privacy requests false` stops all share requests reaching you.

## Public map

An operator can set `publicMap=true`. Then every player can see all terrain the server has captured, including
where others have built. Waypoints, death points and positions stay private. While it is on, every player is told
when they join.

## Export, erasure and retention

- **Erasure.** NeroMaps is registered with Neroland Core's erasure hook. `/neroland data eraseme`, an operator's
  erase, or Core's inactivity sweep deletes your whole NeroMaps record (map ink included) **and** removes you from
  every other player's consent lists in the same step, ends any live sharing with you at once, and refreshes the store's
  backup so the erased data cannot come back from it.
- **Retention.** Inactive players are erased by Core's scheduled sweep when the server sets `dataRetentionDays`.
  Pending share requests expire after 7 days on their own.
- **Export.** `/neromaps export` sends everything NeroMaps holds about you to your own game. Your game writes nothing
  until you click **Save** on the chat line that announces it, then saves it as JSON under `neromaps/exports/` in your
  game folder (the ten newest exports are kept there; older ones are deleted). Nothing is written on the server. It
  holds your whole record, the shares other players gave you (what, and the sharer's UUID), and the offers you made that
  are still waiting (to whom, what, which day). It holds nothing from anyone else's record: not their waypoints, map,
  position or settings. Once a minute. The file stays on your machine until you delete it, and it contains the UUIDs
  of the players you share with, so treat it like any other personal file before passing it on.
- **Core's combined export.** `/neroland data exportme` (Neroland Core) also includes a summary of your NeroMaps
  record: your waypoints and death points, how many chunks you have explored in each dimension (and, per measured
  field, how many chunks you measured), each ink sheet's name, dimension and how many items and points it holds,
  your sharing settings, and the shares you gave or received by scope only. It never names another player (no UUIDs)
  and does not include the explored-map bitsets or ink points; `/neromaps export` remains the complete copy. Nothing is written or logged.
- **Not erased, because nothing in them is yours:** prints, ink copies and pinned-chart pools on wall maps, and the
  dimension a planet globe shows. They are world data with no identity in them.

## The NeroLink companion app

If the server runs the NeroLink bridge, your paired phone can read NeroMaps through it. Everything it reads is scoped
to **you**, read live, and never copied by the bridge:

- **Terrain tiles** only inside your own fog of war, plus maps others shared with you, or everything on a public-map
  server. A tile you may not see is answered exactly like a tile that does not exist. Partly visible tiles are cut
  down to the chunks you may see before they leave the server.
- **Your waypoints and death points**, your shares and pending requests (with the other player's name while they are
  online, otherwise a short `#` handle), and the layers the map mods show you in game, as you.
- **Positions**: yours while you are online, and the positions of players who share their live position with you,
  only while both of you are online and they are not sneaking, invisible or spectating. Never stored, never cached by
  the app.
- **From NeroMaps 1.0 (link schema 2)**, each only while the matching server policy is on: **your map ink** and the
  ink sheets others shared with you (under the same short-lived key and sharer label the game shows); **your travel
  ranges** while you are online; the **system chart** and **flow lines** the map mods show you, as you; **field
  values** cut to your fog of war and, for measured-only fields, to the chunks you measured yourself; and
  **time-lapse tiles** cut to your fog of war today. Located alerts and pings are not kept by the server, so the app
  sees none of them, only the number of your own pings still showing and a hint that an alert was raised or cleared
  on your map (the mod's id, nothing else). The bridge keeps a short per-player query budget and the list of who read
  fields recently (to tell them when the field list changes) in memory only; both go on erasure and server stop.
- From the app you can add, edit and delete your waypoints, accept, decline, offer and end shares (including offering
  one of your own ink sheets), and show or hide one of your own ink sheets, at most 20 changes a minute. It cannot
  teleport, ping, draw ink or change the world.
- **Notifications** (off until you turn on the `neromaps` category in the app): "Map share request" and "Death point
  marked", with no names and no coordinates. The app then reads the details over its own connection.
- **The app's map cache** holds terrain tiles and the colour table on your phone, capped (150 MB by default) with a
  "clear map data" button. Live positions and nearby-only layers are never cached. Unpairing, the bridge refusing the
  token, or an erasure of your NeroMaps record (the record id changes) wipes it.

## Crash reports (telemetry)

NeroMaps can send anonymous crash reports about its own errors to Sentry (EU servers):

- It is on by default and you can turn it off: set `telemetryEnabled=false` in `config/neromaps.properties`
  (takes effect on restart). This setting is yours; a server cannot change it.
- A report holds the stack trace, the NeroMaps, Minecraft, loader, operating system and Java versions, and the ids
  and versions of your other installed mods.
- It never holds your IP address, username, UUID, position, world data, chat or waypoint names. File paths are
  scrubbed of your account name. Only errors from NeroMaps code are sent, at most ten per session.
- NeroMaps reports through its own Sentry client, never a shared one, so another mod's crash reporter cannot receive
  or silence NeroMaps' reports.

## Contact

Questions or requests: <info@neroland.co.za>, or open an issue at <https://github.com/Neroland/neromaps/issues>.

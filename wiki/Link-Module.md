# Link Module

NeroMaps registers the `neromaps` module (schema 2) with Neroland Core's link API. The NeroLink bridge serves it to
paired companion apps. **Every answer is scoped to the player the device is paired to**: the app sees what that
player sees in game, and nothing more. The app's map screens are described on [The 3D Map](The-3D-Map).

Schema 2 (NeroMaps 1.0) adds the `lines`, `ranges`, `alerts`, `system`, `fields`, `ink` and `history` sections, the
`ink_visible` action and the `ink`, `alerts` and `fields` events. The companion-app screens that use them ship in a
separate NeroLink app release; until then the app keeps using the schema 1 sections, which are unchanged.

## Sections

All are `GET /neromaps/<section>`; with no parameters each answers a small valid document.

| Section | Parameters | What it returns |
|---------|------------|-----------------|
| `dimensions` | none | Dimensions with anything you may see, the bounding box of what you may see (in 8 x 8-tile blocks), the server's map policy, and an opaque record id that changes when your record is erased |
| `tiles` | `dim`, `lod` (0-4), `bx`, `bz`, and `since=<cursor>` or `want=<mask>` | An index of the block's 64 tiles (etag or null, a changed mask, a new cursor), or a page of the wanted tiles, at most 256 KiB, with `next` for those that did not fit and `pending` for those still being prepared |
| `palette` | `v` (the etag you hold) | The block and biome colour table, or `{"same":true}` |
| `waypoints` | none | Your waypoints and death points |
| `layers` | `dim`, `x0`, `z0`, `x1`, `z1` | Markers and areas from the map layers, exactly as the map mods show them to you in game; nearby-only layers only while you are online and near. At most 1 024 items |
| `position` | none | Yours while online; players who share their live position with you while both of you are online |
| `shares` | none | Shares you gave, shares you received, requests waiting for you. Ink sheet grants carry the sheet name as `label`; an incoming one also carries the sheet's `key` (as in the `ink` section) |
| `lines` | `dim`, `x0`, `z0`, `x1`, `z1` | Flow lines from the map layers, as the map mods show them to you in game (see below). At most 512 lines and 240 KiB |
| `ranges` | none | Your travel ranges, only while you are online (ranges are live) |
| `alerts` | none | What the server holds for you: no alerts (see below) and the count of your own pings still showing |
| `system` | none | The system chart as you see it in game: bodies and links |
| `fields` | none, or `field`, `dim`, `x0`, `z0`, `x1`, `z1` | The field catalogue, or one field's chunk values cut to your fog of war and, for measured-only fields, to your own readings |
| `ink` | none, `sheet=s<n>` or `key=<key>` | Your ink sheets and the sheets shared with you; one sheet with its items |
| `history` | `dim`, or `dim`, `lod`, `bx`, `bz`, `day`, `want` | The time-lapse snapshot days, or a page of one block's tiles as they were that day |

Every schema 2 section is scoped to you and follows the in-game rules:

- **Policy.** When the server's policy turns a feature off (`fields`, `ranges`, `systemChart`, `mapInk`,
  `timelapse`; `alerts` when both `locatedAlerts` and `pings` are off), its section answers `"locked": true` with its arrays empty. `lines` has no policy
  switch: it follows the layer mods' own scoping. The `dimensions` policy object lists every switch.
- **Queries.** `lines`, `ranges`, `system` and a `fields` cell query ask the map mods; each player may make 4 at once
  and then one every 250 ms. A spent budget answers `retryMs` and nothing else. Missing or out-of-range parameters
  answer `"needParams": true` and never reach a map mod.

### Section shapes

Each answer carries `v` (the schema, 2) and `asOf` (server time in milliseconds). Colours are `#RRGGBB`; labels are already translated to the server's language.

- `lines`: `{dim, lines:[{layer, id, points:[[x,z],...], directed, flow, colour, label}], truncated}`. `flow` is
  `FLOWING`, `IDLE` or `STALLED`; `colour` is `null` for the layer's default.
- `ranges`: `{online, ranges:[{id, dim, reach, warn, icon, colour, label, safe:[[x,z]]}]}`. Offline, `online` is
  `false` and the list is empty.
- `alerts`: `{held:false, alertsLocked, pingsLocked, alerts:[], activePings}`. NeroMaps and Neroland Core keep no
  located alert and no ping for anyone: an alert goes straight to an online player's map and a ping straight to its
  recipients. So the list is always empty and says so with `held:false`; the `alerts` event tells the app when an
  alert is raised or cleared on your map.
- `system`: `{bodies:[{id, dim, parent, orbit, size, kind, icon, label, visited}], links:[{id, from, to, flow,
  directed, label, colour}]}`. `dim` and `parent` may be `null`; `kind` is `STAR`, `PLANET`, `MOON`, `STATION` or
  `OTHER`.
- `fields` (catalogue): `{fieldsPublic, fields:[{id, name, unit, min, max, ramp, measuredOnly}]}`. `ramp` is `HEAT`,
  `TOXIC`, `RADIATION`, `RESOURCE` or `GROWTH`.
- `fields` (cells): `{field, dim, failed, cells:[[chunkX, chunkZ, value],...], truncated}`. A chunk outside your fog
  of war is left out; for a measured-only field so is any chunk you have not measured, unless the server's
  `fieldsPublic` policy is on. While the field's mod is over its time budget the answer is empty with `retryMs`.
- `ink` (index): `{own:[{id:"s<n>", name, dim, colour, items, visible}], shared:[{key, label, name, dim, colour,
  items}]}`. `key` is the same opaque key the game client gets (it changes on every server start) and `label` the
  sharer's name, as in game.
- `ink` (one sheet): `{sheet:{..., itemList:[{kind, colour, width, points, text}]}}`, or `{sheet:null}` for a sheet
  that does not exist or is not yours or shared with you (all answered the same). `kind` is `STROKE`, `ZONE` or
  `NOTE`; only notes carry `text`.
- `history` (days): `{dim, days:[epochDay,...]}`, or `{pending:true, retryMs}` while the days are being read. Empty
  when the server does not capture terrain.
- `history` (page): `{dim, day, tiles:{"<i>":{e, b}}, pending, next, retryMs}`, exactly like a `tiles` page. Each
  tile is cut to your fog of war **today**; a tile you cannot see today, or one with nothing captured that day, is
  left out. History pages share the 8 MiB a minute tile budget.

A tile outside your fog of war is answered exactly like a tile the server never mapped: `null` in the index, left out
of a page, nothing queued. Partly visible tiles are cut down to the chunks you may see, and their etag differs from
the full tile's.

### Just after a server start

For a few seconds after a start the server learns which tiles it has on disk and builds the colour table. During that
time it never answers with an error:

- A `tiles` index answers with an empty `cursor`, `retryMs`, a `pending` mask, and the placeholder etag `"pending"`
  for each visible tile it has not learned yet (hidden tiles are still `null`). The placeholder is never a real etag,
  so a client fetches those tiles (they come back as `pending` in the page until they are ready) and keeps everything
  it already holds.
- `palette` answers `{"v":"","pending":true,"retryMs":...}`. Keep the table you hold and ask again later.

## Actions

`POST /actions/neromaps/<action>`: `waypoint_add`, `waypoint_edit`, `waypoint_delete`, `share_offer`,
`share_accept`, `share_decline`, `share_revoke`, `ink_visible`. They follow the in-game rules (name filter, waypoint limit, consent),
work while you are offline, and are limited to 20 a minute (offers to 10). Refusals come back as `VALIDATION` with a
short reason such as `rate`, `limit`, `bad_name`, `not_found`, `locked` or `unknown_request`. There is no teleport,
no world change, no ping and no ink drawing over the link.

- `share_offer` with `"scope":"INK_SHEET"` and `"sheetId":"s<n>"` offers one of your own ink sheets. A sheet you do
  not have is refused `not_found`; with map ink off, `locked`. Revoke an ink share with `share_revoke` like any other.
- `ink_visible` with `"sheet":"s<n>"` and `"visible":true|false` shows or hides one of your own sheets on your map.

Notes for 0.1.0: the waypoint `minimap` flag is not stored (it always reads `true`); death points can be deleted but
not edited; offers go to online players only; shares carry no start time.

## Events and notifications

Topics `neromaps.waypoints`, `neromaps.shares`, `neromaps.deaths` and `neromaps.tiles` (changed blocks you can see, at
most every 30 seconds while you use the map). Schema 2 adds `neromaps.ink` (your sheets or the sheets shared with you
changed; empty payload), `neromaps.alerts` (`{"event":"raised"|"cleared","module":<mod id>}`) and `neromaps.fields`
(your readings changed, or the field catalogue changed while you were reading fields; empty payload). Every event goes
to one player only. Payloads hold no names or coordinates. Share requests and new death
points can raise a push notification in the `neromaps` category, which is off until you turn it on in the app.

## Budgets

The server never compresses or encodes on its main thread for the app: tiles are prepared by NeroMaps' capture worker
and served from memory. Tile reads use the bridge's separate bulk budget (`bulkSnapshotRoutes`, from the NeroLink
release after 1.2.2), and NeroMaps caps each player at 8 MiB of tiles a minute. A response never exceeds 256 KiB, far
below the relay's 1 MiB frame limit.

## Privacy

What reaches the app is listed in the mod's `PRIVACY.md`. When a player is erased, their record id changes and the
app wipes the map data it cached for that server; unpairing a device wipes it too.

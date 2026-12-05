# Adding a Layer

Any mod can put its things on NeroMaps' minimap, world map and companion-app map **by depending only on Neroland
Core**. Core 1.19.0 added a small map API in `za.co.neroland.nerolandcore.map`: you declare layers and answer queries;
NeroMaps (or any other map) asks. Core renders nothing, stores nothing and never calls your provider on its own. With
no map mod installed, registering costs one map entry. Your mod never depends on NeroMaps, and NeroMaps never
depends on your mod.

## 1. Pin Core

Pin `nerolandcore_version=1.19.0` or later and floor your loader range at the same version (`[1.19.0,2.0)` on
NeoForge and Forge, `>=1.19.0 <2.0.0` in `fabric.mod.json`).

## 2. Declare layers and implement the provider

In common code:

```java
public final class MyMapLayers implements MapLayerProvider {
    static final Identifier BASES = Identifier.fromNamespaceAndPath("mymod", "bases");
    static final Identifier PADS = Identifier.fromNamespaceAndPath("mymod", "pads_nearby");

    @Override public String modId() { return "mymod"; }

    @Override public List<MapLayerInfo> layers() {
        return List.of(
                MapLayerInfo.of(BASES, "map.layer.mymod.bases",
                        Identifier.fromNamespaceAndPath("mymod", "base"), MapScope.OWNER),
                MapLayerInfo.proximityBuilt(PADS, "map.layer.mymod.pads_nearby",
                        Identifier.fromNamespaceAndPath("mymod", "pad")));   // 64 blocks, minimap off
    }

    @Override public void query(MapViewer viewer, ResourceKey<Level> dim, MapBounds bounds, MapLayerSink sink) {
        for (Base b : store().basesOwnedBy(viewer.id(), dim)) {            // owner-scoped: the whole rule
            if (sink.isFull(BASES)) break;
            sink.marker(MapMarker.builder("base." + b.number(), BASES, dim, b.pos())
                    .label(MapLabel.literal(b.name())).build());          // the viewer's own base name
        }
        for (Pad p : store().unownedPads(dim)) {                         // no owner field at all
            if (viewer.within(dim, p.x(), p.z(), MapLayerInfo.BUILT_PROXIMITY)) {
                sink.marker(MapMarker.builder("pad." + p.number(), PADS, dim, p.pos()).build());
            }
        }
    }
}
```

The pieces:

| Type | What it is |
|---|---|
| `MapLayerInfo` | A layer: id (namespace = your mod id), title lang key, icon id, one `MapScope`, default visibility on the world map and minimap, a per-query cap |
| `MapScope` | `OWNER`, `MEMBERS`, `DISCOVERED`, `PROXIMITY` or `PUBLIC` |
| `MapMarker` | A point: id, layer, dimension, position, optional icon, label, colour and up to four detail lines |
| `MapArea` | A `Rect`, `Circle`, `Polygon` (up to 64 vertices) or `Chunks` set (up to 1 024 chunks) with a fill, border and label |
| `MapLabel` | A lang key with arguments, or a short literal |
| `MapViewer` | Who is asking: their UUID, and (only while online) their dimension and server-side position; `within(...)` is the one proximity test |
| `MapLayerSink` | Where you write; it refuses items outside the bounds, of another dimension or layer, past the cap |
| `MapDimensionBadge` | A positionless badge for a whole dimension (for example "visited" or "storm"), from `dimensionBadges(viewer)`; up to 8 |

## 3. Register once

During common init: `MapLayerRegistry.register(new MyMapLayers());`. Wrap it in a `try`/`catch` so a problem never
stops your mod from loading.

## 4. Hint when something changes

`MapEvents.fire(BASES, dim, MapBounds.around(pos, 16));` when something is added, removed or changed, or
`MapEvents.fireFor(playerId, ...)` when only one player's view changed (for example they left a member list). Do not
fire for things that merely move: the map refreshes on its own schedule.

## 5. Prove the scoping

Core ships a test fixture in its main source set. Run it from your tests:

```java
MapLayerConformance.create(new MyMapLayers())
        .viewers(MapViewer.forTest(owner, null, overworld, new BlockPos(0, 64, 0)),
                 MapViewer.forTest(stranger, null, overworld, new BlockPos(4, 64, 0)))
        .dimensions(overworld, someDimensionYouKnowNothingAbout)
        .bounds(MapBounds.around(0, 0, 512))
        .farBounds(MapBounds.around(20_000, 20_000, 256))
        .forbiddenText("ThirdPlayerName").forbiddenIds(thirdPlayer)   // seed a third player's base
        .expectEntitledSees(MyMapLayers.BASES, 1)
        .expectEntitledSees(MyMapLayers.PADS, 1)
        .verify();
```

It checks that a second viewer receives nothing of the first's, that caps hold, that a dimension you know nothing
about returns nothing, and that panning the bounds far away never widens a proximity layer.

## The rule

Return only what **that viewer** may see:

- Where your mod records an owner UUID or a member list, that is the whole rule: only the viewer's own entries, or
  entries they are listed on.
- Proximity (`viewer.within(...)`, from the viewer's own **server-side** position, never from the requested bounds)
  is only for things with **no owner at all**: 64 blocks for player-built things, 128 for world hazards, nothing while
  the viewer is offline.
- World features (ruins, lairs, outposts) only once **that viewer** has discovered them.
- One scope per layer: split a layer that would mix owned and unowned things.
- Never a server-wide roster. Never `getNearestPlayer` or any nearest-player lookup. No other player's name, UUID or
  online state in any id, label, detail or colour.
- A direction-only target (one your own tool shows only as a compass point and a range band) is drawn at a fixed 96
  blocks from the viewer along the centre of that direction's sector, never at the true position.

## Cost

`query` runs on the server thread, at most once per viewer per refresh. Read in-memory state only: never load or
generate a chunk, never touch disk, never block. Stop as soon as `sink.isFull(layer)`. Exceptions are caught and that
provider is skipped for the query; NeroMaps also skips a provider that takes longer than 2 ms for its next 10
refreshes.

## Limits

At most 16 layers per provider. Per query each layer holds at most its cap (default 128, hard cap 512) and 8 192 chunks
or 2 048 polygon vertices across its areas; an area spans at most 16 384 blocks per axis. Programmer errors (bad ids,
keys, vertex or chunk counts) throw `IllegalArgumentException`; data-derived values (label length, extra details,
circle radius) are clamped.

## More from Core 1.27.0

Core 1.27.0 adds more to the same API. Each piece is optional, uses the same viewer rule as layers, and NeroMaps asks
for it only from clients of NeroMaps 1.0 or later and only while the matching [server policy](Server-Policy) key is
on.

| Piece | What you provide | What NeroMaps does with it |
|---|---|---|
| `MapLine` | A line of 2 to 64 points in a layer, written with `sink.line(...)`: directed or not, with a `MapFlow` (flowing, idle, stalled) | Sends it with the layer's other items, and draws it on both maps ([Flow Lines](Flow-Lines)). `argb` 0 takes the layer's colour |
| Height band | `area.withHeight(minY, maxY)` on any `MapArea` | Sends the band with the area |
| `MapCard` | `MapMarker.builder(...).card(MapCard.of(moduleId, section).withParam(...).withAction(...))`: one section of your NeroLink module for the thing under the marker, and up to 4 of its actions | Keeps the card on the server. When the player selects the marker, it asks your snapshot provider **as that player** and shows the JSON (up to 16 KiB) as rows on the world map ([Marker Cards](Marker-Cards)). The section must be one your module declares; an action runs only if both the card and your module declare it, through your action handler, which must still check ownership itself. Its `ok` or `error` result goes back to the card (`markerCards`) |
| Fields (`fields()` + `queryField`) | A `MapFieldInfo` (id, title and unit lang keys, range, colour ramp) and per-chunk values for the bounds asked (at most 1024 blocks a side; NeroMaps asks for 512-block squares) | Shows only chunks the player may see (their fog of war, everything on a public map) as a heat map, one cell a chunk, coloured on your `Ramp` from `min` to `max`, with a legend ([Instrument Maps](Instrument-Maps)) (`fields`) |
| Measured-only field | `withMeasuredOnly(true)`, and `MapEvents.fireMeasured(player, field, dim, chunkX, chunkZ, radius)` when **that player** takes a reading | Records which chunks the player measured (chunks only, no value, no time; at most 16 fields per player) and shows only those, even on a public map, unless the server turns `fieldsPublic` on. NeroMaps' own Survey Kit measures every measured-only field around its user too, so your field works without an instrument of your own |
| `ranges(viewer)` | Up to 4 `MapRange`s for the viewer's own reach (oxygen, battery, fuel), with safe points they may already see | Asks four times a second for each online player with NeroMaps 1.0 and sends them when they start or end, or at most once a second when they change; never stored (`ranges`). Draws the smallest as the [Lifeline](Lifeline): a ring at half `reachBlocks` (there and back), amber at `warnBlocks`, red when the nearest safe point is further than `reachBlocks` |
| `system(viewer)` | A `MapSystem` of bodies (worlds, the viewer's own stations) and links | Answers the player's chart request, merged with other mods' charts; never stored (`systemChart`). Drawn as the [Star Chart](Star-Chart): `parent` and `orbit` place a body on a ring, `size` and `kind` its disc (a station is a diamond), `visited` whether it can be entered, `dimension` where clicking it goes; links are dashed by their `MapFlow`. A body has no colour or card of its own: NeroMaps colours it by kind |
| `MapAlerts.raise(player, alert)` | A located alert for the owner or a member of the thing, with a lifetime of 5 to 600 seconds | Passes it to that player's map while they are online; an alert for an offline player is dropped, never queued. Drawn as a ring by severity with an edge pin, a minimap mark and an Alerts panel entry ([Located Alerts](Located-Alerts)). Raise the same id again to replace it; clear it when the problem is fixed (`locatedAlerts`) |

A field query, a range query and a chart query count against the same 2 ms budget as your layer query: a slow
provider is skipped for all of them for its next 10 refreshes. Never put a player's name or UUID in a card parameter,
a label or an id.

## Chart fragments

Your mod can hide a [chart](Charts) in its loot as a set of **chart fragments** (`neromaps:chart_fragment`) that players
join at the Cartography Desk: a treasure map to a vault, a survey of a crash site. There is no Java API and no
dependency: a fragment is an item with one data component, `neromaps:chart_fragment`, that you set from a loot table.
Without NeroMaps installed the loot entry simply does not exist, so use it in an optional loot table or a conditional
entry.

```json
{
  "function": "minecraft:set_components",
  "components": {
    "neromaps:chart_fragment": {
      "set": "neroruins:sunken_vault", "index": 2, "count": 3,
      "chart": {
        "dim": "minecraft:overworld", "ox": -16, "oz": -16, "cover": [7],
        "mark": { "x": -100, "y": 64, "z": -90, "label_key": "neroruins.chart.vault" }
      }
    }
  }
}
```

On Minecraft before 1.20.5 there are no components: put the same compound under the item NBT key
`neromaps:chart_fragment` with `minecraft:set_nbt` (in SNBT, write `cover` as a long array, `[L; 7L]`).

The fragment:

| Field | Required | Rule |
|---|---|---|
| `set` | yes | Your set id, `namespace:path` in lower case (`[a-z0-9_.-]+:[a-z0-9_./-]+`), at most 64 characters. Every piece of one chart uses the same id |
| `count` | yes | How many pieces the set has, 2 to 9 |
| `index` | yes | This piece's number, 1 to `count` |
| `chart` | yes | The whole chart the set makes (below), the same on every piece. Its mark must use `label_key` |

The chart (`neromaps:chart` on a chart item has the same shape):

| Field | Required | Rule |
|---|---|---|
| `dim` | yes | The dimension id, `namespace:path` as above, at most 64 characters |
| `ox`, `oz` | yes | The north-west chunk of the 32 x 32-chunk square, each from -1 875 000 to 1 875 000 |
| `cover` | no | Which chunks of the square the chart covers, as up to 16 longs: bit `dz * 32 + dx` (bit 0 of the first long is the north-west chunk, `dx` grows east, `dz` south). Longs past 16 are cut off; fewer, or none, cover nothing there |
| `mark` | no | One marked place: `x` and `z` (blocks, inside the square), optional `y` (-2048 to 4096), and exactly one of `label_key` (a translation key from your own `en_us.json`: `[a-z0-9_.-]`, at most 128 characters, with a dot that is not the first character) or `label_text` (player text, filtered like waypoint names and cut to 32 characters; charts drawn at the desk use it, fragments may not) |

In JSON, `cover` values above 2^53 lose precision: write such words as negative numbers or use SNBT. A value off the
contract never breaks a world: the item loads, shows as **Unreadable chart** (or **Unreadable fragment**) and does
nothing. An unreadable item is saved as an empty compound.

What happens next: the desk joins the pieces once every index from 1 to `count` of one `set` with an identical `chart`
is in its grid (all pieces are used; spare copies are fine). Reading the chart adds its covered chunks to the reader's
explored map and its mark to their waypoints (a `label_key` is named in the server's language, from your `en_us.json`;
where the server has no translation for it, from the key's last part with `_` as spaces). Never put a player's name or UUID in a set id or a label.

## Icons and names

Name an icon id; NeroMaps draws it from its shared icon atlas and falls back to `neromaps:generic`, so your mod ships
no map art. Put the layer title and any label keys in your own `en_us.json`. The companion app receives the names
resolved in the server's language.

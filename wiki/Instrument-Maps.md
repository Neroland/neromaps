# Instrument Maps

Some Nero mods measure things that spread over the land: pollution, radiation, ore richness, how well crops grow.
NeroMaps calls each of these a **field** and can lay one over the world map, and over the minimap, as a heat map.

Fields need a server running NeroMaps 1.0 or later with Neroland Core 1.27.0, a mod that offers at least one field, and
the server's `fields` policy on (see [Server Policy](Server-Policy)). Without them the Fields section does not show.

## Picking a field

Open the world map's **Layers** panel. At the top, the **Fields** section lists every field the server offers, each
with its unit, and **None**. Pick one: only one field is shown at a time. Your pick is kept in your own settings and
comes back the next time you open the map on that server.

The field is drawn as one translucent cell per chunk, in the colours of the field's ramp (for example blue to red for
heat, green to magenta for radiation), from the field's minimum to its maximum. Chunks without a reading stay clear.

## The legend

While a field is picked, a legend in the bottom-left corner shows:

- the field's name and unit;
- the ramp as a bar, with the minimum and maximum it runs between;
- the value under your cursor, written out, so the reading never depends on colour alone. It says **Loading...**
  while that part of the map has not arrived yet, **No reading here** where the field has no value, and **Not
  measured here** for a measured-only field you have not surveyed there.

Zoomed far out, the legend asks you to zoom in: the map asks for at most 64 squares of 32 by 32 chunks at a time.

## Measured-only fields

Some fields show only where **you** took a reading, for example radiation from a mod's Geiger counter. NeroMaps
records which chunks your readings covered (chunks only: no value and no time, at most 16 fields) and shows the field
there and nowhere else, even on a public-map server. A server can turn on `fieldsPublic` to show such fields wherever
your fog of war allows, without measuring first.

## The Survey Kit

The Survey Kit measures every measured-only field the server offers at once. **Use** it (right-click) to survey your
chunk and the eight chunks around it, in the dimension you are in; a message says how many fields it read, or that
there is nothing to measure here. It can be used once every two seconds. The kit holds no data of its own: no owner,
no reading, no time. It only reveals map data and never unlocks anything else.

| Item | Recipe |
|---|---|
| Survey Kit | An amethyst shard in the top centre; copper ingot, compass, copper ingot in the middle; stick, redstone, stick below |

The recipe unlocks in the recipe book when you pick up an amethyst shard.

## On the minimap

Turn on **Field on minimap** on the settings screen's **Instruments & Floors** tab to show the picked field on the
minimap too, under lines, ink and markers. Only whole chunks inside the minimap are drawn (at most 256, nearest
first). It is off by default.

## Settings

Both are on the settings screen's **Instruments & Floors** tab.

| Setting | Default | What it does |
|---|---|---|
| **Field opacity** (`fieldOpacity`) | 60 % | How strongly the heat map covers the terrain, on both maps |
| **Field on minimap** (`fieldOnMinimap`) | off | The picked field on the minimap too. Locked, with the reason, when the server's `fields` policy is off |

## Privacy

Field values are asked for while the map is open and kept in your game's memory only; they are never written to your
map cache. The server sends only chunks you may see. For measured-only fields the server stores which chunks you
measured, inside your own player record: `/neromaps export` includes it, and Neroland Core's `/neroland data eraseme`
removes it. See [Sharing and Privacy](Sharing-and-Privacy).

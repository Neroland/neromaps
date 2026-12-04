# Flow Lines

Some Nero mods put **lines** in their map layers: a duct between two machines, a beamed power link, a cargo route.
NeroMaps draws them on the world map and the minimap, and shows at a glance whether something is moving along them.

Lines come through the same layers as markers, so the same rules apply: a mod shows you only what you may see (your
own things, things you belong to, or public ones), and a line disappears when its layer is switched off. See
[Layers](Layers) for what each mod shows. Lines need a server running NeroMaps 1.0 or later with Neroland Core 1.27.0.

## What the line tells you

| State | How it is drawn |
|---|---|
| Flowing | Dashes moving from the line's start to its end, in the line's colour |
| Idle | A solid line, dimmed |
| Stalled | Still dashes blended towards amber, pulsing slowly |

A flowing line and a stalled line are both dashed, but only a flowing line moves, and a stalled one is amber: the
state never depends on colour alone. Hover a line on the world map to see its name (or its layer's name when the line
has none).

## Colours

A line is drawn in the colour its mod gives it. A line without one takes its layer's colour: a fixed colour picked
from the layer's id, so the same layer looks the same every time, run through your marker palette (both palettes are
colour-blind safe, see [Customising](Customising)).

## Where lines show

- **World map**: every line of the layers switched on for the world map, clipped to the screen. At most 4096 line
  pieces are drawn, the lines nearest the middle of the view first.
- **Minimap**: every line of the layers switched on for the minimap, clipped to the minimap's shape and drawn under
  your ink, the Lifeline and the markers. At most 512 pieces, nearest to you first. Switch them all off with
  **Lines on minimap**.

## Settings

On the settings screen's **Lines, Lifeline & Alerts** tab:

| Setting | Key | Default | What it does |
|---|---|---|---|
| Lines on minimap | `showLinesOnMinimap` | on | Draw layer lines on the minimap too (each layer's own minimap switch still applies) |
| Map animations | `animateLines` | on | Moving dashes on flowing lines, and the slow pulses of stalled lines and the [Lifeline](Lifeline). Off draws everything still |

**Reduce motion** (on the accessibility settings) also stops every map animation, whatever **Map animations** says.

## Privacy

Lines are part of a layer: they are sent only to players allowed to see that layer's items, and they hold points and a
name, never a player. NeroMaps keeps them in memory while you play and never writes them to disk.

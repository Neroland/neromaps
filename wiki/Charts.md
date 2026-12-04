# Charts

A chart is a small map you can hand to someone: a square of up to 32 x 32 chunks of one dimension, and at most one
marked place. Read it and its ground joins your own map; its mark becomes one of your waypoints. Charts are made at the
[Cartography Desk](Atlases-and-the-Desk), and other mods can hide **chart fragments** in their loot for players to put
together.

## Reading a chart

**Use** a chart to read it:

- every chunk it covers is added to your explored map of its dimension (you see that ground on every map, the
  companion app included);
- its mark, if it has one, becomes a waypoint in your list, named after the mark. If your waypoint list is full the
  mark is skipped and the ground is still added;
- the chart is **not used up**. Read it as often as you like: reading it again adds nothing new and never adds the
  same waypoint twice.

A message above the hotbar says how many new chunks you got and whether the mark was added. You can read a chart once
every 2 seconds. A chart of another dimension can be read anywhere; its ground goes to that dimension's map.

The tooltip shows how many chunks the chart covers, the name of its mark (or "Marks no place") and its dimension. It
never shows coordinates.

If a chart's data is damaged or comes from a newer version, it shows as **Unreadable chart** and does nothing. A chart
of a dimension this world does not have says so and does nothing.

## Pinning a chart to a wall

Use a chart on a printed [Wall Map](Wall-Maps-and-Signposts#pinned-charts) to pin its ground to that wall for
**everyone** who looks at it. The chart is not used up, and the ground does not join anyone's own map. Sneak-use the
wall with an empty hand to take the pinned charts off again.

## Drawing a chart

On the Cartography Desk's **Chart** tab, put in **paper** to draw a chart of the 32 x 32 chunks around you. The chart
holds only the ground **you** explored yourself: never ground shared with you, merged from an atlas or shown by a public
map. Anyone who reads it gets that ground, so draw it only if you mean to give it away.

The **Mark** button cycles through your own waypoints inside that square (and **No mark**); the one you pick goes on the
chart with its name. One paper makes one chart.

## Chart fragments

Some mods put **chart fragments** in their loot: pieces of one chart, numbered "Piece 2 of 4". Put every piece of one
set into the 3 x 3 grid on the desk's **Join** tab to get the chart. All pieces are used. The tab says which pieces
are still missing, or that the pieces belong to different charts. Extra copies of a piece do no harm. Fragments
themselves cannot be read.

## What a chart holds

A dimension, a square of chunks, and at most one mark (a position and its name). It never holds who drew it, who read
it, or when. A chart holds no picture of the terrain: the ground you get is drawn from the land as it is now.

## Server policy

The `charts` policy (on by default) turns reading and drawing charts on or off. With it off, a chart says "Charts are
turned off on this server." and the desk's Chart tab is locked; chart items stay as they are. See
[Server Policy](Server-Policy).

## For mod makers

How to put a fragment set in your loot is on [Adding a Layer](Adding-a-Layer#chart-fragments).

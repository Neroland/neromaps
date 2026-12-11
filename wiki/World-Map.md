# World Map

Press **M** to open the full-screen world map. It shows everything you may see on the current server and world, in
the same colours and style as the minimap.

## Moving around

- **Pan**: drag with the left mouse button.
- **Zoom**: the mouse wheel, from 1/16 to 8 pixels per block. The block under the cursor stays where it is. Far out,
  the map uses lower-detail tiles, built in the background the first time you need them. On a server with a system
  chart, scrolling out once more past the widest zoom opens the [Star Chart](Star-Chart) (a hint says so).
- **Follow me**: keeps the map centred on you. Dragging turns it off.
- **Dimension**: switches to any other dimension you have mapped on this server.
- **Measure**: click two points to see the distance between them in blocks.
- **Star Chart**: opens the [Star Chart](Star-Chart), when the server has one (locked, with the reason, when its
  policy is off).
- The coordinates under the cursor are shown in the bottom-left corner.

## Waypoints

- **Right-click** anywhere to make a waypoint there. **Click** a waypoint marker to edit it.
- The **Waypoints** panel lists your waypoints and death points, with a search field (typing never closes the map)
  and a **Go** button that centres the map on one. Pending share requests for you are listed there too.

See [Waypoints](Waypoints).

## Ink

The **Ink** panel lets you draw lines, areas and notes on sheets of your own. See [Map Ink](Map-Ink).

## Time-lapse

On a server that keeps time-lapse history, a slider at the bottom of the map goes back through the days on
which the land was recorded; its right end is **Now**. Before any earlier day is recorded, the same place reads
"Time-lapse: no earlier days recorded yet". See [Time-Lapse](Time-Lapse).

## Layers

The **Layers** panel lists the map layers of the Nero mods on this server, and only those: a mod that is not
installed leaves no empty entry. Each layer has two switches, one for the world map and one for the minimap. Your
choices are kept in your own settings file. A small badge on a marker
carries a state that is never shown by colour alone (for example a faction outpost's standing toward you, or which
side holds a war zone). A row of badges beside the dimension name shows positionless facts, such as worlds on your
Nerospace star chart or an active NeroEvents storm; hover a badge for its label.

Layer lines (ducts, power links, routes) are drawn too, with moving dashes while something flows along them; hover a
line to see its name. See [Flow Lines](Flow-Lines).

See [Layers](Layers) for what each mod shows and to whom.

## Floors

Over a building another mod maps floor by floor, a floor selector shows in the bottom-left corner: **All floors** (every
room as an outline) or one floor at a time. It starts on your own floor when you are inside that building. See
[Floor Plans](Floor-Plans).

## Fields

On a server whose mods offer fields (radiation, pollution, ore richness), the **Layers** panel starts with a
**Fields** section: pick one, or **None**, to lay it over the terrain as a heat map, with a legend in the bottom-left
corner and the value under the cursor. See [Instrument Maps](Instrument-Maps).

## Lifeline

When a mod reports how far you can still travel, the map shows a ring around you at the furthest you can go and still
get back, every safe point where you can top up (hover one for its distance), and a legend in the bottom-left corner.
See [Lifeline](Lifeline).

## Alerts and pings

Located alerts from your machines show as rings where they happened, coloured by severity, with a pin on the map's
edge when they are off screen; hover one for its title. The **Alerts** button lists them, newest first, with **Go** to
centre the map on one. Middle-click the map (in your own dimension, with no ink tool picked) to ping that spot for the
players who share live positions with you both ways. See [Located Alerts](Located-Alerts).

## Marker cards

A marker whose name says "(click for details)" has a card: click it for the mod's details about that thing and any
buttons it offers. Escape or a click elsewhere closes it. See [Marker Cards](Marker-Cards).

## What you see on it

- **Your own exploration**, from your game's own cache.
- On a server with NeroMaps: **terrain other players shared with you** (cut to what they explored, kept in memory
  only), **terrain from atlases you merged**, and everything when the server runs a public map.
- **The world spawn and your own respawn point** (bed or respawn anchor), named when you hover them.
- **Players who share their live position with you**, while you are both online. Nobody else.
- The **Settings** button opens the settings screen ([Customising](Customising)).
- The [Neroland frame](Neroland-Frame) round the view: corner clamps, a conduit pulse along the top edge, a title
  plate with the dimension's name, and a white ripple when an alert or ping arrives.

## The map cache

Explored terrain is cached in `neromaps/cache/` inside your game folder. There is one folder per server (named by a
hash of the address, never the address itself), then per world and per dimension. The cache holds terrain colours and
heights only. It never holds positions, names or anything you typed. Its size is capped (`cacheMb`, 256 MB by
default), and the least recently used tiles are removed first. Delete the folder at any time to clear it. Cave slices
and terrain shared with you are never written to it.

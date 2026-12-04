# Lifeline

When another Nero mod knows how far you can still travel (the oxygen in your suit, a battery, a vehicle's fuel), it
tells NeroMaps as a **travel range**. The Lifeline turns that into a ring on your map and a line under the minimap, so
you can see how far you can go and still get back.

Ranges need a server running NeroMaps 1.0 or later with Neroland Core 1.27.0, a mod that reports them, and the
server's `ranges` policy on (see [Server Policy](Server-Policy)).

## On the minimap

- **The ring**: a circle around you at **half** your remaining reach. That is the furthest you can go and still walk
  back. When you have more than one range in your dimension, the one with the least reach is shown.
- **The readout**: a line under the minimap with the range's name and the distance left, for example
  "Oxygen: 240 m". It says "(low)" at or below the range's warning distance, and "(no return)" past the point of no
  return.
- **The safe point**: the nearest place you can top up, as a small diamond when it is on the minimap, or as an arrow
  on the rim pointing towards it when it is further away. A second readout line gives its distance:
  "Safe point: 85 m".

## Colours

| State | When | Colour |
|---|---|---|
| Normal | Plenty left | The range's own colour, or calm cyan |
| Low | The reach is at or below the range's warning distance | Amber |
| No return | The nearest safe point is further away than your whole reach | Red, pulsing |

The state is always written in the readout as well, so it never depends on colour alone. The pulse stops when **Map
animations** is off or **Reduce motion** is on.

## On the world map

The world map shows the same ring around you, every safe point of your ranges in this dimension (hover one for its
range and distance), and a legend in the bottom-left corner with one line per range. These are shown only while the
map shows your own dimension.

## Settings

On the settings screen's **Lines, Lifeline & Alerts** tab:

| Setting | Key | Default | What it does |
|---|---|---|---|
| Lifeline ring | `showRangeRing` | on | The ring, the readout and the world map legend |
| Safe point arrow | `showSafeArrow` | on | The safe-point mark or arrow and its distance |
| Map animations | `animateLines` | on | The red pulse (and the [flow lines](Flow-Lines)' movement) |

With the server's `ranges` policy off, the two Lifeline switches are locked and say why.

## Privacy

A range is about you and goes to nobody else. The server asks the mods for your ranges a few times a second, sends
them to you only when they start, end or change (a change at most once a second), and keeps only the last list it sent
you, in memory, until you log out or change dimension. It is never written to disk, logged or put in telemetry. No
position travels: your client draws the ring around you itself, and the safe points are places you may already see.

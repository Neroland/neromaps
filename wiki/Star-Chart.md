# Star Chart

The Star Chart shows the system around you as other Nero mods describe it: stars, planets, moons, stations, and the
links between them (a cargo route, a power beam), with whether anything flows along them.

It needs a server running NeroMaps 1.0 or later with Neroland Core 1.27.0, a mod that provides a chart (such as a
space mod), and the server's `systemChart` policy on (see [Server Policy](Server-Policy)). With the policy off the
world map's **Star Chart** button is locked and says why; with no mod providing a chart there is no button.

## Opening it

- Scroll out once more past the world map's widest zoom. At the widest zoom a hint at the bottom says so.
- The world map's **Star Chart** button.
- The **Open the Star Chart** key, unbound by default (Controls, NeroMaps category).

The **World map** button, or the world map key, goes back to the map.

## Reading the chart

- The system's centre (a star when there is one) sits in the middle. Planets and stations orbit it on rings, one ring
  per orbit slot, the lowest innermost. Moons and a planet's stations ride small rings around that planet.
- Each kind has its own colour: stars gold, planets blue, moons grey, stations violet (drawn as a diamond), anything
  else lilac. Bodies you have not visited yet are dimmed.
- **You are here** marks the body of the dimension you are in.
- Links are drawn as lines between bodies: moving dashes while something flows, solid and dimmed when idle, still
  amber dashes that pulse slowly when stalled (as on [Flow Lines](Flow-Lines)).
- Hover a body for its name, its kind, and whether you have visited it.

The chart wears the [Neroland frame](Neroland-Frame): a bezel with corner clamps, a conduit along the top edge and a
title plate under the world-map button.

The layout is the same every time you open the chart. Bodies drift slowly around their rings; **Map animations** off
or **Reduce motion** on keeps them still.

## Moving around

- **Pan**: drag with the left mouse button.
- **Zoom**: the mouse wheel. The chart opens zoomed to fit the whole system.
- **Open a body's map**: click a visited body, or scroll in over it. The world map opens on that body's dimension.
  This works for dimensions you have a map of; a visited body you have not mapped yet says so.

## What is stored

Nothing. The chart is asked for when you open it and every 10 seconds while it is open, and kept in your game's memory
only. The server never stores it either.

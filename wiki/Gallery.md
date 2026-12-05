# Gallery

`/neromaps gallery` builds a labelled showroom of every NeroMaps block and item a few blocks east of you, for
screenshots, videos and test worlds. It is for **operators in creative mode** only.

| Command | What it does |
|---------|--------------|
| `/neromaps gallery` | Build the gallery beside you. Run it again in the same spot to rebuild it in place |
| `/neromaps gallery clear` | Remove the gallery. Stand where you ran `gallery` |

## What it shows

- **Wall maps** on a back wall: a single block, a 2 x 1 array and a 3 x 2 array, placed blank.
- **Every item** in item frames on the same wall: the Waypoint Compass, the Survey Kit, a Chart, a full set of three
  Chart Fragments, the blank Atlas, the Atlas, and both atlas upgrades. The Chart and the fragment set cover the
  gallery's own chunks and mark the Cartography Desk with the label "Gallery", so you can try joining the fragments at
  the desk.
- **The free-standing blocks**: the Cartography Desk, the Map Table, the Planet Globe, a Signpost and a Trail Marker.
- **A plaque for the [Survey Office](Survey-Office).** The Survey Office is a NeroColonies building: a colony builds
  it, so the gallery names it instead of placing it.

Every block and frame has a floating label.

## What it does not do

The gallery is a photograph. It writes **nothing about you or anyone else**: no waypoint, no explored or measured
chunk, no ink, no share, no milestone. Reading the gallery's chart is your own choice and works like reading any
other chart (it adds the gallery's few chunks and its mark to your map).

It never builds over a chest or any other block with contents that is not a NeroMaps block; move a few blocks and try
again. `clear` sets exactly the gallery's footprint back to air (the ground under the floor is left alone) and removes
its frames and labels; the frames' items are discarded, never dropped.

# Floor Plans

Some mods map their buildings floor by floor (a ruin's halls, a station's decks): each room is an area with a height
band. NeroMaps uses those bands to show you the floor you are on, on the minimap while you are inside, and floor by
floor on the world map.

## On the minimap

When you step into a room of a layer the minimap shows, the minimap switches to **indoor mode**:

- the terrain dims to about a third of its brightness;
- the rooms of **your floor** are filled in their layer's colour with a brighter outline;
- rooms on other floors are hidden;
- your arrow stays on top, and a readout line under the map says, for example, **Floor 2 of 4**.

Floors are counted bottom up. The minimap leaves indoor mode once you have been outside every room for more than
2 seconds, so walking through a doorway or a gap between rooms does not make it flicker. The switch fades over a
quarter of a second; with **Map animations** off (or **Reduce motion** on) it switches at once.

Turn it off with **Floor plans** (Auto or Off) on the settings screen's **Instruments & Floors** tab. Off: the minimap
never changes; the world map's floor selector still works.

## On the world map

When the map is centred on a building with floors, a floor selector shows in the bottom-left corner: **▼**, the floor
shown, **▲**. It starts on **All floors**, or on your own floor if you are inside that building. With one floor
picked, that floor's rooms are drawn as usual and the other floors of the building are left out. With **All floors**,
every room is drawn as an outline only, so the floors do not cover each other; rooms of other buildings with floors
are outlines too. Going up past the top floor returns to All floors, and down from All floors goes to the top floor.

## What counts as one building and one floor

- Rooms of **one layer** less than 96 blocks apart (counting through each other) form one building. Rooms of different
  layers are never mixed.
- Two rooms are on the **same floor** when their height bands overlap by more than half of the shorter band.
- At most the 256 nearest rooms are looked at.

## Privacy

Floor plans are worked out on your own computer from the layer areas your map already received; nothing is stored or
sent anywhere. The server decides which areas you get, exactly as for any other [layer](Layers).

## For mod makers

Give each room its height band with `area.withHeight(minY, maxY)` (see
[Adding a Layer](Adding-a-Layer#more-from-core-1270)). Areas without a band are never part of a floor plan.

# The Neroland Frame

The Neroland frame is the minimap's default border from NeroMaps 1.0: a ship's hull round the map, with a plasma
conduit that shows what the map is telling you. The world map and the Star Chart wear the same frame.

## On the minimap

From the outside in:

- **Glow**: a soft periwinkle halo, 3 px wide, outside the bezel. **Frame glow** turns it off.
- **Hull bezel**: 4 px. A starsteel lip, a dark hull body and a void groove next to the map.
- **Plasma conduit**: a line of light in the groove. A bright pulse runs clockwise round it once every 6 seconds.
- **North prism**: a gold prism on the bezel at north. On a rotating map it turns with the map.
- **E, S and W ticks**: small starsteel marks at the other three compass points, turning with the map too.
- **Docking clamps**: four teal clamps, at the corners of a square map and the diagonals of a round one. Each has a
  light that breathes slowly between 60 % and 100 %, a quarter of a beat after the one before it.

When the minimap appears (you join a world, or switch the minimap back on) the frame draws itself in clockwise from
north in under half a second, then the clamp lights blink once.

The readout lines under the map sit on a dark plate joined to the bezel, with a teal underline.

The frame fits round and square maps of every size. It takes 7 px on each side of the map (4 for the bezel, 3 for the
glow), and the minimap keeps that inside the screen's safe margin, so nothing is cut off at the edge.

## What the colours mean

The conduit and the glow change with the map's state. Only one state shows at a time, in this order:

| State | Conduit and glow | When |
| --- | --- | --- |
| No return | Red, the pulse four times as fast (every 1.5 s) | Your nearest safe point is further than your whole [Lifeline](Lifeline) reach |
| Warning | Amber | You are inside your Lifeline's warning distance |
| Indoors | Void purple conduit | The minimap shows a [floor plan](Floor-Plans) |
| Normal | Plasma cyan, periwinkle glow | Everything else |

On top of any state:

- **New alert or ping**: the whole conduit flashes white and fades over 0.6 seconds.
- **Alert off the map**: while an alert shows as an arrow on the rim, the clamp nearest its direction holds that
  alert's colour.

A state change fades over 0.3 seconds. The state is also written in the readouts (for example the Lifeline line), so
the colours are never the only way to tell.

**Frame reactions** off keeps the frame in its normal colours: no state colours, no ripple, no held clamps.

## Motion and comfort

- Nothing in the frame flashes faster than 3 times a second.
- **Map animations** off, or **Reduce motion** on, makes the frame stand still: no pulse, no draw-in, steady clamp
  lights, and state changes cut straight to the new colour.
- **High contrast** replaces the frame with its plain white rule.

## On the world map and the Star Chart

The world map has a bezel round the map view with a clamp in each corner, a conduit pulse along the top edge and a
title plate at the top left reading **NEROMAPS** and the dimension's name. The side panels get the frame's edge lines
and their section headers a teal underline. The only reaction there is the white ripple when an alert or ping arrives.

The Star Chart has the same bezel, clamps and conduit, and a title plate with the chart's name under the world-map
button. Neither screen moves a button or a control.

## Settings

All three are on the **Style** tab of the map settings, and all three are part of a [map preset](Customising):

| Setting | Values | Default |
| --- | --- | --- |
| Border | Neroland, Classic, Minimal, None | Neroland |
| Frame glow | on / off | on |
| Frame reactions | on / off | on |

The preview on the settings screen shows the border you pick as you pick it.

**Classic** is the steel bezel from earlier versions. If you updated from an earlier NeroMaps and never changed the
border yourself, the minimap moves to the Neroland frame; if you picked a border by hand, you keep it.

## Performance

The frame is drawn with the rest of the minimap's overlay in one batch, from a small sprite sheet, and works out its
colours without making garbage each frame. It has its own fixed share of the overlay (208 quads at most), so it never
takes room from markers, lines, ink or the player arrow.

On Minecraft 1.21.6 to 1.21.11, when the minimap falls back to plain drawing, the frame shows as a still bezel.

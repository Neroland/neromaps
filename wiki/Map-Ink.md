# Map Ink

Draw on your own map: lines along a road, the outline of a claim, a note on a spot you mean to come back to. Ink lives
on **sheets**, and each sheet belongs to one dimension. You see your sheets on the world map and, if you like, on the
minimap. Nobody else sees them unless you share a sheet with a named player and they accept.

Map ink needs NeroMaps on the server, and the server's `mapInk` policy on (it is by default). See
[Server Policy](Server-Policy).

## Sheets

Open the world map (**M**) and press **Ink**. The panel lists your sheets for the dimension on show, then sheets
others shared with you.

- **New sheet** makes a sheet for the dimension on show and selects it.
- **Use** picks the sheet the tools draw on. The selected sheet is marked with `>`. The number before a sheet's name
  is its id, the one `/neromaps share ink` takes.
- **Map** (or **-** when hidden) shows or hides the sheet on your maps.
- **Edit** opens the sheet's screen: rename it, offer it to an online player, clear it, or delete it.
- Under the tools, **Undo** removes the last item on the selected sheet, **Clear sheet** removes every item on it and
  **Delete sheet** deletes it. Clear and delete ask first: the button turns amber and reads **Confirm?** for three
  seconds, and a second click within that time does it. The sheet's own screen asks the same way.

Limits per player: 16 sheets, 256 items on a sheet, 64 points in a line or area, 4096 points on a sheet, and 32
characters in a note or a sheet name (filtered like waypoint names).

## Tools

| Tool | How it works |
|------|--------------|
| Pen | Hold the left button and draw. The line is smoothed into at most 64 points when you let go |
| Zone | Click the corners of an area, then click the first corner again or press Enter. Escape drops it |
| Note | Click a spot and type a short note |
| Eraser | Click a line, area or note on the selected sheet to remove it, or drag over several |

Pick a colour from the swatches and a pen width from 1 to 3. While a tool is active, drag with the **right or middle**
button to pan, and use the wheel to zoom as usual. A right click on a line, area or note of the selected sheet removes
it whatever tool is active; a right click anywhere else still pans. Press the active tool again to put it down.
Every removal is checked and made by the server, one at a time, so a long drag with the eraser catches up over a
moment.

## On the minimap

Lines and area outlines of your visible sheets (and shared sheets you have not hidden) are also drawn on the minimap.
Notes are not. Turn this off in Settings, on the Waypoints tab: **Ink on minimap**.

## Sharing a sheet

```
/neromaps share ink <player> <id>
```

or **Offer** on the sheet's screen. The other player gets the usual **Accept** and **Decline** buttons. Once they
accept, they see a read-only copy of that one sheet, labelled with your name, and every later change to it. They can
hide it on their own maps (you are not told). End it from either side:

```
/neromaps unshare <player> ink
```

Deleting the sheet ends every share of it. See [Sharing and Privacy](Sharing-and-Privacy).

## Printing on a wall map

Use a printed [Wall Map](Wall-Maps-and-Signposts) with an empty hand and pick one of your sheets of that dimension.
The wall array copies the lines, area outlines and note dots that fall on its area; there is no fill and no note text
on the wall. The copy has no name and no author, everyone who sees the wall sees it, and it stays if you later erase
your data. The same screen clears the ink on the wall. You need to be in reach and allowed to build there.

## Your data

Your sheets are kept in your NeroMaps record on the server. Ink is never made from your position, only from what you
draw. `/neromaps export` includes every sheet in full, Neroland Core's `/neroland data exportme` lists each sheet with
its counts, and erasing your data deletes your sheets and ends every ink share, both ways. With `mapInk` off, the
server keeps the sheets it has but takes no edits and sends no ink.

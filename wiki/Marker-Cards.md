# Marker Cards

Some markers on the world map carry a **card**: a short panel with details about the thing under the marker (a
machine's status, a storage network's contents, a colony's needs), and sometimes buttons that act on it. The details
come from the same place as the NeroLink companion app's pages for that mod, asked **as you**, so a card shows only
what that mod would show you in the app.

Cards need a server running NeroMaps 1.0 or later with Neroland Core 1.27.0, a mod whose markers have cards, and the
server's `markerCards` policy on (see [Server Policy](Server-Policy)). The NeroLink bridge mod is not needed.

## Opening a card

Hover a marker: when it has a card, its name says "(click for details)". Click it, and the card opens beside the
marker and follows it while you move the map. It says "Loading..." until the server answers, and says so if the
answer does not come within a few seconds.

Escape, a click anywhere else on the map, or switching to another dimension closes it.

## What it shows

The mod's answer is shown as rows of a name and a value:

- Nested values are flattened into "Parent: Name" rows, one level deep; deeper ones show how many entries they hold.
- Lists show how many entries they have and the first five.
- Yes/no values read "yes" or "no", and an empty value "-".
- Long text is cut to fit, and at most 24 rows are shown.

Formatting codes and invisible characters in the answer are removed before anything is drawn.

## Buttons

A card can list up to 4 actions, one button each. Pressing one asks the mod to do it, as you; the mod still checks
that you may (for example that you own the machine). The card then says:

| Result | What it means |
|---|---|
| Done | The mod did it. The card refreshes |
| Refused, with a reason | The mod would not, for example because you are not the owner |
| Unavailable | The mod has no handler for it, or the server's policy is off |

## Privacy

The card itself (which section of which mod, and which actions) stays on the server; your client only learns the
answer meant for you. Nothing about a card, its answer or an action you pressed is stored by NeroMaps, logged or put
in telemetry. A mod that keeps its own records of actions says so in its own privacy notes.

For mod authors: see [Adding a Layer](Adding-a-Layer).

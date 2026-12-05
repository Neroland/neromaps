# Sharing and Privacy

The full text of what is stored is in the mod's `PRIVACY.md`.

Where you are, where you have been and what you have built are personal. NeroMaps never shows any of it to another
player unless **you** share it with **that** player and they accept, or the server operator has turned on a public
map (you are told when you join).

## What you can share

| Share | What the other player gets |
|-------|----------------------------|
| A waypoint | That waypoint on their map, kept up to date while the share lasts |
| Your explored map (one dimension, or all) | Terrain you have explored, drawn on their world map. It is kept in their client's memory only |
| Your live position | Your position on their map, at most once a second, while you are both online |
| One [map ink](Map-Ink) sheet | A read-only copy of that sheet on their maps, kept up to date while the share lasts |

There is no "everyone" option for your live position.

## Offering, accepting and ending a share

```
/neromaps share waypoint <player> <id>
/neromaps share map <player> [here]
/neromaps share position <player>
/neromaps share ink <player> <id>
```

The other player gets a chat message with **Accept** and **Decline** buttons. Pending requests are also on the world
map's Waypoints panel and in `/neromaps share list`. Only the player you offered it to can accept it. Requests
expire after 7 days.

End a share at any time, from either side:

```
/neromaps unshare <player> [waypoints|map|position|ink]
```

It ends at once, on both sides, in game and in the app. Offers go to online players only. A counterparty who is
offline is shown as `#` and eight hex digits (a handle, never their UUID); unshare them by that handle, with or without
the `#` (for example `/neromaps unshare 1a2b3c4d`).

## Sharing without a share

- **Atlases** carry explored coverage, never who recorded them. Giving someone an atlas is a deliberate, physical
  share: when they use it, its area joins their map. See [Atlases and the Desk](Atlases-and-the-Desk).
- **Charts** work the same way: a chart holds a square of chunks you explored yourself and at most one mark, never
  who drew it. Whoever reads it gets that ground and the mark as a waypoint. See [Charts](Charts).
- **Wall maps, map tables and Planet Globes** show each viewer only what that viewer may already see, so they never
  reveal new ground, with one deliberate exception: a chart **pinned** to a wall map shows its ground on that wall to
  everyone who looks at it (never on their own maps). Pin a chart only if you mean to show it. The wall keeps no record
  of who pinned it. See [Planet Globe](Planet-Globe). **Signposts** and **Trail Markers** are public by design and
  store no owner. See
  [Wall Maps and Signposts](Wall-Maps-and-Signposts).
- **Map layers** from other Nero mods show you only your own things, places you belong to, things near you that have no
  owner, and public events. See [Layers](Layers).

## Pings

A [ping](Located-Alerts#pings) marks a spot for 30 seconds on the maps of the players who share live positions with
you **both ways** (you share yours with them and they share theirs with you), checked each time you ping. It carries
the spot and your name, nothing else, and nobody else gets it. Ending either share stops your pings reaching that
player. Pings are never stored. Servers can turn them off with the `pings` policy.

## Never shown

- Your live position while you sneak, are invisible or are in spectator mode.
- Anything after you or the other player ends the share, or after an erasure.
- Terrain you have not explored, through any path: the minimap, the world map, wall maps (apart from charts someone
  pinned to that wall), globes, shared maps and the NeroLink app. A tile you may not see looks exactly like one that does not exist.

## Your settings

| Command | Effect |
|---------|--------|
| `/neromaps privacy` | Show your settings |
| `/neromaps privacy deathpoints <true|false>` | Record your death points or not (off also deletes them) |
| `/neromaps privacy requests <true|false>` | Accept share requests or not (off also drops pending ones) |

## Export

`/neromaps export` sends everything NeroMaps holds about you to your own game. Click **Save** on the chat line that
announces it and your game saves it as JSON under `neromaps/exports/` in your game folder (the ten newest are kept).
Nothing is written on the server, and your game writes nothing you did not ask for. It holds your record (waypoints, death
points, explored map, where you measured each measured-only field, the shares you gave, the requests waiting for you, your settings), the shares others gave you
and the offers you made that are still waiting. Nothing from anyone else's record.

## Fields you measure

Some mods offer a map field you see only where you took a reading yourself (radiation from a Geiger counter, for
instance). NeroMaps then records which chunks your reading covered: no reading, no value and no time, at most 16 fields.
Nobody else sees your readings, not even on a public-map server, and an erasure removes them with the rest of your
record. A Survey Kit reading is recorded the same way, for the chunks around you. If the operator turns on
`fieldsPublic`, such fields show everywhere you have explored instead; that stores nothing new and never lifts fog of
war. Travel ranges, the system chart (and the Star Chart drawn from it), map alerts and marker cards are never stored
at all; your game keeps them, and the field values it shows, in memory only.

## Map milestones

Revealing 1,000, 10,000 and 50,000 chunks of your own map, and having a waypoint share accepted, open one-off
milestones that other mods such as trophies can recognise. Only your UUID is stored for them, in Neroland Core,
and erasing your data removes it. No position, dimension, waypoint name or other player is recorded.

## The companion app

With the NeroLink bridge on the server, your paired phone sees the same things you do in game, and nothing more: your
explored terrain (and maps shared with you), your waypoints and shares, the layers the map mods show you, your own
position while you are online, and the positions of players who share theirs with you while you are both online.
From NeroMaps 1.0 it can also read your own map ink and the sheets shared with you, your travel ranges while you are
online, the system chart, fields cut to your fog of war and your own readings, flow lines, and time-lapse tiles masked
to your fog of war today, each only while the server's policy allows it. Share-request and death-point notifications are off by default and carry no names or coordinates. See
[Link Module](Link-Module).

## Erasure

`/neroland data eraseme` (Neroland Core) removes everything NeroMaps holds about you, and you from every other
player's share lists, in one step. Anyone you were sharing with stops seeing your position, map and waypoints in
the same tick, the store's backup is refreshed, and the companion app wipes the map data it cached for you.

# What's New in 1.0

NeroMaps 1.0 needs **Neroland Core 1.27.0** or newer. Client and server should both run 1.0: a 1.0 server still
serves a 0.x client its usual map, without the new features. On Forge before 1.20.5 and NeoForge 1.20.2 and 1.20.3,
client and server must run matching NeroMaps versions.

## On the map

- [Neroland Frame](Neroland-Frame): a new minimap border with a plasma conduit, docking clamps and a glow, which
  turns amber, red or purple with your Lifeline and floor plans. The world map and the Star Chart wear it too.
- [Map Ink](Map-Ink): draw lines, areas and notes on sheets, share a sheet read-only, print it on a wall map.
- [Time-Lapse](Time-Lapse): a slider on the world map to see your ground as it looked on an earlier day.
- [Flow Lines](Flow-Lines): ducts, beams and routes from other mods, with moving dashes while something flows.
- [Lifeline](Lifeline): a ring on the minimap at the distance you can travel and still get back, and the nearest safe
  point.
- [Located Alerts](Located-Alerts): alerts from your machines where they happened, and pings to the players who share
  live positions with you.
- [Marker Cards](Marker-Cards): click a marker for its details and buttons.
- [Instrument Maps](Instrument-Maps): fields such as radiation or ore richness as a heat map, and the Survey Kit to
  measure them.
- [Star Chart](Star-Chart): your system's stars, planets, moons and stations.
- [Floor Plans](Floor-Plans): the floor you are on inside a mapped building.

## Blocks and items

- [Charts](Charts): small maps to hand over, made at the Cartography Desk or joined from chart fragments found in
  other mods' loot.
- [Planet Globe](Planet-Globe): a desk globe of a world you have explored.
- [Wall Maps](Wall-Maps-and-Signposts): pin a chart to a printed wall to show its ground to everyone who looks.
- [Survey Office](Survey-Office): a map room NeroColonies colonies can build.

## For server owners

- New [policy](Server-Policy) keys: `fields`, `fieldsPublic`, `ranges`, `systemChart`, `locatedAlerts`,
  `markerCards`, `pings`, `mapInk`, `timelapse` and `charts`. All are on by default except `fieldsPublic`.
- `/neromaps timelapse status|clear` and `/neromaps gallery` ([Commands](Commands), [Gallery](Gallery)).
- The [Link Module](Link-Module) is now schema 2, with sections for lines, ranges, alerts, the system chart, fields,
  ink and time-lapse. The companion-app screens for them come in a separate NeroLink app release.

## Your data

New in your record: your map ink sheets and, per measured field, which chunks you measured (no values, no times).
Both are in `/neromaps export`, erased with `/neroland data eraseme` and by the server's retention sweep. Ranges,
the system chart, alerts, pings and cards are never stored. See [Sharing and Privacy](Sharing-and-Privacy).

## 1.0.1

- [Time-lapse](Time-Lapse) records history on its own, in singleplayer and on servers without the companion app or a
  wall map: while a player is online, the server maps the terrain around players and keeps one snapshot a day of each
  tile that changes. Until an earlier day exists, the world map says so where the slider goes. Server setting
  `timelapseCapture` ([Config](Config)) turns the extra capture off.
- `timelapseIntervalDays` defaults to 1.
- Needs Neroland Core 1.28.0 or newer.

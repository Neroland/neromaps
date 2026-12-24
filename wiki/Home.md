# NeroMaps

NeroMaps is the minimap and world map of the Neroland mod family: a fast minimap that is on from the first minute, a
world map of everywhere you have been, waypoints you share only with the people you choose, survival cartography
blocks, map layers from the other Nero mods, and a 2D and 3D map in the NeroLink companion app.

## Requirements

- Minecraft 26.4 and 26.4.1 on NeoForge, Fabric and Forge
- Minecraft 26.3 (also built for 26.2, 26.1.2, 26.1.1, 26.1, 1.21.11, 1.21.10, 1.21.8, 1.21.5, 1.21.4, 1.21.3 and 1.21.1)
- NeoForge, Forge or Fabric (Fabric also needs Fabric API)
- Minecraft 1.20 through 1.20.6 on Fabric, 1.20 through 1.20.4 and 1.20.6 on Forge, and 1.20.2 through 1.20.6 on NeoForge. Minecraft 1.20.5 on NeoForge requires loader 20.5.21-beta. NeoForge 1.20.1 uses the Forge 1.20.1 jar.
- **Neroland Core 1.37.2 or newer** (below 2.0). Core is the only required mod.
- Optional: the NeroLink bridge mod for the companion app, and any other Nero mod for its map layers

## Pages

- [What's New in 1.0](Whats-New-in-1.0)

**Playing**

- [Getting Started](Getting-Started)
- [Demo World](Demo-World): a ready-built NeroMaps exhibit to walk through
- [Minimap](Minimap)
- [World Map](World-Map)
- [Customising](Customising): every setting and preset
- [Neroland Frame](Neroland-Frame): the minimap's border, and what its colours and lights mean
- [Waypoints](Waypoints)
- [Map Ink](Map-Ink): draw lines, areas and notes on your map
- [Time-Lapse](Time-Lapse): see the land as it looked on an earlier day
- [Sharing and Privacy](Sharing-and-Privacy)
- [Atlases and the Desk](Atlases-and-the-Desk)
- [Charts](Charts): small maps to hand over, and chart fragments from loot
- [Wall Maps and Signposts](Wall-Maps-and-Signposts): and charts pinned to a wall
- [Planet Globe](Planet-Globe): a desk globe of a world you have explored
- [Survey Office](Survey-Office): a map room for NeroColonies colonies
- [Layers](Layers): what each Nero mod puts on the map, and who sees it
- [Flow Lines](Flow-Lines): ducts, power links and routes, and whether anything is moving along them
- [Lifeline](Lifeline): how far you can travel and still get back
- [Located Alerts](Located-Alerts): alerts from your machines where they happened, and pings
- [Marker Cards](Marker-Cards): details and buttons for a marker on the world map
- [Instrument Maps](Instrument-Maps): fields such as radiation or ore richness as a heat map, and the Survey Kit
- [Star Chart](Star-Chart): your system's stars, planets, moons and stations
- [Floor Plans](Floor-Plans): the floor you are on inside a mapped building
- [The 3D Map](The-3D-Map): the companion app's terrain view, and what it is not

**Running a server**

- [Server Policy](Server-Policy)
- [Config](Config)
- [Commands](Commands)
- [Gallery](Gallery): a showroom of every block and item, for screenshots and test worlds
- [Performance](Performance): the budgets and how to tune them
- [Link Module](Link-Module): what the companion app can read and do

**Making a mod**

- [Adding a Layer](Adding-a-Layer): put your mod's things on the map through Neroland Core

## Privacy in one paragraph

Where you are is personal data. NeroMaps **never writes a player's position to disk**: no trails, no position
history, no last-seen location. It never shows anyone where another player is, has been or has built without that
player's consent or the server's stated policy (a public map, which players are told about when they join). What a
server stores about you (waypoints, death points, which chunks you explored, your map ink, your shares and privacy
toggles) can be
exported with `/neromaps export` and erased with Neroland Core's `/neroland data eraseme`. The full text is the mod's
`PRIVACY.md`.

## Crash reports

NeroMaps sends anonymous, NeroMaps-only crash reports. They are on by default and carry no IP, name, UUID, position,
world data or waypoint name. Set `telemetryEnabled=false` in `config/neromaps.properties` to opt out (takes effect on
restart).

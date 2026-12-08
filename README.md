# NeroMaps

![NeroMaps logo](art/logo/neromaps_logo_400.png)

**NeroMaps** is the minimap and world map of the Neroland mod family: a performant, highly customisable
minimap that is on by default, a world map, waypoints you can share by consent, and the features of the other
Nero mods drawn on the map.

> **Status: 1.0.1.** Minimap and world map, waypoints, consent-only sharing, fog of war,
> the survival cartography blocks, map layers from the other Nero mods and the `neromaps` NeroLink module (schema 2).
> New for 1.0: map ink, time-lapse, flow lines and the Lifeline, located alerts and pings, marker cards, instrument
> maps and the Survey Kit, the Star Chart, charts and chart fragments, floor plans, the Planet Globe, pinned charts on
> wall maps, the Survey Office for NeroColonies, `/neromaps gallery` and the Neroland frame, the minimap's new animated
> border. See the [CHANGELOG](CHANGELOG.md) and the [wiki](https://github.com/Neroland/neromaps/wiki).

## Requirements

- Minecraft 26.4 on NeoForge and Fabric (Forge has not released 26.4 yet)
- Minecraft 26.3 (also built for 26.2, 26.1.2, 26.1.1, 26.1 and 1.21.1 / 1.21.3 / 1.21.4 / 1.21.5 / 1.21.7-1.21.8 /
  1.21.9-1.21.10 / 1.21.11)
- Fabric (with Fabric API), NeoForge or Forge
- Minecraft 1.20 through 1.20.6 on Fabric, 1.20 through 1.20.4 and 1.20.6 on Forge, and 1.20.2 through 1.20.6 on NeoForge. Minecraft 1.20.5 on NeoForge requires loader 20.5.21-beta. NeoForge 1.20.1 uses the Forge 1.20.1 jar.
- [Neroland Core](https://github.com/Neroland/neroland-core) 1.30.0 or newer (below 2.0)

NeroMaps depends on Neroland Core and nothing else.

## Privacy

Where you are is personal data. NeroMaps never writes a player's position to disk and never shows another
player where you are, have been or have built without your consent or the server's stated policy. See
[PRIVACY.md](PRIVACY.md).

## Building

```text
./gradlew :neoforge:26.3:build :fabric:26.3:build :forge:26.3:build
./gradlew :fabric:26.3:ecjCheck
```

Build each cell explicitly (`:<loader>:<minecraft>:build`); a plain `build` is not supported. Neroland Core is
resolved from `mavenLocal()` or GitHub Packages, see [USING-CORE.md](USING-CORE.md). The companion-app contract is in
[USING-NEROLINK.md](USING-NEROLINK.md).

## License

All Rights Reserved; modpacks allowed. See [LICENSE](LICENSE).

# Using Neroland Core

NeroMaps hard-depends on **Neroland Core** and on nothing else. Features of the other Nero mods reach the map only
through Core's APIs.

## Version pin and floor

`nerolandcore_version` in `gradle.properties` (currently **1.27.0**) is the Core version NeroMaps compiles
against. Every manifest derives its floor from it, so the loader refuses a Core older than the one NeroMaps was
built against:

- NeoForge / Forge: `versionRange = "[${nerolandcoreVersion},2.0)"`
- Fabric: `"nerolandcore": ">=${nerolandcore_version} <2.0.0"`

Pin a **tagged** Core release, never a working-tree version.

## Resolving Core

Core is consumed per cell as `za.co.neroland.nerolandcore:nerolandcore-<loader>-<mc>:<version>`, resolved
from:

1. `mavenLocal()` — run Core's `publishToMavenLocal` for local development, or
2. GitHub Packages (`NerolandCoreGitHubPackages` in `stonecutter.gradle.kts`) — needs `gpr.user` / `gpr.key`
   Gradle properties, or `GITHUB_ACTOR` / `GITHUB_TOKEN` in the environment (CI has both).

## Core APIs NeroMaps uses

| Core API | Used for |
|----------|----------|
| `config.ConfigSchema` / `ConfigManager` / `ConfigValue` | `config/neromaps.properties` |
| `registry.RegistrationProvider` | Cross-loader registration (the creative tab so far) |
| `data.PlayerDataErasure` / `PlayerDataEraser` | The single composite eraser in `data/NeroMapsData` (no store yet) |
| `data.SavedDataRecovery` | Every `SavedData` read and the backup refresh after erasure, through `data/NeroMapsSavedData` |
| `map.MapLayerRegistry` (`query`, `dimensionBadges`) | Layers: markers, areas (with height bands) and lines for each viewer (`server/layers/LayerService`) |
| `map.MapLayerRegistry` (`fields`, `field`, `queryField`) | Fields (heat maps), cut to the viewer's fog of war and own readings (`server/layers/FieldService`) |
| `map.MapEvents.onFieldMeasured` | Which chunks a player measured for a measured-only field (`store/MeasuredMap`) |
| `map.MapLayerRegistry.ranges` | The viewer's own travel ranges, once a second, memory only (`server/layers/RangeService`) |
| `map.MapLayerRegistry.system` | The system chart, on request, merged across providers, memory only (`server/layers/SystemService`) |
| `map.MapAlerts` (`onAlert`, `onCleared`) | Located alerts passed to the online player's map, never stored (`server/layers/AlertService`) |
| `map.MapCard` + `link.NeroLinkRegistry` (`snapshotProvider`, `actionHandler`) | Marker cards: a link module section asked as the viewer, and the actions the card lists (`server/layers/CardService`) |

NeroMaps adds nothing to Core's creative tab and nothing to Core's network channel.

## Erasure

`data/NeroMapsData` registers one eraser with `PlayerDataErasure` during common init. One erasure request
(`/neroland data eraseme`, or an operator's `/neroland data erase <uuid>`) walks every NeroMaps store and then
refreshes each store's recovery backup. See [PRIVACY.md](PRIVACY.md) for what each store holds.

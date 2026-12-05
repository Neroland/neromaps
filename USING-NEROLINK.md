# NeroMaps link contract (NeroLink)

What NeroMaps offers the NeroLink companion app through **Neroland Core's link API**, taken from
`common/src/main/java/za/co/neroland/neromaps/link/`. NeroMaps opens no socket and talks to no service: it registers
with `NeroLinkRegistry` in Core, and the NeroLink mod serves that to the paired app. Without the NeroLink mod the module
is inert. The player-facing version of this page, with every section's shape, is
[Link Module](wiki/Link-Module.md).

## Module

| Field | Value |
| --- | --- |
| Module id | `neromaps` |
| Schema version | `2` (`MapsLinkModule.SCHEMA_VERSION`; every snapshot carries it as `v`) |
| Sections | `dimensions`, `tiles`, `palette`, `waypoints`, `layers`, `position`, `shares` (schema 1); `lines`, `ranges`, `alerts`, `system`, `fields`, `ink`, `history` (schema 2) |
| Actions | `waypoint_add`, `waypoint_edit`, `waypoint_delete`, `share_offer`, `share_accept`, `share_decline`, `share_revoke`, `ink_visible` |
| Topics | `neromaps.waypoints`, `neromaps.shares`, `neromaps.deaths`, `neromaps.tiles`, `neromaps.ink`, `neromaps.alerts`, `neromaps.fields` |

Registration is the last step of common init and is guarded: a missing or older Core link API logs one warning (the
exception class only) and leaves the map working.

The schema 2 sections are served by this release; the companion-app screens for them ship in a separate NeroLink app
release. Schema 1 sections are unchanged, so an app built for schema 1 keeps working.

## Classes

| Class | Role |
| --- | --- |
| `MapsLinkModule` | Ids, sections, actions, registration; resets per-player state on stop and erasure |
| `MapsLinkSnapshots` | The schema 1 sections and the dispatcher; the per-player query budget (4, then one every 250 ms) |
| `MapsLinkV2` | The schema 2 sections |
| `MapsLinkActions` | Every action; 20 a minute per player, offers 10 a minute |
| `MapsLinkEvents` | Player-scoped events, coalesced and published once a second |
| `MapsLinkWorld` / `LiveMapsWorld` | The seam the tests fake (`FakeWorld`); the live side reuses the in-game services |

## Rules

- **The requester only.** Every section is computed for the paired player's UUID and nothing else: own waypoints, own
  ink and sheets shared with them, own ranges, fields cut to their own fog of war and readings, history masked to their
  fog of war today. A stranger gets empty sections. No section returns another player's UUID, and no section is a
  roster.
- **The in-game cut, reused.** The link calls the same code the game client is served by: `Visibility` and `TileMask`
  for tiles and history, `FieldCut.forViewer` for fields, `LayerService.lines` for lines, `RangeService.collect` and
  `SystemService.chart` for ranges and the system chart, `InkService.sharedKey` for shared-sheet keys.
- **Policy.** A feature the server turns off answers `locked` with empty arrays; actions on it are refused `locked`.
- **Hostile parameters.** Every parameter is parsed with bounds; anything missing or out of range answers
  `needParams` and never reaches a provider or the store.
- **Nothing stored for the link.** The query budget, the field-reader list (for catalogue-change hints) and queued
  events are memory only and dropped on erasure and server stop. Alerts and pings are not held by anyone, so the
  `alerts` section is always empty (`held:false`).
- **Events carry no content.** Topics go to one player; payloads carry at most a module id or an event word, never a
  name, UUID, coordinate or free text.
- **No world change.** No teleport, no ping, no ink drawing; `ink_visible` and the share actions only change the
  requester's own record, under the same rules as the game.

## Tests

`MapsLinkTest` (schema 1) and `MapsLinkV2Test` (schema 2) run against `FakeWorld`: strangers get nothing, own data
only, policy locks, hostile parameters, the ink share scope and the `not_found` answer for a missing sheet, history
masking, and event scoping.

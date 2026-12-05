# Survey Office

A colony building for NeroColonies (1.0.0 or later): a cartographers' office for a colony's map room. NeroMaps does
not need NeroColonies; the building is data that NeroColonies reads when both are installed.

## Levels

| Level | Size | Colony stage | Fittings |
|---|---|---|---|
| Survey Office I | 7 x 7 | Settled | A Cartography Desk and one Wall Map panel |
| Survey Office II | 9 x 9 | Growing | The desk and a row of two Wall Map panels |
| Survey Office III | 11 x 11 | Growing | The desk, a Wall Map array three wide and two high, and a Planet Globe |

Each level upgrades to the next on the same plot. A chart wall runs across the back of the room: in level I it is the
north wall, from level II it stands free with a walkway behind each end. The Wall Map panels hang on its south face,
the desk stands at its west end and the globe at its east end. A compass-rose skylight is set into the roof. The
building is made of Neroland Core blocks (starsteel, Nero Alloy, plasma glass and void crystal lights); the bill also
lists the NeroMaps blocks it places. Nerans use it as a place to meet (its role is `social`).

## What it places

Every NeroMaps block in it is placed **empty**, exactly as a player would place it:

- the [Wall Map](Wall-Maps-and-Signposts) panels show nothing until someone prints a map on them at the desk; after
  that each viewer sees only what they may already see, and anyone may [pin charts](Wall-Maps-and-Signposts#pinned-charts)
  to them;
- the [Planet Globe](Planet-Globe) shows the world it stands in, per viewer;
- the [Cartography Desk](Atlases-and-the-Desk) works as usual.

None of these blocks records an owner, so a colony-built one is no different from a player-built one. When the office
is upgraded, the desk and the panels already standing stay where they are (the panels keep any print on them).

## For server owners

Nothing is stored for the building by NeroMaps. NeroColonies decides when a colony builds it.

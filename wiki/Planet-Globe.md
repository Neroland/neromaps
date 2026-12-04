# Planet Globe

A desk globe of a world. It shows the world as a slowly turning sphere, drawn from your own map of it, and lights the
room around it a little (light level 7).

## Recipe

| Row | Items |
|---|---|
| Top | -, glass pane, - |
| Middle | Glass pane, empty map, glass pane |
| Bottom | Iron nugget, Nero Alloy ingot, iron nugget |

The recipe unlocks when you pick up an empty map. It is mined with a pickaxe and drops itself.

## What it shows

A placed globe shows the world it stands in. Its skin is an area 2048 blocks east to west and 1024 blocks north to
south, centred on the globe (snapped to a 1024-block grid, so globes near each other show the same area), wrapped
round the sphere. A globe turned to another world shows that world's area around its centre (0, 0).

The skin comes from the same map feed as a [Wall Map](Wall-Maps-and-Signposts), under the same rules: **each viewer
sees only the ground they may already see** (what they explored, what was shared with them, atlases they merged, or
everything on a public-map server). Everything else is a plain grey. Two players looking at one globe can see
different ground on it. A globe never shows anyone new ground.

## Using it

- **Use** with an empty hand: the globe turns to the next world, in the server's order, that **you** have explored at
  least one chunk of. It wraps round to the first. If you have explored no other world, it stays where it is and says
  so. The check is made on the server against your own map; on a public-map server every world counts.
- **Sneak-use**: opens the [world map](World-Map) on the world the globe shows, if you may see that world's map.

Turning a globe needs the same permission as a Wall Map: you must be within reach and allowed to build there.

## Settings and cost

The globe turns (one turn a minute) and wears a faint pulsing ring only while **Map animations** is on (see
[Customising](Customising)); with it off the globe stands still and plain. It is drawn within 48 blocks. Your game
keeps at most 8 globe images and refreshes each at most every 30 seconds (sooner while its ground is still arriving).

## What it stores

Only which world it shows (nothing when it shows the world it stands in). Never an owner, never who turned it.

# Located Alerts

When something you own or belong to needs you at a place (a stalled duct, an overheating reactor, a breached door),
another Nero mod can raise a **located alert** for you. NeroMaps shows it where it happened, on the world map and the
minimap, until its time is up or the mod clears it.

Alerts need a server running NeroMaps 1.0 or later with Neroland Core 1.27.0, a mod that raises them, and the
server's `locatedAlerts` policy on (see [Server Policy](Server-Policy)). An alert reaches you only while you are
online; one raised while you are away is dropped, never kept for later.

## On the world map

- **A ring** at the alert's place, in its severity's colour, growing outwards and fading. The more severe the alert,
  the faster it pulses.
- **An edge pin** on the side of the map when the alert is off screen, pointing towards it.
- **Hover** a ring or a pin for the alert's title.
- **The Alerts panel**: the **Alerts** button (shown while the server allows alerts or pings) lists them,
  newest first. An alert in another dimension says which one. **Go** centres the map on it, switching dimension when
  you have mapped that dimension on this server.

| Severity | Colour |
|---|---|
| Info | Sky blue |
| Warning | Amber |
| Critical | Red |

Severity is also written in the Alerts panel, so it never depends on colour alone.

## On the minimap

An alert in your dimension shows as a small diamond with a soft halo when it is on the minimap, or as an arrow on the
rim pointing towards it when it is further away. Up to 16 are drawn, newest first. Switch them off with **Alerts on
minimap**.

## Sound

A new alert plays one soft chime, at most once every 5 seconds however many arrive. Your own pings make no sound.
Switch it off with **Alert sound**.

## How long an alert lasts

The mod gives each alert a lifetime of 5 to 600 seconds; an alert without one lasts 5 minutes. When the mod raises
the same alert again, the old one is replaced. When the problem is fixed, the mod can clear it early. Your client
keeps at most 64 at once.

## Pings

A ping marks a spot for the players you share your live position with, like a quick "look here".

- Press the **Ping** key (unbound by default; set it in Controls) to ping the block you are looking at, up to 128
  blocks away. Or middle-click the world map while it shows your own dimension.
- It goes to every online player who shares live positions with you **both ways** (you share yours with them and they
  share theirs with you; see [Sharing and Privacy](Sharing-and-Privacy)). They see it as an alert with your name,
  "Ping from" and your name, for 30 seconds. You see your own as "Your ping".
- You can ping only in the dimension you are in, within 512 blocks of where you stand, with at most 3 of your pings
  showing at once and one every 2 seconds. Spectators cannot ping.
- When nobody received it, you are told so.

The server's `pings` policy (on by default) turns pings off; the Ping key then says so.

## Settings

On the settings screen's **Lines, Lifeline & Alerts** tab:

| Setting | Key | Default | What it does |
|---|---|---|---|
| Alerts on minimap | `showAlertsOnMinimap` | on | Alert and ping marks on the minimap |
| Alert sound | `alertSound` | on | The chime for a new alert or ping |
| Map animations | `animateLines` | on | The rings' growth and pulse |

With the server's `locatedAlerts` policy off, **Alerts on minimap** is locked and says why. **Reduce motion** also
stills the rings.

## Privacy

An alert is about something of yours and goes only to you. A ping goes only to the players who share live positions
with you both ways, checked when you send it, and carries your name and the spot you pinged, nothing else. Neither is
written to disk, logged or put in telemetry: the server keeps only a count of your showing pings (for the limit of
3), in memory, and your client forgets every alert when it expires, when you leave the server, or when the server
turns that policy off.

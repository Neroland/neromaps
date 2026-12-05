package za.co.neroland.neromaps.link;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import za.co.neroland.nerolandcore.link.LinkEvent;
import za.co.neroland.nerolandcore.link.NeroLinkRegistry;

import za.co.neroland.neromaps.fog.Visibility;
import za.co.neroland.neromaps.server.tiles.LinkTiles;
import za.co.neroland.neromaps.store.MapPlayerState;

/**
 * Live events of the {@code neromaps} link module, player-scoped through Core's event bus (the bridge's notify
 * contract). Topics: {@code waypoints}, {@code shares}, {@code deaths}, a coarse {@code tiles}, and since schema 2
 * {@code ink}, {@code fields} and {@code alerts} (each to the one player it concerns; {@code alerts} carries the
 * raising module's id and whether it was raised or cleared, nothing more). Payloads carry no
 * name, coordinate or free text: the app re-reads the section over the authenticated link. Only a share request and a
 * death point carry {@code _notify} copy, and that copy is fixed English text with a deep link. Changes are coalesced
 * per player and published once a second from the server tick; {@code tiles} at most once per
 * {@value #TILES_INTERVAL_SECONDS} seconds, only to players who read tiles recently, and only blocks they can see.
 * Server thread only.
 */
public final class MapsLinkEvents {

    public static final int TILES_INTERVAL_SECONDS = 30;
    public static final int MAX_BLOCKS_PER_EVENT = 64;
    public static final String DEEP_LINK = "nerolink://server/{server}/" + MapsLinkModule.MODULE_ID;

    private static final int WAYPOINTS = 1;
    private static final int SHARES = 2;
    private static final int SHARE_REQUEST = 4;
    private static final int DEATH = 8;
    private static final int INK = 16;
    private static final int FIELDS = 32;
    /** Alert hints held between two seconds at most (a burst beyond it is dropped: the app re-reads anyway). */
    public static final int MAX_ALERT_HINTS = 1024;

    /** One alert hint: whose map, which module, raised or cleared. Never a place, a label or a time. */
    private record AlertHint(UUID player, String module, boolean raised) {
    }

    private static final java.util.concurrent.ConcurrentLinkedQueue<AlertHint> ALERTS =
            new java.util.concurrent.ConcurrentLinkedQueue<>();
    /** Players who read the {@code fields} section recently, for catalogue-change hints. Memory only. */
    private static final Map<UUID, Long> FIELD_READERS = new java.util.HashMap<>();
    private static long fieldsSignature;
    private static boolean fieldsSignatureKnown;

    private static final Map<UUID, Integer> PENDING = new LinkedHashMap<>();
    private static Consumer<LinkEvent> publisher = e -> NeroLinkRegistry.eventBus().publish(e);
    private static int seconds;

    private MapsLinkEvents() {
    }

    /** Tests: where events go. */
    public static void publishTo(Consumer<LinkEvent> sink) {
        publisher = sink;
    }

    public static void reset() {
        PENDING.clear();
        ALERTS.clear();
        FIELD_READERS.clear();
        fieldsSignatureKnown = false;
        fieldsSignature = 0;
        seconds = 0;
    }

    /** Drops anything queued or remembered for an erased player. */
    public static void forget(UUID player) {
        PENDING.remove(player);
        FIELD_READERS.remove(player);
        ALERTS.removeIf(a -> a.player().equals(player));
    }

    private static void mark(UUID player, int bits) {
        if (player != null) {
            PENDING.merge(player, bits, (a, b) -> a | b);
        }
    }

    public static void waypoints(UUID player) {
        mark(player, WAYPOINTS);
    }

    public static void shares(UUID player) {
        mark(player, SHARES);
    }

    public static void shareRequest(UUID recipient) {
        mark(recipient, SHARES | SHARE_REQUEST);
    }

    public static void death(UUID player) {
        mark(player, WAYPOINTS | DEATH);
    }

    /** One of the player's own sheets, or a sheet shared with them, changed (or the share list of sheets did). */
    public static void ink(UUID player) {
        mark(player, INK);
    }

    /** The player's own measured chunks changed (a reading or the Survey Kit): their field cuts may differ. */
    public static void fields(UUID player) {
        mark(player, FIELDS);
    }

    /**
     * A located alert was raised on or cleared from this player's map. Any thread (Core calls the alert hooks on the
     * raising mod's thread); published from the server second. Only the module id travels.
     */
    public static void alert(UUID player, String module, boolean raised) {
        if (player != null && module != null && ALERTS.size() < MAX_ALERT_HINTS) {
            ALERTS.add(new AlertHint(player, module, raised));
        }
    }

    /** The player read the {@code fields} section (server thread): they get catalogue-change hints for a while. */
    public static void fieldReader(UUID player, long nowMs) {
        if (player != null) {
            FIELD_READERS.put(player, nowMs);
        }
    }

    /**
     * Once a second: when the field catalogue's {@code signature} (its ids, or 0 with the policy off) differs from the
     * last one, every recent reader of the {@code fields} section gets a {@code fields} hint of their own.
     */
    public static void fieldCatalogue(long signature, long nowMs) {
        FIELD_READERS.values().removeIf(t -> nowMs - t > LinkTiles.RECENT_MS);
        if (fieldsSignatureKnown && signature != fieldsSignature) {
            for (UUID reader : FIELD_READERS.keySet()) {
                mark(reader, FIELDS);
            }
        }
        fieldsSignature = signature;
        fieldsSignatureKnown = true;
    }

    /** Once a second from the server tick. */
    public static void second(MapPlayerState state, LinkTiles tiles, boolean publicMap, long nowMs) {
        AlertHint a;
        int alerts = 0;
        while (alerts++ < MAX_ALERT_HINTS && (a = ALERTS.poll()) != null) {
            JsonObject p = new JsonObject();
            p.addProperty("event", a.raised() ? "raised" : "cleared");
            p.addProperty("module", a.module());
            publish(a.player(), "alerts", p);
        }
        if (!PENDING.isEmpty()) {
            List<Map.Entry<UUID, Integer>> batch = new ArrayList<>(PENDING.entrySet());
            PENDING.clear();
            for (Map.Entry<UUID, Integer> e : batch) {
                flush(e.getKey(), e.getValue());
            }
        }
        if (++seconds % TILES_INTERVAL_SECONDS == 0) {
            tiles(state, tiles, publicMap, nowMs);
        }
    }

    private static void flush(UUID player, int bits) {
        if ((bits & WAYPOINTS) != 0 && (bits & DEATH) == 0) {
            publish(player, "waypoints", new JsonObject());
        }
        if ((bits & DEATH) != 0) {
            JsonObject p = new JsonObject();
            p.add("_notify", notify("Death point marked", "A death point was added to your map."));
            publish(player, "deaths", p);
        }
        if ((bits & SHARES) != 0) {
            JsonObject p = new JsonObject();
            if ((bits & SHARE_REQUEST) != 0) {
                p.addProperty("event", "request");
                p.add("_notify", notify("Map share request",
                        "Someone offered to share map data with you. Open the map to answer."));
            }
            publish(player, "shares", p);
        }
        flush2(player, bits);
    }

    private static void flush2(UUID player, int bits) {
        if ((bits & INK) != 0) {
            publish(player, "ink", new JsonObject());
        }
        if ((bits & FIELDS) != 0) {
            publish(player, "fields", new JsonObject());
        }
    }

    static JsonObject notify(String title, String body) {
        JsonObject n = new JsonObject();
        n.addProperty("title", title);
        n.addProperty("body", body);
        n.addProperty("deepLink", DEEP_LINK);
        return n;
    }

    private static void publish(UUID player, String topic, JsonObject payload) {
        try {
            publisher.accept(LinkEvent.forPlayer(MapsLinkModule.MODULE_ID, topic, player, payload));
        } catch (RuntimeException | LinkageError e) {
            // a missing or failing bridge never breaks the tick; nothing is logged about the player
        }
    }

    /**
     * Coarse tile events: for each recent app reader, the LOD-0 blocks holding at least one changed chunk <em>that
     * reader can see</em>. Filtered per chunk, not per block: a change in a chunk outside a reader's fog never puts a
     * block in their event, even when they have explored other chunks of the same block.
     */
    static void tiles(MapPlayerState state, LinkTiles tiles, boolean publicMap, long nowMs) {
        Map<String, long[]> changed = tiles.drainChangedChunks();
        if (changed.isEmpty()) {
            return;
        }
        Set<UUID> viewers = tiles.recentViewers(nowMs);
        for (UUID viewer : viewers) {
            for (Map.Entry<String, long[]> e : changed.entrySet()) {
                Visibility v = Visibility.of(state, viewer, e.getKey(), publicMap);
                // sorted, so neither order nor count depends on anything outside this reader's fog
                java.util.TreeSet<Long> seen = new java.util.TreeSet<>();
                for (long chunk : e.getValue()) {
                    int cx = LinkTiles.chunkX(chunk);
                    int cz = LinkTiles.chunkZ(chunk);
                    if (v.chunk(cx, cz)) {
                        seen.add(LinkTiles.chunkKey(cx >> 7, cz >> 7)); // 16 chunks per tile, 8 tiles per block
                    }
                }
                JsonArray blocks = new JsonArray();
                for (long k : seen) {
                    JsonArray b = new JsonArray(2);
                    b.add(LinkTiles.chunkX(k));
                    b.add(LinkTiles.chunkZ(k));
                    blocks.add(b);
                    if (blocks.size() >= MAX_BLOCKS_PER_EVENT) {
                        break;
                    }
                }
                if (!blocks.isEmpty()) {
                    JsonObject p = new JsonObject();
                    p.addProperty("dim", e.getKey());
                    p.addProperty("lod", 0);
                    p.add("blocks", blocks);
                    publish(viewer, "tiles", p);
                }
            }
        }
    }
}

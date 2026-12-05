package za.co.neroland.neromaps.server.tiles;

import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.fog.TileMask;
import za.co.neroland.neromaps.fog.Visibility;
import za.co.neroland.neromaps.tile.TileCorruptException;
import za.co.neroland.neromaps.tile.TileKey;

/**
 * The {@code history} section of the {@code neromaps} link module (schema 2): time-lapse dates of a dimension, and
 * pages of tiles as they looked on one day.
 *
 * <p><b>Fog.</b> Exactly the in-game rule ({@link HistoryService}): every tile is checked against the viewer's explored
 * map <em>today</em> (own plus live map grants, or the public map) with the same {@link TileMask}, a tile they cannot
 * see is never answered, and a partly visible one is masked by {@link TileService#answer}, the code the in-game history
 * answer and the live answer both go through. A hidden tile and a tile with no snapshot are both simply left out of a
 * page. So nobody sees, in the past, a column they could not see live now.
 *
 * <p><b>Threads.</b> Like {@link LinkTiles}: the server thread only looks up a bounded cache of pre-encoded base64
 * answers and queues misses on the capture worker, which reads, masks and encodes; a miss answers {@code pending} with
 * {@code retryMs}. Date lists are read on the worker too and kept for {@link #DATES_TTL_MS}. Pages draw from the same
 * per-viewer byte budget as live tile pages ({@link LinkTiles#overBudget}).
 *
 * <p>Holds no identity: cache keys are tile, day and mask hash; nothing is kept per viewer here, and nothing is written
 * to disk.
 */
public final class LinkHistory {

    /** Memory for pre-encoded history answers. */
    public static final long CACHE_BYTES = 16L << 20;
    /** How long a dimension's date list is reused before it is read again. */
    public static final long DATES_TTL_MS = 60_000L;
    /** How long a cached answer for today (or later) is reused: older days do not change. */
    public static final long TODAY_TTL_MS = 30_000L;

    /** What the worker reads one dimension's history through. */
    public interface Source {
        /** The snapshot days, ascending, at most the newest {@code max}. */
        int[] days(int max);

        /** A tile as it looked on {@code day}, or null when nothing was captured there. */
        ServerTileStore.@Nullable Encoded asOf(int lod, int tx, int tz, int day) throws TileCorruptException;
    }

    /** Runs a job on the capture worker with a dimension's {@link Source}; false when it could not be queued. */
    @FunctionalInterface
    public interface Worker {
        boolean submit(String dim, Consumer<Source> job);
    }

    /** One cached answer: the masked etag and base64, or {@code missing} (nothing to show: left out of a page). */
    private record Entry(long etag, String b64, boolean missing, long builtMs, boolean today) {
        long bytes() {
            return b64.length() + 96L;
        }
    }

    private record Dates(int[] days, long fetchedMs) {
    }

    /** The live instance, fed by {@link CaptureService}'s worker and history. */
    public static final LinkHistory LIVE = new LinkHistory((dim, job) -> CaptureService.onHistory(dim,
            (history, live) -> job.accept(new Source() {
                @Override
                public int[] days(int max) {
                    return history.days(dim, max);
                }

                @Override
                public ServerTileStore.@Nullable Encoded asOf(int lod, int tx, int tz, int day)
                        throws TileCorruptException {
                    return TileHistory.asOf(history, live, dim, lod, tx, tz, day);
                }
            })));

    private final Worker worker;
    private final LinkedHashMap<String, Entry> cache = new LinkedHashMap<>(256, 0.75f, true);
    private long cacheBytes;
    private final ConcurrentHashMap<String, Dates> dates = new ConcurrentHashMap<>();
    private final Set<String> inflight = ConcurrentHashMap.newKeySet();

    public LinkHistory(Worker worker) {
        this.worker = worker;
    }

    /** Server stop: forgets everything. */
    public void reset() {
        synchronized (cache) {
            cache.clear();
            cacheBytes = 0;
        }
        dates.clear();
        inflight.clear();
    }

    /**
     * The snapshot days of {@code dim} (server thread): the cached list, or null while it is being read (the caller
     * answers {@code pending}). Refreshed on the worker once it is older than {@link #DATES_TTL_MS}.
     */
    public int @Nullable [] dates(String dim, long nowMs) {
        Dates d = dates.get(dim);
        if (d == null || nowMs - d.fetchedMs() >= DATES_TTL_MS) {
            String k = "dates|" + dim;
            if (inflight.add(k)) {
                boolean queued = worker.submit(dim, src -> {
                    try {
                        dates.put(dim, new Dates(src.days(HistoryRules.MAX_DATES), nowMs));
                    } catch (RuntimeException e) {
                        // a damaged index is rebuilt by the history itself; nothing is answered meanwhile
                    } finally {
                        inflight.remove(k);
                    }
                });
                if (!queued) {
                    inflight.remove(k);
                }
            }
        }
        return d == null ? null : d.days().clone();
    }

    /**
     * A page of one 8 x 8-tile block as it looked on {@code day} (server thread): the {@code want}ed tiles the viewer
     * may see, masked to their fog of war today, at most {@link LinkTiles#PAGE_BYTES}, the rest in {@code next}, misses
     * in {@code pending} with {@code retryMs}. {@code tiles} supplies the shared per-viewer byte budget.
     */
    public JsonObject page(LinkTiles tiles, UUID viewer, String dim, int lod, int bx, int bz, int day, int today,
            long want, Visibility v, long nowMs) {
        boolean overBudget = tiles.overBudget(viewer, nowMs);
        TileMask[] masks = LinkTiles.masks(v, lod, bx, bz);
        JsonObject out = new JsonObject();
        JsonObject page = new JsonObject();
        long pending = 0;
        long next = 0;
        long used = 0;
        long limit = LinkTiles.PAGE_BYTES - LinkTiles.PAGE_RESERVE;
        for (int i = 0; i < LinkTiles.TILES; i++) {
            if ((want & (1L << i)) == 0) {
                continue;
            }
            TileMask m = masks[i];
            if (m == null) {
                continue; // hidden today: omitted, nothing queued (identical to a tile with no snapshot)
            }
            int tx = bx * LinkTiles.BLOCK + (i & 7);
            int tz = bz * LinkTiles.BLOCK + (i >> 3);
            if (overBudget) {
                pending |= 1L << i;
                continue;
            }
            String ck = dim + '|' + TileKey.tile(lod, tx, tz) + '|' + day + (m.all() ? "" : "|" + Long.toHexString(m.hash()));
            Entry e;
            synchronized (cache) {
                e = cache.get(ck);
            }
            if (e != null && e.today() && nowMs - e.builtMs() >= TODAY_TTL_MS) {
                e = null; // today's map may still change: build it again
            }
            if (e == null) {
                pending |= 1L << i;
                enqueue(dim, lod, tx, tz, day, day >= today, m, ck, nowMs);
                continue;
            }
            if (e.missing()) {
                continue; // nothing captured there that day, or nothing of it visible: omitted
            }
            long cost = e.b64().length() + (long) LinkTiles.ENTRY_OVERHEAD;
            if (cost > limit) {
                continue;
            }
            if (used + cost > limit) {
                next |= 1L << i;
                continue;
            }
            JsonObject t = new JsonObject();
            t.addProperty("e", LinkTiles.hex(e.etag()));
            t.addProperty("b", e.b64());
            page.add(Integer.toString(i), t);
            used += cost;
        }
        tiles.charge(viewer, used, nowMs);
        out.addProperty("day", day);
        out.add("tiles", page);
        out.addProperty("pending", LinkTiles.hex(pending));
        out.addProperty("next", LinkTiles.hex(next));
        int retry = 0;
        if (pending != 0) {
            retry = overBudget ? tiles.retryAfterMs(viewer, nowMs) : LinkTiles.RETRY_MS;
        }
        out.addProperty("retryMs", retry);
        return out;
    }

    private void enqueue(String dim, int lod, int tx, int tz, int day, boolean today, TileMask mask, String ck,
            long nowMs) {
        if (!inflight.add(ck)) {
            return;
        }
        boolean queued = worker.submit(dim, src -> fill(src, lod, tx, tz, day, today, mask, ck, nowMs));
        if (!queued) {
            inflight.remove(ck);
        }
    }

    /** Worker: reads the tile as of the day, masks it exactly as in game, base64-encodes and caches it. */
    void fill(Source src, int lod, int tx, int tz, int day, boolean today, TileMask mask, String ck, long nowMs) {
        try {
            ServerTileStore.Encoded e = src.asOf(lod, tx, tz, day);
            TileService.Reply r = e == null ? null : TileService.answer(e, mask, 0L);
            if (r == null || r.bytes().length == 0) {
                put(ck, new Entry(0L, "", true, nowMs, today));
                return;
            }
            put(ck, new Entry(r.etag(), Base64.getEncoder().encodeToString(r.bytes()), false, nowMs, today));
        } catch (TileCorruptException | RuntimeException ex) {
            // recovered by the store on its next read; nothing is sent meanwhile
        } finally {
            inflight.remove(ck);
        }
    }

    private void put(String ck, Entry e) {
        synchronized (cache) {
            Entry old = cache.put(ck, e);
            cacheBytes += e.bytes() - (old == null ? 0 : old.bytes());
            Iterator<Map.Entry<String, Entry>> it = cache.entrySet().iterator();
            while (cacheBytes > CACHE_BYTES && it.hasNext()) {
                Map.Entry<String, Entry> x = it.next();
                if (x.getKey().equals(ck)) {
                    continue;
                }
                cacheBytes -= x.getValue().bytes();
                it.remove();
            }
        }
    }

    /** The date list in its JSON form. */
    public static JsonArray json(int[] days) {
        JsonArray a = new JsonArray(days.length);
        for (int d : days) {
            a.add(d);
        }
        return a;
    }
}

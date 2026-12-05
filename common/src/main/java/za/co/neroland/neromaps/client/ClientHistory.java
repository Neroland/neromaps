package za.co.neroland.neromaps.client;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.tile.Tile;
import za.co.neroland.neromaps.tile.TileCodec;
import za.co.neroland.neromaps.tile.TileCorruptException;
import za.co.neroland.neromaps.tile.TileKey;

/**
 * The client side of time-lapse: the snapshot days the server reported per dimension, the day the world map is showing
 * ({@link #LIVE} for "Now"), and the history tiles answered for that day. Memory only: history tiles are never written
 * to the client's disk cache, at most {@link #MAX_TILES} are held (least recently used go first), and everything is
 * dropped when the day or dimension changes, on disconnect, and when the server turns time-lapse off. No game classes,
 * so it runs in the plain-JVM tests. Client thread only.
 */
public final class ClientHistory {

    /** "Now": the live map. */
    public static final int LIVE = Integer.MIN_VALUE;
    /** History tiles held in memory at most. */
    public static final int MAX_TILES = 64;
    /** A tile asked for and not answered (hidden, or never captured) is not asked again for this long. */
    public static final long ASK_AGAIN_MS = 15_000;

    private final Map<String, int[]> dates = new HashMap<>();
    private final LinkedHashMap<Long, Tile> tiles = new LinkedHashMap<>(64, 0.75f, true);
    private final Map<Long, Long> etags = new HashMap<>();
    private final LinkedHashMap<Long, Long> asked = new LinkedHashMap<>();
    private String viewDimension = "";
    private int viewDay = LIVE;
    private int version;
    private int tileVersion;

    /** Bumped when the dates change or everything is dropped (the world map rebuilds its slider); not on {@link #view}. */
    public int version() {
        return version;
    }

    /** Bumped on every history tile held or dropped. */
    public int tileVersion() {
        return tileVersion;
    }

    /** The snapshot days of {@code dimension} (ascending), or null when the server has not answered yet. */
    public int @Nullable [] dates(String dimension) {
        return dates.get(dimension);
    }

    /** The day being shown, or {@link #LIVE}. */
    public int day() {
        return viewDay;
    }

    /** True while a past day of {@code dimension} is being shown. */
    public boolean showing(String dimension) {
        return viewDay != LIVE && viewDimension.equals(dimension);
    }

    /** Shows {@code day} of {@code dimension} ({@link #LIVE} for now); a change drops the tiles held for the old view. */
    public void view(String dimension, int day) {
        if (day == viewDay && dimension.equals(viewDimension)) {
            return;
        }
        viewDimension = dimension;
        viewDay = day;
        dropTiles();
    }

    public @Nullable Tile tile(int lod, int tx, int tz) {
        return tiles.get(TileKey.tile(lod, tx, tz));
    }

    public long etag(int lod, int tx, int tz) {
        Long e = etags.get(TileKey.tile(lod, tx, tz));
        return e == null ? 0L : e;
    }

    public int heldTiles() {
        return tiles.size();
    }

    /**
     * True when tile {@code key} should be asked for now: not held, and not asked within {@link #ASK_AGAIN_MS}. Marks it
     * asked when true.
     */
    public boolean shouldAsk(long key, long nowMs) {
        if (tiles.containsKey(key)) {
            return false;
        }
        Long at = asked.get(key);
        if (at != null && nowMs - at < ASK_AGAIN_MS) {
            return false;
        }
        asked.remove(key);
        asked.put(key, nowMs);
        while (asked.size() > MAX_TILES * 4) {
            Iterator<Long> it = asked.keySet().iterator();
            it.next();
            it.remove();
        }
        return true;
    }

    // --- from the server ---------------------------------------------------------------------------------------

    public void dates(Payloads.HistoryDates p) {
        int[] d = p.epochDays().clone();
        java.util.Arrays.sort(d);
        dates.put(p.dimension(), d);
        version++;
    }

    /** One history tile; kept only when it is for the day and dimension being shown. */
    public void accept(Payloads.HistoryTile p) {
        if (viewDay == LIVE || p.epochDay() != viewDay || !p.dimension().equals(viewDimension)) {
            return; // an answer for a view the player already left
        }
        long key = TileKey.tile(p.lod(), p.tx(), p.tz());
        if (p.data().length == 0) {
            return; // unchanged: the held copy stands
        }
        try {
            Tile t = TileCodec.decode(p.data());
            tiles.put(key, t);
            etags.put(key, p.etag());
            asked.remove(key);
            while (tiles.size() > MAX_TILES) {
                Long eldest = tiles.keySet().iterator().next();
                tiles.remove(eldest);
                etags.remove(eldest);
            }
            tileVersion++;
        } catch (TileCorruptException e) {
            // a malformed tile is dropped; nothing else happens
        }
    }

    /** A hello: with time-lapse off everything goes and the map shows now. */
    public void hello(PolicySnapshot policy) {
        if (!policy.timelapse()) {
            clear();
        }
    }

    private void dropTiles() {
        tiles.clear();
        etags.clear();
        asked.clear();
        tileVersion++;
    }

    /** Everything goes (disconnect, policy off). */
    public void clear() {
        dates.clear();
        viewDimension = "";
        viewDay = LIVE;
        dropTiles();
        version++;
    }
}

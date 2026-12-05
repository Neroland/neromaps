package za.co.neroland.neromaps.server.tiles;

import java.util.Arrays;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.tile.TileCodec;
import za.co.neroland.neromaps.tile.TileCorruptException;

/**
 * The pure rules of time-lapse: when a changed terrain tile keeps its previous look as a snapshot, how a snapshot is
 * dated, and which snapshot answers "how did this tile look on day D". Days are UTC epoch days (a date, never a time of
 * day). A snapshot stamped D holds the tile as it looked up to D: it is the stored tile that a change on day D replaced.
 */
public final class HistoryRules {

    /** "No snapshot yet". */
    public static final int NONE = Integer.MIN_VALUE;
    public static final long DAY_MILLIS = 86_400_000L;
    /** Snapshot days one dates answer lists (the newest). */
    public static final int MAX_DATES = 512;

    private HistoryRules() {
    }

    /** The UTC epoch day of a wall-clock instant. */
    public static int epochDay(long millis) {
        return (int) Math.floorDiv(millis, DAY_MILLIS);
    }

    /** True when a tile whose newest snapshot is {@code newestDay} ({@link #NONE} for none) may take another today. */
    public static boolean due(int newestDay, int today, int intervalDays) {
        return newestDay == NONE || (long) today - newestDay >= Math.max(1, intervalDays);
    }

    /**
     * True when a write of {@code next} over {@code previous} keeps {@code previous} as a snapshot: there was a stored
     * tile, its content differs from the new one, and the tile's newest snapshot is old enough (or absent). A previous
     * tile whose header cannot be read is never kept.
     */
    public static boolean keep(byte @Nullable [] previous, byte[] next, int newestDay, int today, int intervalDays) {
        return keep(previous, next, newestDay, today, intervalDays, false);
    }

    /**
     * {@link #keep(byte[], byte[], int, int, int)}, and also never when {@code previousWrittenToday}: the stored look
     * was itself written today, so it shows today and not an earlier day (a tile's first capture filling in as players
     * explore, or a second change on the same day). Only a look that lasted into a new day becomes a snapshot.
     */
    public static boolean keep(byte @Nullable [] previous, byte[] next, int newestDay, int today, int intervalDays,
            boolean previousWrittenToday) {
        if (previous == null || previousWrittenToday || !due(newestDay, today, intervalDays)) {
            return false;
        }
        try {
            if (TileCodec.contentHash(previous) == TileCodec.contentHash(next)) {
                return false;
            }
        } catch (TileCorruptException e) {
            return false;
        }
        return !Arrays.equals(previous, next);
    }

    /**
     * The index into {@code sortedDays} (ascending) of the snapshot that shows a tile as it looked on {@code day}: the
     * oldest snapshot stamped on or after it. -1 means no snapshot is that late, so the live tile answers.
     */
    public static int asOf(int[] sortedDays, int day) {
        int lo = 0;
        int hi = sortedDays.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (sortedDays[mid] < day) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo < sortedDays.length ? lo : -1;
    }

    /** The newest {@code max} entries of an ascending array, still ascending. */
    public static int[] newest(int[] ascending, int max) {
        int n = Math.min(Math.max(0, max), ascending.length);
        return Arrays.copyOfRange(ascending, ascending.length - n, ascending.length);
    }

    /** Highest level of detail history is served at (the live shared-tile path's cap, {@link TileService#MAX_LOD}). */
    public static final int MAX_LOD = 2;

    /**
     * The checks every history tile request passes before any work: the timelapse policy is on, the client speaks
     * protocol 2, the level of detail is served, and the day is a real date not in the future.
     */
    public static boolean acceptTiles(boolean timelapse, int protocol, int lod, int day, int today) {
        return timelapse && protocol >= 2 && lod >= 0 && lod <= MAX_LOD && validDay(day, today);
    }

    /**
     * True when {@code day} is a day a client may ask about: not before 1970 and not after tomorrow (a client clock a
     * little ahead still gets the live map).
     */
    public static boolean validDay(int day, int today) {
        return day >= 0 && (long) day <= (long) today + 1;
    }
}

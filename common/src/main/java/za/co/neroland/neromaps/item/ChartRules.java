package za.co.neroland.neromaps.item;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.store.ExploredMap;
import za.co.neroland.neromaps.store.Waypoint;
import za.co.neroland.neromaps.text.NameFilter;

/**
 * The Chart's rules (pure, tested): what the Cartography Desk may draw onto a chart and what reading one does.
 *
 * <ul>
 *   <li><b>Drawing</b> copies only the drawer's <b>own</b> explored chunks inside a 32 x 32-chunk square centred on
 *       the drawer's chunk ({@link #draw}); never another player's granted map and never the public map. The mark, if
 *       any, is one of the drawer's own waypoints inside that square ({@link #markCandidates}).</li>
 *   <li><b>Reading</b> marks every covered chunk explored in the reader's own map and adds the mark as an ordinary
 *       waypoint. Reading the same chart twice changes nothing the second time: chunks already explored are not
 *       counted, and a mark that is already one of the reader's waypoints (same dimension and block column) is not
 *       added again. A full waypoint list refuses the mark and says so, and the coverage still applies.</li>
 * </ul>
 */
public final class ChartRules {

    /** Ticks between two reads by one player (2 seconds). */
    public static final int COOLDOWN_TICKS = 40;
    /** Paper a chart costs at the desk (the desk's one-paper convention). */
    public static final int PAPER_COST = 1;

    /** What a read did overall. */
    public enum Outcome {
        /** The {@code charts} policy is off. */
        LOCKED,
        /** The stack does not parse. */
        UNREADABLE,
        /** The chart's dimension does not exist on this server. */
        UNKNOWN_DIMENSION,
        /** The chart was read (the counts say what changed). */
        READ
    }

    /** What happened to the chart's mark. */
    public enum MarkOutcome {
        /** The chart has no mark. */
        NONE,
        /** The mark became a new waypoint. */
        ADDED,
        /** The reader already has a waypoint at the mark. */
        ALREADY,
        /** The reader's waypoint list is full; the mark was skipped. */
        LIMIT,
        /** The waypoint was refused (the name filter or a server check). */
        REFUSED
    }

    /** Marks one chunk explored; true when it was new. */
    @FunctionalInterface
    public interface ChunkMarker {
        boolean mark(int chunkX, int chunkZ);
    }

    private ChartRules() {
    }

    /** The north-west chunk of the square centred on {@code centreChunk}. */
    public static int origin(int centreChunk) {
        long o = (long) centreChunk - ChartData.SIDE / 2;
        return (int) Math.max(-ChartData.MAX_CHUNK, Math.min(ChartData.MAX_CHUNK, o));
    }

    /**
     * Draws a chart from the drawer's <b>own</b> explored map: the square centred on {@code (centreCx, centreCz)},
     * every chunk the drawer explored in {@code dimension}, and the optional mark. Pass only the drawer's own
     * {@link ExploredMap}, never a granted or public one.
     */
    public static ChartData draw(ExploredMap own, String dimension, int centreCx, int centreCz,
            ChartData.@Nullable Mark mark) {
        int ox = origin(centreCx);
        int oz = origin(centreCz);
        long[] cover = new long[ChartData.WORDS];
        for (int dz = 0; dz < ChartData.SIDE; dz++) {
            for (int dx = 0; dx < ChartData.SIDE; dx++) {
                if (own.isExplored(dimension, ox + dx, oz + dz)) {
                    int b = dz * ChartData.SIDE + dx;
                    cover[b >>> 6] |= 1L << (b & 63);
                }
            }
        }
        ChartData out = ChartData.of(dimension, ox, oz, cover, null);
        if (mark != null && out.inSquare(mark.x(), mark.z())) {
            out = ChartData.of(dimension, ox, oz, cover, mark);
        }
        return out;
    }

    /** The drawer's own waypoints that may mark a chart of the square centred on the chunk: same dimension, inside. */
    public static List<Waypoint> markCandidates(List<Waypoint> own, String dimension, int centreCx, int centreCz) {
        ChartData square = ChartData.of(dimension, origin(centreCx), origin(centreCz), null, null);
        List<Waypoint> out = new ArrayList<>();
        for (Waypoint w : own) {
            if (w.dimension().equals(dimension) && square.inSquare(w.x(), w.z())) {
                out.add(w);
            }
        }
        return out;
    }

    /** The mark a waypoint puts on a chart: its block position and its name as player text (shown literally). */
    public static ChartData.@Nullable Mark markOf(Waypoint w) {
        String label = NameFilter.clean(w.name(), NameFilter.MAX_NAME);
        if (label.isEmpty()) {
            return null;
        }
        return new ChartData.Mark(w.x(), OptionalInt.of(clampY(w.y())), w.z(), label, false);
    }

    private static int clampY(int y) {
        return Math.max(ChartData.MIN_Y, Math.min(ChartData.MAX_Y, y));
    }

    /** Covered chunks the reader has not explored yet. */
    public static int newChunks(ChartData chart, ExploredMap own) {
        int[] n = {0};
        chart.forEachChunk((cx, cz) -> {
            if (!own.isExplored(chart.dimension(), cx, cz)) {
                n[0]++;
            }
        });
        return n[0];
    }

    /** Applies the coverage through {@code marker}; returns how many chunks were new. */
    public static int applyCoverage(ChartData chart, ChunkMarker marker) {
        int[] n = {0};
        chart.forEachChunk((cx, cz) -> {
            if (marker.mark(cx, cz)) {
                n[0]++;
            }
        });
        return n[0];
    }

    /** True when one of {@code own} already sits on the mark (same dimension and block column; height if given). */
    public static boolean alreadyMarked(List<Waypoint> own, String dimension, ChartData.Mark mark) {
        for (Waypoint w : own) {
            if (w.dimension().equals(dimension) && w.x() == mark.x() && w.z() == mark.z()
                    && (mark.y().isEmpty() || mark.y().getAsInt() == w.y())) {
                return true;
            }
        }
        return false;
    }

    /** What to do with the mark before trying to store it. */
    public static MarkOutcome markPlan(ChartData chart, List<Waypoint> own, int limit) {
        ChartData.Mark m = chart.mark();
        if (m == null) {
            return MarkOutcome.NONE;
        }
        if (alreadyMarked(own, chart.dimension(), m)) {
            return MarkOutcome.ALREADY;
        }
        return own.size() >= limit ? MarkOutcome.LIMIT : MarkOutcome.ADDED;
    }

    /**
     * The waypoint name for a mark: a player's text as it is, or a mod's translation resolved by the server
     * ({@code resolved}, the language lookup); both cleaned by {@link NameFilter}. A translation that resolves to
     * nothing falls back to the key's last segment.
     */
    public static String waypointName(ChartData.Mark mark, @Nullable String resolved) {
        if (!mark.translated()) {
            return NameFilter.clean(mark.label(), NameFilter.MAX_NAME);
        }
        String name = resolved == null ? "" : NameFilter.clean(resolved, NameFilter.MAX_NAME);
        if (name.isEmpty() || name.equals(mark.label())) {
            String key = mark.label();
            String last = key.substring(key.lastIndexOf('.') + 1).replace('_', ' ');
            name = NameFilter.clean(last, NameFilter.MAX_NAME);
        }
        return name;
    }
}

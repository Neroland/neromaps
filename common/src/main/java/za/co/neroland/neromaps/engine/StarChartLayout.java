package za.co.neroland.neromaps.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import za.co.neroland.neromaps.network.Payloads;

/**
 * Where the Star Chart draws each body of a system (pure, tested, deterministic: the same chart always lays out the
 * same way). Chart units are GUI pixels at zoom 1, with the root at the origin.
 * <ul>
 *   <li>The root is the first body with no known parent, a star when there is one. Any other parentless body orbits
 *       the root like a child, so a chart with several roots still draws as one system. A parent chain that loops is
 *       broken at the body that closes it (it becomes a root).</li>
 *   <li>A body's children sit on rings around it, one ring per distinct {@code orbit} value (lowest innermost). Ring
 *       radii grow by the extents of the rings either side plus a gap, and a crowded ring is widened until its bodies'
 *       extents never touch, so no two bodies overlap however many share a parent. Moons are simply the children of a
 *       child, on its own small rings.</li>
 *   <li>Each body's angle on its ring is fixed by its id (a hash), siblings sharing a ring are spread evenly from
 *       there. With {@code animate} on everything drifts slowly about its parent, inner rings faster.</li>
 * </ul>
 * MapBody carries no colour: the screen colours by kind. MapBody carries no card reference either, so hovering shows
 * name, kind and visited only.
 */
public final class StarChartLayout {

    /** {@code MapBody.Kind} ordinals. */
    public static final int STAR = 0;
    public static final int PLANET = 1;
    public static final int MOON = 2;
    public static final int STATION = 3;
    public static final int OTHER = 4;

    /** Gap between rings around the root, chart units. */
    public static final double ROOT_GAP = 14;
    /** Gap between rings around any other body, chart units. */
    public static final double MOON_GAP = 4;
    /** Radians a second of drift for a ring of radius 100 (scaled by 1/sqrt(radius / 100)). */
    public static final double DRIFT = 0.02;
    /** Least and most zoom. */
    public static final double MIN_ZOOM = 0.125;
    public static final double MAX_ZOOM = 4;

    private final List<Payloads.Body> bodies;
    private final int[] parent;
    private final double[] ring;
    private final double[] angle;
    private final double[] radius;
    private final double[] extent;
    private final int[] depth;
    private final int root;
    private final Map<String, Integer> index = new HashMap<>();

    private StarChartLayout(List<Payloads.Body> bodies) {
        this.bodies = List.copyOf(bodies);
        int n = this.bodies.size();
        parent = new int[n];
        ring = new double[n];
        angle = new double[n];
        radius = new double[n];
        extent = new double[n];
        depth = new int[n];
        for (int i = 0; i < n; i++) {
            index.putIfAbsent(this.bodies.get(i).id(), i);
        }
        for (int i = 0; i < n; i++) {
            Payloads.Body b = this.bodies.get(i);
            Integer p = b.parent().isEmpty() ? null : index.get(b.parent());
            parent[i] = p == null || p == i ? -1 : p;
            radius[i] = bodyRadius(b.kind(), b.size());
        }
        // break loops: walk each chain; a body met twice closes a loop and becomes a root
        for (int i = 0; i < n; i++) {
            boolean[] seen = new boolean[n];
            int at = i;
            while (at >= 0) {
                if (seen[at]) {
                    parent[at] = -1;
                    break;
                }
                seen[at] = true;
                at = parent[at];
            }
        }
        int r = -1;
        for (int i = 0; i < n; i++) {
            if (parent[i] < 0 && (r < 0 || this.bodies.get(i).kind() == STAR && this.bodies.get(r).kind() != STAR)) {
                r = i;
            }
        }
        root = r;
        for (int i = 0; i < n; i++) {
            if (parent[i] < 0 && i != root) {
                parent[i] = root; // a second system centre orbits the first
            }
        }
        List<List<Integer>> children = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            children.add(new ArrayList<>());
        }
        for (int i = 0; i < n; i++) {
            if (parent[i] >= 0) {
                children.get(parent[i]).add(i);
            }
        }
        if (root >= 0) {
            place(root, children, 0);
        }
    }

    /** Lays out a chart. */
    public static StarChartLayout of(List<Payloads.Body> bodies) {
        return new StarChartLayout(bodies);
    }

    /** The colour a kind is drawn in (MapBody has no colour of its own). */
    public static int kindColour(int kind) {
        return switch (kind) {
            case STAR -> 0xFFFFD166;
            case PLANET -> 0xFF6EC1E4;
            case MOON -> 0xFFB8BEC6;
            case STATION -> 0xFF7C8CFF;
            default -> 0xFFC792EA;
        };
    }

    /** A kind's colour dimmed for a body not yet visited (40 % brightness, 70 % alpha). */
    public static int dimmed(int argb) {
        int r = ((argb >> 16) & 0xFF) * 2 / 5;
        int g = ((argb >> 8) & 0xFF) * 2 / 5;
        int b = (argb & 0xFF) * 2 / 5;
        int a = ((argb >>> 24) * 7) / 10;
        return a << 24 | r << 16 | g << 8 | b;
    }

    /** The lang key of a kind's name. */
    public static String kindKey(int kind) {
        return "gui.neromaps.starchart.kind." + switch (kind) {
            case STAR -> "star";
            case PLANET -> "planet";
            case MOON -> "moon";
            case STATION -> "station";
            default -> "other";
        };
    }

    /** A body's drawn radius by kind and size (1..16), chart units. */
    public static double bodyRadius(int kind, int size) {
        int s = Math.max(1, Math.min(16, size));
        return switch (kind) {
            case STAR -> 8 + s;
            case STATION -> 3 + s * 0.25;
            case MOON -> 2 + s * 0.5;
            default -> 3 + s * 0.75;
        };
    }

    /** Fills ring radii and angles of {@code node}'s subtree; returns its extent. */
    private double place(int node, List<List<Integer>> children, int d) {
        depth[node] = d;
        List<Integer> kids = children.get(node);
        if (kids.isEmpty()) {
            extent[node] = radius[node];
            return extent[node];
        }
        for (int k : kids) {
            place(k, children, d + 1);
        }
        // group by orbit slot, lowest innermost; inside a slot by id
        List<Integer> sorted = new ArrayList<>(kids);
        sorted.sort(Comparator.<Integer>comparingInt(k -> bodies.get(k).orbit())
                .thenComparing(k -> bodies.get(k).id()));
        double gap = d == 0 ? ROOT_GAP : MOON_GAP;
        double prevRadius = 0;
        double prevExt = radius[node];
        int i = 0;
        while (i < sorted.size()) {
            int orbit = bodies.get(sorted.get(i)).orbit();
            int j = i;
            double ext = 0;
            while (j < sorted.size() && bodies.get(sorted.get(j)).orbit() == orbit) {
                ext = Math.max(ext, extent[sorted.get(j)]);
                j++;
            }
            int count = j - i;
            double r = prevRadius + prevExt + ext + gap;
            if (count > 1) {
                // siblings on one ring: the chord between neighbours must clear both extents and the gap
                r = Math.max(r, (2 * ext + gap) / (2 * Math.sin(Math.PI / count)));
            }
            double start = hashAngle(bodies.get(sorted.get(i)).id());
            for (int k = i; k < j; k++) {
                int b = sorted.get(k);
                ring[b] = r;
                angle[b] = start + (k - i) * 2 * Math.PI / count;
            }
            prevRadius = r;
            prevExt = ext;
            i = j;
        }
        extent[node] = prevRadius + prevExt;
        return extent[node];
    }

    /** A fixed angle for an id (radians, 0..2pi). */
    static double hashAngle(String id) {
        int h = 0x811C9DC5;
        for (int i = 0; i < id.length(); i++) {
            h ^= id.charAt(i);
            h *= 0x01000193;
        }
        return (h & 0xFFFFFF) / (double) 0x1000000 * 2 * Math.PI;
    }

    public int size() {
        return bodies.size();
    }

    public Payloads.Body body(int i) {
        return bodies.get(i);
    }

    /** The index of a body id, or -1. */
    public int indexOf(String id) {
        Integer i = index.get(id);
        return i == null ? -1 : i;
    }

    /** The root's index, or -1 for an empty chart. */
    public int root() {
        return root;
    }

    /** A body's parent index (-1 for the root). */
    public int parent(int i) {
        return parent[i];
    }

    /** The radius of the ring a body sits on about its parent (0 for the root). */
    public double ringRadius(int i) {
        return ring[i];
    }

    /** A body's drawn radius. */
    public double radius(int i) {
        return radius[i];
    }

    /** How deep a body sits (root 0, its children 1, moons 2, ...). */
    public int depth(int i) {
        return depth[i];
    }

    /** The whole system's radius about the root (0 for an empty chart). */
    public double extent() {
        return root < 0 ? 0 : extent[root];
    }

    /** A body's angle about its parent at {@code seconds} (drifting only with {@code animate}). */
    public double angle(int i, double seconds, boolean animate) {
        if (!animate || ring[i] <= 0) {
            return angle[i];
        }
        return angle[i] + seconds * DRIFT / Math.sqrt(Math.max(1, ring[i]) / 100.0);
    }

    /**
     * Every body's position (chart units, root at the origin) into {@code out} ({@code x, y} pairs; at least
     * {@code 2 * size()} long).
     */
    public void positions(double seconds, boolean animate, double[] out) {
        int n = bodies.size();
        boolean[] done = new boolean[n];
        for (int i = 0; i < n; i++) {
            position(i, seconds, animate, out, done);
        }
    }

    private void position(int i, double seconds, boolean animate, double[] out, boolean[] done) {
        if (done[i]) {
            return;
        }
        int p = parent[i];
        double px = 0;
        double py = 0;
        if (p >= 0) {
            position(p, seconds, animate, out, done);
            px = out[p * 2];
            py = out[p * 2 + 1];
        }
        double a = angle(i, seconds, animate);
        out[i * 2] = px + Math.cos(a) * ring[i];
        out[i * 2 + 1] = py + Math.sin(a) * ring[i];
        done[i] = true;
    }

    /**
     * The body under a chart point (the nearest whose disc, widened by {@code slack}, contains it), or -1. Moons and
     * stations win over the planet they sit by when both are hit.
     */
    public int hit(double[] pos, double x, double y, double slack) {
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < bodies.size(); i++) {
            double dx = pos[i * 2] - x;
            double dy = pos[i * 2 + 1] - y;
            double d = Math.sqrt(dx * dx + dy * dy);
            double reach = radius[i] + slack;
            if (d <= reach) {
                double score = d / reach - depth[i] * 0.01;
                if (score < bestD) {
                    bestD = score;
                    best = i;
                }
            }
        }
        return best;
    }

    /** The zoom that fits the whole system in a view of {@code halfW x halfH} (clamped to the zoom range). */
    public double fitZoom(double halfW, double halfH) {
        double e = Math.max(1, extent());
        return clampZoom(Math.min(halfW, halfH) / (e + 8));
    }

    public static double clampZoom(double z) {
        return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, z));
    }

    /** Clamps a pan centre so the system never leaves the view: within the extent of the root on each axis. */
    public double clampPan(double v) {
        double e = extent();
        return Math.max(-e, Math.min(e, v));
    }

    /**
     * True when clicking a body opens the world map there: the body is visited, names a dimension, and the world map
     * can show that dimension ({@code mapped}).
     */
    public static boolean enterable(Payloads.Body b, Predicate<String> mapped) {
        return b.visited() && !b.dimension().isEmpty() && mapped.test(b.dimension());
    }

    /**
     * The body that marks "you are here": the first body naming the player's dimension (a station before a
     * planet, as a station is the more precise place), or -1.
     */
    public int here(String dimension) {
        int best = -1;
        for (int i = 0; i < bodies.size(); i++) {
            Payloads.Body b = bodies.get(i);
            if (!b.dimension().equals(dimension)) {
                continue;
            }
            if (best < 0 || b.kind() == STATION && bodies.get(best).kind() != STATION) {
                best = i;
            }
        }
        return best;
    }
}

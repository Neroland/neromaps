package za.co.neroland.neromaps.engine;

/**
 * Pure geometry for flow lines (Core's {@code MapLine}): the dash pattern and its phase, clipping a polyline to the
 * view, the per-surface caps, the colour of each flow state and the hover hit-test. No game classes, so all of it runs
 * in the plain-JVM tests exactly as on the client, and nothing here allocates: pieces go into a preallocated
 * {@link Pieces} buffer that the caller reuses every frame.
 *
 * <p>Flow states are {@code MapFlow} ordinals: {@link #FLOWING} draws dashes that move from the first point towards the
 * last at a steady screen speed, {@link #IDLE} a plain solid line slightly dimmed, {@link #STALLED} static dashes in the
 * line colour blended towards amber with a slow pulse. With map animations off every line is static (no moving dashes,
 * no pulse). The dash pattern is measured in screen pixels and converted to blocks with the surface's pixels per block,
 * so dashes look the same at every zoom, and it is anchored to the line's first point, so a line scrolled half off the
 * view keeps its pattern.
 */
public final class FlowGeometry {

    /** {@code MapFlow.FLOWING}: goods, power or traffic moving now. */
    public static final int FLOWING = 0;
    /** {@code MapFlow.IDLE}: nothing moving, nothing wrong. */
    public static final int IDLE = 1;
    /** {@code MapFlow.STALLED}: something should move but cannot. */
    public static final int STALLED = 2;

    /** Most pieces (dashes or solid runs) the world map draws per frame. */
    public static final int WORLD_CAP = 4096;
    /** Most pieces the minimap draws per frame. */
    public static final int MINIMAP_CAP = 512;

    /** Dash and gap length, in screen pixels. */
    public static final double DASH_PX = 5;
    public static final double GAP_PX = 4;
    /** How fast a flowing line's dashes travel, in screen pixels per second. */
    public static final double SPEED_PX = 14;
    /** One stalled pulse, in seconds (slow on purpose). */
    public static final double STALL_PULSE_SECONDS = 2.4;
    /** The warning colour a stalled line is blended towards. */
    public static final int AMBER = 0xFFFFB000;
    /** A line with no colour of its own and a layer with none either. */
    public static final int DEFAULT_COLOUR = 0xFFF2F5F8;

    private FlowGeometry() {
    }

    /** A preallocated list of line pieces in block coordinates, each with its colour. */
    public static final class Pieces {
        public final int capacity;
        public final double[] x0;
        public final double[] z0;
        public final double[] x1;
        public final double[] z1;
        public final int[] colour;
        public int count;

        public Pieces(int capacity) {
            this.capacity = capacity;
            this.x0 = new double[capacity];
            this.z0 = new double[capacity];
            this.x1 = new double[capacity];
            this.z1 = new double[capacity];
            this.colour = new int[capacity];
        }

        public void clear() {
            count = 0;
        }

        public boolean full() {
            return count >= capacity;
        }

        /** Adds one piece; false (and nothing added) when the buffer is full. */
        public boolean add(double ax, double az, double bx, double bz, int argb) {
            if (count >= capacity) {
                return false;
            }
            x0[count] = ax;
            z0[count] = az;
            x1[count] = bx;
            z1[count] = bz;
            colour[count] = argb;
            count++;
            return true;
        }
    }

    // --- dash pattern ----------------------------------------------------------------------------------------------

    /** {@code v} wrapped into {@code [0, period)}; 0 for a non-positive period. */
    public static double wrap(double v, double period) {
        if (!(period > 0)) {
            return 0;
        }
        double m = v % period;
        return m < 0 ? m + period : m;
    }

    /** True when a flow state is drawn dashed (flowing and stalled), false for a solid idle line. */
    public static boolean dashed(int flow) {
        return flow != IDLE;
    }

    /**
     * The dash phase, in blocks, of a line in state {@code flow} at {@code seconds} on a surface drawing
     * {@code pixelsPerBlock}: a flowing line's dashes advance by {@link #SPEED_PX} per second; everything else (and
     * everything with {@code animate} off) is still, phase 0. Always in {@code [0, period)}.
     */
    public static double phase(int flow, double seconds, double pixelsPerBlock, boolean animate) {
        if (flow != FLOWING || !animate || !(pixelsPerBlock > 0)) {
            return 0;
        }
        double period = (DASH_PX + GAP_PX) / pixelsPerBlock;
        return wrap(seconds * SPEED_PX / pixelsPerBlock, period);
    }

    /**
     * True when arc length {@code s} along a line falls on a dash of the pattern ({@code dash} on, then {@code gap}
     * off) shifted forward by {@code phase}: as the phase grows the dashes move towards the line's last point.
     */
    public static boolean inDash(double s, double phase, double dash, double gap) {
        return wrap(s - phase, dash + gap) < dash;
    }

    // --- emitting --------------------------------------------------------------------------------------------------

    /**
     * Emits the parts of polyline {@code xz} ({@code x0, z0, x1, z1, ...}, block coordinates; drawn through block
     * centres) that lie inside the box {@code [minX, maxX] x [minZ, maxZ]} (blocks): one piece per visible run when
     * {@code dash <= 0}, else one per visible dash of the pattern ({@code dash} on, {@code gap} off, blocks) shifted by
     * {@code phase} and anchored to the first point. Returns false when {@code out} filled up before the line was done
     * (the caller stops: first come within the view, up to the cap).
     */
    public static boolean emit(int[] xz, double minX, double minZ, double maxX, double maxZ, double dash, double gap,
            double phase, int argb, Pieces out) {
        int n = xz.length / 2;
        double s = 0; // arc length at the start of the current segment
        for (int i = 0; i + 1 < n; i++) {
            double ax = xz[i * 2] + 0.5;
            double az = xz[i * 2 + 1] + 0.5;
            double bx = xz[i * 2 + 2] + 0.5;
            double bz = xz[i * 2 + 3] + 0.5;
            double dx = bx - ax;
            double dz = bz - az;
            double len = Math.sqrt(dx * dx + dz * dz);
            if (len < 1e-9) {
                continue;
            }
            // Liang-Barsky against the box, without an array per segment
            double t0 = 0;
            double t1 = 1;
            boolean visible = true;
            for (int k = 0; k < 4 && visible; k++) {
                double p = k == 0 ? -dx : k == 1 ? dx : k == 2 ? -dz : dz;
                double q = k == 0 ? ax - minX : k == 1 ? maxX - ax : k == 2 ? az - minZ : maxZ - az;
                if (p == 0) {
                    if (q < 0) {
                        visible = false;
                    }
                } else {
                    double r = q / p;
                    if (p < 0) {
                        t0 = Math.max(t0, r);
                    } else {
                        t1 = Math.min(t1, r);
                    }
                }
            }
            if (visible && t0 <= t1) {
                if (!(dash > 0)) {
                    if (!out.add(ax + dx * t0, az + dz * t0, ax + dx * t1, az + dz * t1, argb)) {
                        return false;
                    }
                } else if (!dashes(ax, az, dx, dz, len, s, t0, t1, dash, gap, phase, argb, out)) {
                    return false;
                }
            }
            s += len;
        }
        return true;
    }

    private static boolean dashes(double ax, double az, double dx, double dz, double len, double s, double t0,
            double t1, double dash, double gap, double phase, int argb, Pieces out) {
        double period = dash + Math.max(0, gap);
        double sa = s + t0 * len;
        double sb = s + t1 * len;
        // the dash that covers (or follows) sa: dash k spans [phase + k * period, phase + k * period + dash]
        double k = Math.floor((sa - phase) / period);
        double start = phase + k * period;
        while (start < sb) {
            double ds = Math.max(sa, start);
            double de = Math.min(sb, start + dash);
            if (de > ds) {
                double u0 = (ds - s) / len;
                double u1 = (de - s) / len;
                if (!out.add(ax + dx * u0, az + dz * u0, ax + dx * u1, az + dz * u1, argb)) {
                    return false;
                }
            }
            start += period;
        }
        return true;
    }

    // --- colour ----------------------------------------------------------------------------------------------------

    /** A line's base colour: its own when set (an alpha of 0 reads as opaque), else the fallback. */
    public static int base(int lineArgb, int fallback) {
        if (lineArgb == 0) {
            return fallback == 0 ? DEFAULT_COLOUR : fallback;
        }
        return (lineArgb >>> 24) == 0 ? 0xFF000000 | lineArgb : lineArgb;
    }

    /** {@code a} blended towards {@code b} by {@code t} (0 = a, 1 = b), per channel including alpha. */
    public static int blend(int a, int b, double t) {
        double k = Math.max(0, Math.min(1, t));
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int ca = (a >>> shift) & 0xFF;
            int cb = (b >>> shift) & 0xFF;
            int c = (int) Math.round(ca + (cb - ca) * k);
            out |= (c & 0xFF) << shift;
        }
        return out;
    }

    /** {@code argb} with its alpha scaled by {@code k} (0..1). */
    public static int alpha(int argb, double k) {
        int a = (int) Math.round(((argb >>> 24) & 0xFF) * Math.max(0, Math.min(1, k)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    /**
     * The drawn colour of a line in state {@code flow}: flowing in its base colour, idle dimmed (rgb at 75 %, alpha at
     * 75 %), stalled half-way to {@link #AMBER} with a slow pulse of its alpha between 45 % and 100 % (steady at
     * 100 % with {@code animate} off).
     */
    public static int colour(int flow, int base, double seconds, boolean animate) {
        switch (flow) {
            case IDLE -> {
                int dimmed = blend(base, base & 0xFF000000, 0.25);
                return alpha(dimmed, 0.75);
            }
            case STALLED -> {
                int warm = blend(base, AMBER, 0.5);
                return animate ? alpha(warm, pulse(seconds, STALL_PULSE_SECONDS, 0.45)) : warm;
            }
            default -> {
                return base;
            }
        }
    }

    /** A smooth pulse between {@code floor} and 1 with the given period (1 at time 0). */
    public static double pulse(double seconds, double periodSeconds, double floor) {
        double f = Math.max(0, Math.min(1, floor));
        double c = 0.5 + 0.5 * Math.cos(2 * Math.PI * wrap(seconds, periodSeconds) / periodSeconds);
        return f + (1 - f) * c;
    }

    /** Seconds of a monotonic nanosecond clock, wrapped every hour so a double keeps its precision. */
    public static double seconds(long nanos) {
        return (Math.floorMod(nanos, 3_600_000_000_000L)) / 1e9;
    }

    // --- view and order --------------------------------------------------------------------------------------------

    /** The squared distance from (px, pz) to the box of polyline {@code xz} (0 inside), in blocks. */
    public static double boxDistanceSq(int[] xz, double px, double pz) {
        int n = xz.length / 2;
        if (n == 0) {
            return Double.POSITIVE_INFINITY;
        }
        double minX = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            minX = Math.min(minX, xz[i * 2]);
            maxX = Math.max(maxX, xz[i * 2] + 1);
            minZ = Math.min(minZ, xz[i * 2 + 1]);
            maxZ = Math.max(maxZ, xz[i * 2 + 1] + 1);
        }
        double dx = px < minX ? minX - px : px > maxX ? px - maxX : 0;
        double dz = pz < minZ ? minZ - pz : pz > maxZ ? pz - maxZ : 0;
        return dx * dx + dz * dz;
    }

    /**
     * Sorts the first {@code n} entries of {@code order} so that {@code key[order[i]]} ascends (nearest first). An
     * insertion sort: stable, allocation-free, and quick on the few hundred lines a view holds.
     */
    public static void sortByKey(double[] key, int[] order, int n) {
        for (int i = 1; i < n; i++) {
            int v = order[i];
            double kv = key[v];
            int j = i - 1;
            while (j >= 0 && key[order[j]] > kv) {
                order[j + 1] = order[j];
                j--;
            }
            order[j + 1] = v;
        }
    }

    // --- hover -----------------------------------------------------------------------------------------------------

    /** The distance from (px, pz) to polyline {@code xz} (through block centres), in blocks. */
    public static double distance(int[] xz, double px, double pz) {
        int n = xz.length / 2;
        if (n == 0) {
            return Double.POSITIVE_INFINITY;
        }
        if (n == 1) {
            double dx = xz[0] + 0.5 - px;
            double dz = xz[1] + 0.5 - pz;
            return Math.sqrt(dx * dx + dz * dz);
        }
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i + 1 < n; i++) {
            best = Math.min(best, InkGeometry.segmentDistance(px, pz, xz[i * 2] + 0.5, xz[i * 2 + 1] + 0.5,
                    xz[i * 2 + 2] + 0.5, xz[i * 2 + 3] + 0.5));
        }
        return best;
    }

    /** True when the cursor at (px, pz) (blocks) is within {@code radius} blocks of polyline {@code xz}. */
    public static boolean hits(int[] xz, double px, double pz, double radius) {
        double r = Math.max(0, radius);
        if (boxDistanceSq(xz, px, pz) > (r + 1) * (r + 1)) {
            return false;
        }
        return distance(xz, px, pz) <= r;
    }
}

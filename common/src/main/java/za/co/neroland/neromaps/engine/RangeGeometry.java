package za.co.neroland.neromaps.engine;

/**
 * Pure geometry for the Lifeline (Core's {@code MapRange}): which range to show, the ring around the player, the ring
 * clipped to a round or square minimap, the nearest safe point, the point-of-no-return rule and the colour state. No
 * game classes and no allocation; every output goes into an array the caller owns.
 *
 * <p>A range's reach is the <b>total</b> distance the player can still travel (Core's contract), so the ring is drawn
 * at half the reach: the furthest the player can go from where they stand and still get back. The point of no return
 * is passed when the nearest safe point is further away than the whole remaining reach.
 */
public final class RangeGeometry {

    /** Fixed segment count of a ring (the same on every surface and at every size). */
    public static final int RING_SEGMENTS = 96;
    /** Floats per ring segment in {@link #ring}'s output: x0, y0, x1, y1. */
    public static final int RING_STRIDE = 4;

    /** Colour states. */
    public static final int NORMAL = 0;
    public static final int WARN = 1;
    public static final int NO_RETURN = 2;

    /** The ring's default colour (a calm cyan) when the range names none. */
    public static final int CALM = 0xFF4FD8E8;
    /** At or below the warning distance. */
    public static final int AMBER = 0xFFFFB000;
    /** Past the point of no return. */
    public static final int RED = 0xFFFF4A4A;
    /** One no-return pulse, in seconds. */
    public static final double PULSE_SECONDS = 1.2;

    /** Where a ring lies against a minimap view. */
    public static final int RING_NONE = 0;
    public static final int RING_INSIDE = 1;
    public static final int RING_CROSSING = 2;

    /** What {@link #safeMark} decided. */
    public static final int MARK_INSIDE = 1;
    public static final int MARK_EDGE = 2;

    private static final float[] COS = new float[RING_SEGMENTS + 1];
    private static final float[] SIN = new float[RING_SEGMENTS + 1];

    static {
        for (int i = 0; i <= RING_SEGMENTS; i++) {
            double a = Math.PI * 2 * i / RING_SEGMENTS;
            COS[i] = (float) Math.cos(a);
            SIN[i] = (float) Math.sin(a);
        }
        COS[RING_SEGMENTS] = COS[0];
        SIN[RING_SEGMENTS] = SIN[0];
    }

    private RangeGeometry() {
    }

    /** The ring radius in blocks for a total reach: half of it (there and back). */
    public static double ringRadius(int reachBlocks) {
        return Math.max(0, reachBlocks) * 0.5;
    }

    /**
     * Index of the range to show: the smallest reach among those in {@code dimension} ({@code dims[i]}), first on a
     * tie; -1 when none is in this dimension.
     */
    public static int pick(int[] reach, String[] dims, int n, String dimension) {
        int best = -1;
        for (int i = 0; i < n; i++) {
            if (dimension.equals(dims[i]) && (best < 0 || reach[i] < reach[best])) {
                best = i;
            }
        }
        return best;
    }

    /**
     * The index of the safe point ({@code safe = x0, z0, x1, z1, ...}, block coordinates) nearest to (px, pz), or -1
     * for none. Distances are to the block centre.
     */
    public static int nearestSafe(int[] safe, double px, double pz) {
        int best = -1;
        double bestD = Double.POSITIVE_INFINITY;
        for (int i = 0; i + 1 < safe.length; i += 2) {
            double d = distanceSq(safe[i], safe[i + 1], px, pz);
            if (d < bestD) {
                bestD = d;
                best = i / 2;
            }
        }
        return best;
    }

    /** Distance (blocks) from (px, pz) to the centre of block (x, z). */
    public static double distance(int x, int z, double px, double pz) {
        return Math.sqrt(distanceSq(x, z, px, pz));
    }

    private static double distanceSq(int x, int z, double px, double pz) {
        double dx = x + 0.5 - px;
        double dz = z + 0.5 - pz;
        return dx * dx + dz * dz;
    }

    /** True when the nearest safe point is further than the whole remaining reach; never true without one. */
    public static boolean pastNoReturn(int reachBlocks, double safeDistance) {
        return !Double.isNaN(safeDistance) && safeDistance > Math.max(0, reachBlocks);
    }

    /**
     * The colour state: {@link #NO_RETURN} past the point of no return, else {@link #WARN} at or below the warning
     * distance, else {@link #NORMAL}. {@code safeDistance} is NaN when the range has no safe point.
     */
    public static int state(int reachBlocks, int warnBlocks, double safeDistance) {
        if (pastNoReturn(reachBlocks, safeDistance)) {
            return NO_RETURN;
        }
        return reachBlocks <= warnBlocks ? WARN : NORMAL;
    }

    /**
     * The drawn colour for a state: the range's own colour (calm cyan when it names none) when normal, amber when
     * warning, red when past no return, pulsing between 40 % and full alpha when {@code animate} is on.
     */
    public static int colour(int state, int rangeArgb, double seconds, boolean animate) {
        return switch (state) {
            case WARN -> AMBER;
            case NO_RETURN -> animate ? FlowGeometry.alpha(RED, FlowGeometry.pulse(seconds, PULSE_SECONDS, 0.4)) : RED;
            default -> rangeArgb == 0 ? CALM : (rangeArgb >>> 24) == 0 ? 0xFF000000 | rangeArgb : rangeArgb;
        };
    }

    /**
     * Where a ring of radius {@code r} (pixels) centred on the view's centre lies against a round view of radius
     * {@code limit} or a square of half-side {@code limit}: wholly inside, crossing the square's edge (only a square
     * can be crossed: a centred circle is either in a round view or out of it), or not visible.
     */
    public static int ringPlacement(float r, float limit, boolean round) {
        if (!(r > 0) || !(limit > 0)) {
            return RING_NONE;
        }
        if (r <= limit) {
            return RING_INSIDE;
        }
        if (round) {
            return RING_NONE;
        }
        return r < limit * (float) Math.sqrt(2) ? RING_CROSSING : RING_NONE;
    }

    /**
     * The ring of radius {@code r} (pixels, about the view's centre) as {@link #RING_SEGMENTS} straight segments,
     * each clipped to the view (round radius or square half-side {@code limit}); writes the kept segments into
     * {@code out} as x0, y0, x1, y1 offsets from the centre and returns how many. {@code out} needs
     * {@code RING_SEGMENTS * RING_STRIDE} floats.
     */
    public static int ring(float r, float limit, boolean round, float[] out) {
        int placement = ringPlacement(r, limit, round);
        if (placement == RING_NONE) {
            return 0;
        }
        int n = 0;
        for (int i = 0; i < RING_SEGMENTS; i++) {
            float ax = COS[i] * r;
            float ay = SIN[i] * r;
            float bx = COS[i + 1] * r;
            float by = SIN[i + 1] * r;
            if (placement == RING_INSIDE) {
                int o = n * RING_STRIDE;
                out[o] = ax;
                out[o + 1] = ay;
                out[o + 2] = bx;
                out[o + 3] = by;
                n++;
            } else if (clipSquare(ax, ay, bx, by, limit, out, n * RING_STRIDE)) {
                n++;
            }
        }
        return n;
    }

    /**
     * Clips segment A-B (offsets from the centre) to the square {@code [-h, h]^2}; writes the kept part at
     * {@code out[o..o+3]} and returns true, or false when nothing is left.
     */
    public static boolean clipSquare(float ax, float ay, float bx, float by, float h, float[] out, int o) {
        float dx = bx - ax;
        float dy = by - ay;
        float t0 = 0f;
        float t1 = 1f;
        for (int k = 0; k < 4; k++) {
            float p = k == 0 ? -dx : k == 1 ? dx : k == 2 ? -dy : dy;
            float q = k == 0 ? ax + h : k == 1 ? h - ax : k == 2 ? ay + h : h - ay;
            if (p == 0f) {
                if (q < 0f) {
                    return false;
                }
            } else {
                float t = q / p;
                if (p < 0f) {
                    t0 = Math.max(t0, t);
                } else {
                    t1 = Math.min(t1, t);
                }
            }
        }
        if (t0 > t1) {
            return false;
        }
        out[o] = ax + dx * t0;
        out[o + 1] = ay + dy * t0;
        out[o + 2] = ax + dx * t1;
        out[o + 3] = ay + dy * t1;
        return true;
    }

    /**
     * Where to mark a safe point at screen offset (sx, sy) from the minimap centre: {@link #MARK_INSIDE} at the point
     * itself when it lies within {@code limit} (round radius or square half-side), else {@link #MARK_EDGE} on the rim
     * in its direction. Writes the mark's offset into {@code out[0..1]} and the unit direction from the centre into
     * {@code out[2..3]} (straight up for a point at the centre).
     */
    public static int safeMark(float sx, float sy, float limit, boolean round, float[] out) {
        float len = (float) Math.sqrt(sx * sx + sy * sy);
        float ux = len < 1e-4f ? 0f : sx / len;
        float uy = len < 1e-4f ? -1f : sy / len;
        out[2] = ux;
        out[3] = uy;
        boolean inside = round ? len <= limit : Math.abs(sx) <= limit && Math.abs(sy) <= limit;
        if (inside) {
            out[0] = sx;
            out[1] = sy;
            return MARK_INSIDE;
        }
        float d = limit;
        if (!round) {
            float m = Math.max(Math.abs(ux), Math.abs(uy));
            d = limit / Math.max(1e-4f, m);
        }
        out[0] = ux * d;
        out[1] = uy * d;
        return MARK_EDGE;
    }
}

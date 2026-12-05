package za.co.neroland.neromaps.engine;

import java.util.List;

import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.InkLimits;

/**
 * Pure geometry for map ink: the pen's stroke simplifier and the eraser's hit-test. No game classes, so both run in
 * the plain-JVM tests exactly as on the client.
 */
public final class InkGeometry {

    private InkGeometry() {
    }

    /**
     * Simplifies a drawn polyline ({@code x0, z0, x1, z1, ...}, block coordinates) to at most {@code maxPoints}
     * points. First repeated points go, then Ramer-Douglas-Peucker with {@code tolerance} blocks; while the result is
     * still too long the tolerance doubles. The first and last points are always kept.
     */
    public static int[] simplify(int[] xz, double tolerance, int maxPoints) {
        int[] dedup = dedupe(xz);
        int n = dedup.length / 2;
        int cap = Math.max(2, maxPoints);
        if (n <= 2) {
            return dedup;
        }
        double tol = Math.max(0.0, tolerance);
        int[] out = rdp(dedup, tol);
        int guard = 0;
        while (out.length / 2 > cap && guard++ < 40) {
            tol = tol <= 0 ? 0.5 : tol * 2;
            out = rdp(dedup, tol);
        }
        if (out.length / 2 > cap) {
            out = decimate(out, cap);
        }
        return out;
    }

    /** Drops consecutive repeats (a held mouse yields many of them) and a trailing odd value. */
    static int[] dedupe(int[] xz) {
        if (xz == null || xz.length < 2) {
            return new int[0];
        }
        int n = xz.length / 2;
        int[] tmp = new int[n * 2];
        int k = 0;
        for (int i = 0; i < n; i++) {
            int x = xz[i * 2];
            int z = xz[i * 2 + 1];
            if (k > 0 && tmp[k - 2] == x && tmp[k - 1] == z) {
                continue;
            }
            tmp[k++] = x;
            tmp[k++] = z;
        }
        return java.util.Arrays.copyOf(tmp, k);
    }

    private static int[] rdp(int[] xz, double tol) {
        int n = xz.length / 2;
        boolean[] keep = new boolean[n];
        keep[0] = true;
        keep[n - 1] = true;
        // iterative stack of (from, to) ranges, so a long stroke never recurses deeply
        int[] stack = new int[n * 2 + 4];
        int sp = 0;
        stack[sp++] = 0;
        stack[sp++] = n - 1;
        while (sp > 0) {
            int to = stack[--sp];
            int from = stack[--sp];
            if (to - from < 2) {
                continue;
            }
            double best = -1;
            int idx = -1;
            for (int i = from + 1; i < to; i++) {
                double d = segmentDistance(xz[i * 2], xz[i * 2 + 1], xz[from * 2], xz[from * 2 + 1], xz[to * 2],
                        xz[to * 2 + 1]);
                if (d > best) {
                    best = d;
                    idx = i;
                }
            }
            if (idx >= 0 && best > tol) {
                keep[idx] = true;
                if (sp + 4 > stack.length) {
                    stack = java.util.Arrays.copyOf(stack, stack.length * 2);
                }
                stack[sp++] = from;
                stack[sp++] = idx;
                stack[sp++] = idx;
                stack[sp++] = to;
            }
        }
        int count = 0;
        for (boolean b : keep) {
            if (b) {
                count++;
            }
        }
        int[] out = new int[count * 2];
        int k = 0;
        for (int i = 0; i < n; i++) {
            if (keep[i]) {
                out[k++] = xz[i * 2];
                out[k++] = xz[i * 2 + 1];
            }
        }
        return out;
    }

    /** Keeps {@code cap} evenly spaced points, first and last included. */
    static int[] decimate(int[] xz, int cap) {
        int n = xz.length / 2;
        if (n <= cap) {
            return xz;
        }
        int[] out = new int[cap * 2];
        for (int i = 0; i < cap; i++) {
            int src = (int) Math.round((double) i * (n - 1) / (cap - 1));
            out[i * 2] = xz[src * 2];
            out[i * 2 + 1] = xz[src * 2 + 1];
        }
        return out;
    }

    /** Distance from point P to segment AB, in blocks. */
    public static double segmentDistance(double px, double pz, double ax, double az, double bx, double bz) {
        double dx = bx - ax;
        double dz = bz - az;
        double len = dx * dx + dz * dz;
        double t = len == 0 ? 0 : ((px - ax) * dx + (pz - az) * dz) / len;
        t = Math.max(0, Math.min(1, t));
        double cx = ax + t * dx - px;
        double cz = az + t * dz - pz;
        return Math.sqrt(cx * cx + cz * cz);
    }

    /** True when (px, pz) lies inside the closed polygon of {@code item}'s points (even-odd rule). */
    public static boolean inside(InkItem item, double px, double pz) {
        int n = item.pointCount();
        boolean in = false;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            double xi = item.x(i) + 0.5;
            double zi = item.z(i) + 0.5;
            double xj = item.x(j) + 0.5;
            double zj = item.z(j) + 0.5;
            if ((zi > pz) != (zj > pz) && px < (xj - xi) * (pz - zi) / (zj - zi) + xi) {
                in = !in;
            }
        }
        return in;
    }

    /**
     * True when the eraser at block position (px, pz) with a reach of {@code radius} blocks touches {@code item}: near
     * a stroke's line or a zone's outline, inside a zone, or near a note's point. Points are block corners plus a
     * half, so a click on a block hits the ink drawn through it.
     */
    public static boolean hits(InkItem item, double px, double pz, double radius) {
        int n = item.pointCount();
        if (n == 0) {
            return false;
        }
        double r = Math.max(0, radius) + (item.kind() == InkItem.Kind.STROKE ? item.width() * 0.5 : 0);
        if (n == 1) {
            double dx = item.x(0) + 0.5 - px;
            double dz = item.z(0) + 0.5 - pz;
            return dx * dx + dz * dz <= r * r;
        }
        int segments = item.kind() == InkItem.Kind.ZONE ? n : n - 1;
        for (int i = 0; i < segments; i++) {
            int j = (i + 1) % n;
            if (segmentDistance(px, pz, item.x(i) + 0.5, item.z(i) + 0.5, item.x(j) + 0.5, item.z(j) + 0.5) <= r) {
                return true;
            }
        }
        return item.kind() == InkItem.Kind.ZONE && inside(item, px, pz);
    }

    /** The index of the topmost (last drawn) item the eraser touches, or -1. */
    public static int hitIndex(List<InkItem> items, double px, double pz, double radius) {
        for (int i = items.size() - 1; i >= 0; i--) {
            if (hits(items.get(i), px, pz, radius)) {
                return i;
            }
        }
        return -1;
    }

    /** The simplifier tolerance (blocks) for a pen stroke drawn at {@code blocksPerPixel}: about one screen pixel. */
    public static double toleranceFor(double blocksPerPixel) {
        return Math.max(0.5, Math.min(64, blocksPerPixel));
    }

    /** {@link #simplify} with the pen's cap. */
    public static int[] simplifyStroke(int[] xz, double blocksPerPixel) {
        return simplify(xz, toleranceFor(blocksPerPixel), InkLimits.MAX_POINTS);
    }
}

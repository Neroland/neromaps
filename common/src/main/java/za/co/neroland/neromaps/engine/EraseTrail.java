package za.co.neroland.neromaps.engine;

import java.util.List;

import za.co.neroland.neromaps.store.InkItem;

/**
 * Where the eraser has been while it is dragged, so a drag removes every ink item it touches even though only one
 * removal is in flight at a time (each waits for its sheet to come back from the server). Points are block positions
 * with the eraser's reach in blocks at the time; at most {@link #CAPACITY} are kept (the oldest go first). Pure and
 * allocation-free after construction. Client thread only.
 */
public final class EraseTrail {

    /** Points kept at most. */
    public static final int CAPACITY = 128;

    private final double[] xs = new double[CAPACITY];
    private final double[] zs = new double[CAPACITY];
    private final double[] rs = new double[CAPACITY];
    private int count;

    /** Adds the eraser at (x, z) with reach {@code r} blocks; a point within half a reach of the last is skipped. */
    public void add(double x, double z, double r) {
        if (count > 0) {
            double dx = xs[count - 1] - x;
            double dz = zs[count - 1] - z;
            double half = rs[count - 1] * 0.5;
            if (dx * dx + dz * dz <= half * half) {
                return;
            }
        }
        if (count == CAPACITY) {
            System.arraycopy(xs, 1, xs, 0, CAPACITY - 1);
            System.arraycopy(zs, 1, zs, 0, CAPACITY - 1);
            System.arraycopy(rs, 1, rs, 0, CAPACITY - 1);
            count--;
        }
        xs[count] = x;
        zs[count] = z;
        rs[count] = r;
        count++;
    }

    /**
     * The index in {@code items} of the next item the trail touches (oldest point first, topmost item at a point), or
     * -1 when it touches none, in which case the trail is emptied. Points before the one that hit are dropped; that
     * point stays, as it may still touch another item once this one is gone.
     */
    public int next(List<InkItem> items) {
        for (int k = 0; k < count; k++) {
            int i = InkGeometry.hitIndex(items, xs[k], zs[k], rs[k]);
            if (i >= 0 && i < items.size()) {
                drop(k);
                return i;
            }
        }
        count = 0;
        return -1;
    }

    private void drop(int k) {
        if (k == 0) {
            return;
        }
        System.arraycopy(xs, k, xs, 0, count - k);
        System.arraycopy(zs, k, zs, 0, count - k);
        System.arraycopy(rs, k, rs, 0, count - k);
        count -= k;
    }

    /** Points waiting. */
    public int size() {
        return count;
    }

    /** Forgets the trail (the eraser lifted, or the tool changed). */
    public void clear() {
        count = 0;
    }
}

package za.co.neroland.neromaps.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Ruin floor plans (pure, tested): which floor of a multi-floor structure a position is on, from the layer areas that
 * carry a height band (Core 1.27.0 {@code MapArea#withHeight}). NeroMaps draws only what a provider sent; nothing here
 * is stored or sent anywhere.
 *
 * <ul>
 *   <li><b>Inside</b>: x/z inside the area's shape and y within its band ({@link #contains}).</li>
 *   <li><b>Cluster</b>: the banded areas of one layer that lie within {@link #CLUSTER_GAP} blocks of each other
 *       (single linkage over their boxes) form one structure ({@link #cluster}).</li>
 *   <li><b>Floors</b>: the cluster's distinct bands, bottom up, where bands that overlap by more than half of the
 *       shorter one count as the same floor ({@link #floors}).</li>
 *   <li><b>Caps</b>: at most {@link #MAX_AREAS} banded areas are considered, nearest first ({@link #nearest}).</li>
 *   <li><b>Hysteresis</b>: the minimap enters indoor mode at once and leaves it only after {@link #LEAVE_MILLIS} outside
 *       every banded area, fading over {@link #FADE_MILLIS} when animations are on ({@link Mode}).</li>
 * </ul>
 *
 * <p>Shapes are the layer item shapes on the wire: 1 rect {@code {x0,z0,x1,z1}} (inclusive blocks), 2 circle
 * {@code {cx,cz,r}}, 3 chunk list {@code {cx,cz,...}}, 4 polygon {@code {x,z,...}}.
 */
public final class FloorPlans {

    /** Most banded areas looked at around a position, nearest first. */
    public static final int MAX_AREAS = 256;
    /** Banded areas of one layer this close (blocks, box to box) belong to the same structure. */
    public static final int CLUSTER_GAP = 96;
    /** Time outside every banded area before the minimap leaves indoor mode. */
    public static final long LEAVE_MILLIS = 2000;
    /** The cross-fade between the normal map and the floor plan, with animations on. */
    public static final long FADE_MILLIS = 250;
    /** How bright the terrain stays under a floor plan. */
    public static final float TERRAIN_DIM = 0.35f;

    public static final int RECT = 1;
    public static final int CIRCLE = 2;
    public static final int CHUNKS = 3;
    public static final int POLYGON = 4;

    private FloorPlans() {
    }

    /**
     * One banded area as the floor-plan maths sees it.
     *
     * @param key    a stable key (layer and id), used to keep the selected floor while the same structure is shown
     * @param colour the layer colour the room is drawn in (ARGB)
     */
    public record Room(String layer, String key, int shape, int[] coords, int minY, int maxY, int colour) {

        public Room {
            coords = coords == null ? new int[0] : coords;
            if (minY > maxY) {
                int t = minY;
                minY = maxY;
                maxY = t;
            }
        }

        /** {minX, minZ, maxX, maxZ} of the shape in blocks (inclusive), or null for a shape without points. */
        public int[] box() {
            return FloorPlans.box(shape, coords);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Room r && r.layer.equals(layer) && r.key.equals(key) && r.shape == shape
                    && Arrays.equals(r.coords, coords) && r.minY == minY && r.maxY == maxY && r.colour == colour;
        }

        @Override
        public int hashCode() {
            return key.hashCode() * 31 + Arrays.hashCode(coords);
        }

        @Override
        public String toString() {
            return "Room[" + key + " y" + minY + ".." + maxY + "]";
        }
    }

    // --- shapes ---------------------------------------------------------------------------------------------------

    /** {minX, minZ, maxX, maxZ} (inclusive blocks) of a shape, or null when it has no points. */
    public static int[] box(int shape, int[] c) {
        switch (shape) {
            case RECT -> {
                if (c.length < 4) {
                    return null;
                }
                return new int[] {Math.min(c[0], c[2]), Math.min(c[1], c[3]), Math.max(c[0], c[2]),
                        Math.max(c[1], c[3])};
            }
            case CIRCLE -> {
                if (c.length < 3) {
                    return null;
                }
                int r = Math.max(0, c[2]);
                return new int[] {c[0] - r, c[1] - r, c[0] + r, c[1] + r};
            }
            case CHUNKS, POLYGON -> {
                if (c.length < 2) {
                    return null;
                }
                int minX = Integer.MAX_VALUE;
                int minZ = Integer.MAX_VALUE;
                int maxX = Integer.MIN_VALUE;
                int maxZ = Integer.MIN_VALUE;
                for (int i = 0; i + 1 < c.length; i += 2) {
                    int x0 = shape == CHUNKS ? c[i] * 16 : c[i];
                    int z0 = shape == CHUNKS ? c[i + 1] * 16 : c[i + 1];
                    int x1 = shape == CHUNKS ? x0 + 15 : x0;
                    int z1 = shape == CHUNKS ? z0 + 15 : z0;
                    minX = Math.min(minX, x0);
                    minZ = Math.min(minZ, z0);
                    maxX = Math.max(maxX, x1);
                    maxZ = Math.max(maxZ, z1);
                }
                return new int[] {minX, minZ, maxX, maxZ};
            }
            default -> {
                return null;
            }
        }
    }

    /**
     * True when the horizontal position {@code (x, z)} (blocks, fractional) is inside the shape. A rect covers its
     * inclusive blocks, a circle the disc around its centre block's middle, a chunk list its chunks, and a polygon the
     * inside of its points (even-odd rule, points at block corners, as the world map draws it).
     */
    public static boolean inside(int shape, int[] c, double x, double z) {
        switch (shape) {
            case RECT -> {
                if (c.length < 4) {
                    return false;
                }
                return x >= Math.min(c[0], c[2]) && x < Math.max(c[0], c[2]) + 1 && z >= Math.min(c[1], c[3])
                        && z < Math.max(c[1], c[3]) + 1;
            }
            case CIRCLE -> {
                if (c.length < 3) {
                    return false;
                }
                double dx = x - (c[0] + 0.5);
                double dz = z - (c[1] + 0.5);
                return dx * dx + dz * dz <= (double) c[2] * c[2];
            }
            case CHUNKS -> {
                int cx = (int) Math.floor(x) >> 4;
                int cz = (int) Math.floor(z) >> 4;
                for (int i = 0; i + 1 < c.length; i += 2) {
                    if (c[i] == cx && c[i + 1] == cz) {
                        return true;
                    }
                }
                return false;
            }
            case POLYGON -> {
                int n = c.length / 2;
                if (n < 3) {
                    return false;
                }
                boolean in = false;
                for (int i = 0, j = n - 1; i < n; j = i++) {
                    double xi = c[i * 2];
                    double zi = c[i * 2 + 1];
                    double xj = c[j * 2];
                    double zj = c[j * 2 + 1];
                    if ((zi > z) != (zj > z) && x < (xj - xi) * (z - zi) / (zj - zi) + xi) {
                        in = !in;
                    }
                }
                return in;
            }
            default -> {
                return false;
            }
        }
    }

    /** True when {@code (x, y, z)} is inside the room: inside its shape and within its band (inclusive blocks). */
    public static boolean contains(Room r, double x, double y, double z) {
        int by = (int) Math.floor(y);
        return by >= r.minY() && by <= r.maxY() && inside(r.shape(), r.coords(), x, z);
    }

    /** Squared horizontal distance from {@code (x, z)} to a room's box (0 inside the box). */
    public static double boxDistanceSq(Room r, double x, double z) {
        int[] b = r.box();
        if (b == null) {
            return Double.MAX_VALUE;
        }
        double dx = x < b[0] ? b[0] - x : x > b[2] + 1 ? x - (b[2] + 1) : 0;
        double dz = z < b[1] ? b[1] - z : z > b[3] + 1 ? z - (b[3] + 1) : 0;
        return dx * dx + dz * dz;
    }

    /** At most {@code cap} rooms, nearest {@code (x, z)} first (by box distance); the input is not changed. */
    public static List<Room> nearest(List<Room> rooms, double x, double z, int cap) {
        List<Room> sorted = new ArrayList<>(rooms);
        sorted.removeIf(r -> r.box() == null);
        sorted.sort((a, b) -> Double.compare(boxDistanceSq(a, x, z), boxDistanceSq(b, x, z)));
        return sorted.size() > cap ? new ArrayList<>(sorted.subList(0, Math.max(0, cap))) : sorted;
    }

    /** Horizontal gap between two rooms' boxes in blocks (0 when they touch or overlap). */
    static long gap(Room a, Room b) {
        int[] p = a.box();
        int[] q = b.box();
        if (p == null || q == null) {
            return Long.MAX_VALUE;
        }
        long dx = Math.max(0, Math.max((long) q[0] - p[2], (long) p[0] - q[2]) - 1);
        long dz = Math.max(0, Math.max((long) q[1] - p[3], (long) p[1] - q[3]) - 1);
        return Math.max(dx, dz);
    }

    /**
     * The structure {@code seed} belongs to: every room of {@code rooms} of the seed's layer reachable from it through
     * rooms at most {@link #CLUSTER_GAP} blocks apart. The seed is always first; the rest keep their input order.
     */
    public static List<Room> cluster(List<Room> rooms, Room seed) {
        List<Room> out = new ArrayList<>();
        out.add(seed);
        boolean[] taken = new boolean[rooms.size()];
        for (int i = 0; i < rooms.size(); i++) {
            if (rooms.get(i) == seed || rooms.get(i).equals(seed)) {
                taken[i] = true;
            }
        }
        for (int head = 0; head < out.size(); head++) {
            Room cur = out.get(head);
            for (int i = 0; i < rooms.size(); i++) {
                Room r = rooms.get(i);
                if (!taken[i] && r.layer().equals(seed.layer()) && gap(cur, r) <= CLUSTER_GAP) {
                    taken[i] = true;
                    out.add(r);
                }
            }
        }
        return out;
    }

    /** {minX, minZ, maxX, maxZ} around every room of a cluster, or null when none has a box. */
    public static int[] clusterBox(List<Room> cluster) {
        int[] out = null;
        for (Room r : cluster) {
            int[] b = r.box();
            if (b == null) {
                continue;
            }
            if (out == null) {
                out = b.clone();
            } else {
                out[0] = Math.min(out[0], b[0]);
                out[1] = Math.min(out[1], b[1]);
                out[2] = Math.max(out[2], b[2]);
                out[3] = Math.max(out[3], b[3]);
            }
        }
        return out;
    }

    /**
     * The floors of a cluster, bottom up, as {minY, maxY} (inclusive). Bands are taken lowest first; a band that
     * overlaps the floor being built by more than half of the shorter of the two joins it (the floor grows to cover
     * both), otherwise it starts the next floor.
     */
    public static List<int[]> floors(List<Room> cluster) {
        List<int[]> bands = new ArrayList<>(cluster.size());
        for (Room r : cluster) {
            bands.add(new int[] {r.minY(), r.maxY()});
        }
        bands.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        List<int[]> floors = new ArrayList<>();
        int[] cur = null;
        for (int[] b : bands) {
            if (cur != null && sameFloor(cur, b)) {
                cur[1] = Math.max(cur[1], b[1]);
                cur[0] = Math.min(cur[0], b[0]);
            } else {
                cur = b.clone();
                floors.add(cur);
            }
        }
        return floors;
    }

    /** True when two bands overlap by more than half of the shorter one (inclusive block counts). */
    public static boolean sameFloor(int[] a, int[] b) {
        long overlap = (long) Math.min(a[1], b[1]) - Math.max(a[0], b[0]) + 1;
        if (overlap <= 0) {
            return false;
        }
        long shorter = Math.min((long) a[1] - a[0] + 1, (long) b[1] - b[0] + 1);
        return overlap * 2 > shorter;
    }

    /** The index (bottom = 0) of the floor a band belongs to, or -1. */
    public static int floorOfBand(List<int[]> floors, int minY, int maxY) {
        int best = -1;
        long bestOverlap = 0;
        for (int i = 0; i < floors.size(); i++) {
            int[] f = floors.get(i);
            long overlap = (long) Math.min(f[1], maxY) - Math.max(f[0], minY) + 1;
            if (overlap > bestOverlap) {
                bestOverlap = overlap;
                best = i;
            }
        }
        return best;
    }

    /** The index (bottom = 0) of the floor holding block height {@code y}, or -1; the highest wins on a tie. */
    public static int floorOfY(List<int[]> floors, double y) {
        int by = (int) Math.floor(y);
        for (int i = floors.size() - 1; i >= 0; i--) {
            int[] f = floors.get(i);
            if (by >= f[0] && by <= f[1]) {
                return i;
            }
        }
        return -1;
    }

    /** The rooms of a cluster on floor {@code floor}. */
    public static List<Room> onFloor(List<Room> cluster, List<int[]> floors, int floor) {
        List<Room> out = new ArrayList<>();
        for (Room r : cluster) {
            if (floorOfBand(floors, r.minY(), r.maxY()) == floor) {
                out.add(r);
            }
        }
        return out;
    }

    /** What a position sees: the structure it is in, its floors and the current one. */
    public record Plan(List<Room> cluster, List<int[]> floors, int floor, Room inside) {

        /** The rooms drawn: those of the current floor. */
        public List<Room> rooms() {
            return onFloor(cluster, floors, floor);
        }
    }

    /**
     * The plan for a position: among the nearest {@link #MAX_AREAS} rooms, the first one containing {@code (x, y, z)}
     * picks the structure (its cluster), and the floor is the one its band belongs to. Null when the position is in
     * no banded area.
     */
    public static Plan plan(List<Room> rooms, double x, double y, double z) {
        List<Room> near = nearest(rooms, x, z, MAX_AREAS);
        for (Room r : near) {
            if (contains(r, x, y, z)) {
                List<Room> cluster = cluster(near, r);
                List<int[]> floors = floors(cluster);
                return new Plan(cluster, floors, floorOfBand(floors, r.minY(), r.maxY()), r);
            }
        }
        return null;
    }

    /**
     * The structure under a horizontal position (the world map's view centre): the cluster of the nearest room whose
     * cluster box holds {@code (x, z)}, or null.
     */
    public static List<Room> clusterAt(List<Room> rooms, double x, double z) {
        List<Room> near = nearest(rooms, x, z, MAX_AREAS);
        for (Room r : near) {
            if (boxDistanceSq(r, x, z) > (double) CLUSTER_GAP * CLUSTER_GAP) {
                break; // nearest first: nothing further can hold the point
            }
            List<Room> c = cluster(near, r);
            int[] b = clusterBox(c);
            if (b != null && x >= b[0] && x < b[2] + 1 && z >= b[1] && z < b[3] + 1) {
                return c;
            }
        }
        return null;
    }

    /** The readout's floor number for {@code floor} (bottom = 1), as {number, of}. */
    public static int[] label(int floor, int count) {
        return new int[] {floor + 1, count};
    }

    /**
     * The minimap's indoor state machine: enters at once when the player is inside a banded area, leaves after
     * {@link #LEAVE_MILLIS} outside every one (so walking through a doorway does not flicker), and reports how far the
     * cross-fade has come. Times are milliseconds from any monotonic clock.
     */
    public static final class Mode {
        private boolean indoor;
        private long lastInside = Long.MIN_VALUE;
        private long changedAt = Long.MIN_VALUE;
        private float from;

        /** Feeds one observation; returns whether the map is in indoor mode afterwards. */
        public boolean update(boolean inside, long now) {
            if (inside) {
                lastInside = now;
                if (!indoor) {
                    switchTo(true, now);
                }
            } else if (indoor && now - lastInside > LEAVE_MILLIS) {
                switchTo(false, now);
            }
            return indoor;
        }

        private void switchTo(boolean in, long now) {
            from = changedAt == Long.MIN_VALUE ? (in ? 0f : 1f) : blendAt(now, true);
            indoor = in;
            changedAt = now;
        }

        public boolean indoor() {
            return indoor;
        }

        /** Forgets everything (dimension change, setting off). */
        public void reset() {
            indoor = false;
            lastInside = Long.MIN_VALUE;
            changedAt = Long.MIN_VALUE;
            from = 0f;
        }

        /**
         * How much of the floor plan shows now: 0 = the normal map, 1 = the floor plan. With animations off it jumps;
         * with them on it moves linearly over {@link #FADE_MILLIS} from wherever the last fade had got to.
         */
        public float blend(long now, boolean animate) {
            return blendAt(now, animate);
        }

        private float blendAt(long now, boolean animate) {
            float target = indoor ? 1f : 0f;
            if (!animate || changedAt == Long.MIN_VALUE) {
                return target;
            }
            float t = Math.max(0f, Math.min(1f, (now - changedAt) / (float) FADE_MILLIS));
            return from + (target - from) * t;
        }
    }
}

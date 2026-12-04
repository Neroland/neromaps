package za.co.neroland.neromaps.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.colour.FieldRamp;
import za.co.neroland.neromaps.network.Payloads;

/**
 * The client's readings of the one selected field (pure, tested; memory only, never written to disk). The world is cut
 * into regions of {@link #REGION_CHUNKS} x {@link #REGION_CHUNKS} chunks (one 512-block square, inside the server's
 * 1024-block request cap); each region holds one value per chunk, NaN where the server sent none. Regions are asked
 * for lazily, nearest the view centre first, at most one request per {@link #GAP_MILLIS} (the server allows about four
 * a second), and asked again after {@link #REFRESH_MILLIS}. An answer is taken only for the request it answers
 * ({@code seq}). Selecting another field or dimension drops everything. At most {@link #MAX_REGIONS} regions are held,
 * least recently used first out. Lookups allocate nothing (the minimap reads it every frame).
 */
public final class FieldRegions {

    /** Chunks per region side. */
    public static final int REGION_CHUNKS = 32;
    /** Blocks per region side. */
    public static final int REGION_BLOCKS = REGION_CHUNKS * 16;
    /** Cells per region. */
    public static final int CELLS = REGION_CHUNKS * REGION_CHUNKS;
    /** Most regions held. */
    public static final int MAX_REGIONS = 96;
    /** Most regions a view may cover before the screen asks the player to zoom in. */
    public static final int MAX_VISIBLE = 64;
    /** A region is asked again after this long. */
    public static final long REFRESH_MILLIS = 30_000L;
    /** A request with no answer is given up after this long and may be asked again. */
    public static final long TIMEOUT_MILLIS = 5_000L;
    /** Least time between two requests. */
    public static final long GAP_MILLIS = 300L;

    /** One region's readings. */
    public static final class Region {
        final int rx;
        final int rz;
        final float[] values = new float[CELLS];
        long fetchedAt = -1;
        long askedAt = -1;
        int askedSeq = -1;
        boolean truncated;
        int version;
        long lastUse;

        Region(int rx, int rz) {
            this.rx = rx;
            this.rz = rz;
            Arrays.fill(values, Float.NaN);
        }

        public int rx() {
            return rx;
        }

        public int rz() {
            return rz;
        }

        /** True once an answer has arrived. */
        public boolean fetched() {
            return fetchedAt >= 0;
        }

        /** Bumped on every answer (texture upload key). */
        public int version() {
            return version;
        }

        public boolean truncated() {
            return truncated;
        }

        /** The value of the chunk at local cell {@code (lx, lz)}, NaN when none. */
        public float value(int lx, int lz) {
            return values[lz * REGION_CHUNKS + lx];
        }

        float[] values() {
            return values;
        }
    }

    private String field = "";
    private String dimension = "";
    private final LongObjMap<Region> regions = new LongObjMap<>(128);
    private final ArrayList<Region> held = new ArrayList<>();
    private long uses;
    private int seq;
    private long lastAsk = Long.MIN_VALUE / 2;
    private int version;

    /** Region coordinate of a chunk coordinate. */
    public static int region(int chunk) {
        return Math.floorDiv(chunk, REGION_CHUNKS);
    }

    /** Key of a region. */
    public static long key(int rx, int rz) {
        return ((long) rz << 32) | (rx & 0xFFFFFFFFL);
    }

    /** Selects a field in a dimension; anything else held is dropped. An empty field selects none. */
    public void select(String field, String dimension) {
        String f = field == null ? "" : field;
        String d = dimension == null ? "" : dimension;
        if (!f.equals(this.field) || !d.equals(this.dimension)) {
            this.field = f;
            this.dimension = d;
            regions.clear();
            held.clear();
            version++;
        }
    }

    public String field() {
        return field;
    }

    public String dimension() {
        return dimension;
    }

    /** Drops everything (disconnect, policy off). */
    public void clear() {
        field = "";
        dimension = "";
        regions.clear();
        held.clear();
        version++;
    }

    /** Bumped on every change (selection or answer). */
    public int version() {
        return version;
    }

    public int size() {
        return regions.size();
    }

    /** The region, or null when none is held (does not touch the LRU order). */
    public @Nullable Region peek(int rx, int rz) {
        return regions.get(key(rx, rz));
    }

    /** The region, or null when none is held (marks it recently used). */
    public @Nullable Region get(int rx, int rz) {
        Region r = regions.get(key(rx, rz));
        if (r != null) {
            r.lastUse = ++uses;
        }
        return r;
    }

    /** The value of a chunk, NaN when it is not held or has no reading. */
    public float value(int chunkX, int chunkZ) {
        Region r = peek(region(chunkX), region(chunkZ));
        if (r == null) {
            return Float.NaN;
        }
        return r.value(Math.floorMod(chunkX, REGION_CHUNKS), Math.floorMod(chunkZ, REGION_CHUNKS));
    }

    /** True when the chunk's region has been answered (so a NaN there means "no reading", not "not loaded yet"). */
    public boolean known(int chunkX, int chunkZ) {
        Region r = peek(region(chunkX), region(chunkZ));
        return r != null && r.fetched();
    }

    /** Regions a block-space view covers, or -1 when more than {@link #MAX_VISIBLE}. */
    public static int visibleCount(double minX, double minZ, double maxX, double maxZ) {
        long w = (long) region(Math.floorDiv((int) Math.floor(maxX), 16))
                - region(Math.floorDiv((int) Math.floor(minX), 16)) + 1;
        long h = (long) region(Math.floorDiv((int) Math.floor(maxZ), 16))
                - region(Math.floorDiv((int) Math.floor(minZ), 16)) + 1;
        long n = w * h;
        return n > MAX_VISIBLE ? -1 : (int) n;
    }

    /**
     * The next request for a block-space view, or null when none is due: nothing selected, the view too large, the
     * gap not passed, or every region in view fresh or awaiting an answer. Regions nearest the centre go first.
     */
    public Payloads.@Nullable FieldRequest next(long now, double minX, double minZ, double maxX, double maxZ) {
        if (field.isEmpty() || dimension.isEmpty() || now - lastAsk < GAP_MILLIS) {
            return null;
        }
        if (visibleCount(minX, minZ, maxX, maxZ) < 0) {
            return null;
        }
        int rx0 = region(Math.floorDiv((int) Math.floor(minX), 16));
        int rz0 = region(Math.floorDiv((int) Math.floor(minZ), 16));
        int rx1 = region(Math.floorDiv((int) Math.floor(maxX), 16));
        int rz1 = region(Math.floorDiv((int) Math.floor(maxZ), 16));
        double cx = (minX + maxX) / 2.0;
        double cz = (minZ + maxZ) / 2.0;
        int bestX = 0;
        int bestZ = 0;
        double best = Double.MAX_VALUE;
        for (int rz = rz0; rz <= rz1; rz++) {
            for (int rx = rx0; rx <= rx1; rx++) {
                Region r = regions.get(key(rx, rz));
                if (!due(r, now)) {
                    continue;
                }
                double dx = (rx + 0.5) * REGION_BLOCKS - cx;
                double dz = (rz + 0.5) * REGION_BLOCKS - cz;
                double d = dx * dx + dz * dz;
                if (d < best) {
                    best = d;
                    bestX = rx;
                    bestZ = rz;
                }
            }
        }
        if (best == Double.MAX_VALUE) {
            return null;
        }
        Region r = regions.get(key(bestX, bestZ));
        if (r == null) {
            trim(MAX_REGIONS - 1);
            r = new Region(bestX, bestZ);
            regions.put(key(bestX, bestZ), r);
            held.add(r);
        }
        r.lastUse = ++uses;
        seq = seq == Integer.MAX_VALUE ? 1 : seq + 1;
        r.askedAt = now;
        r.askedSeq = seq;
        lastAsk = now;
        int x0 = bestX * REGION_BLOCKS;
        int z0 = bestZ * REGION_BLOCKS;
        return new Payloads.FieldRequest(seq, field, dimension, x0, z0, x0 + REGION_BLOCKS - 1,
                z0 + REGION_BLOCKS - 1);
    }

    /** True when a region (null = not held) should be asked for now. */
    static boolean due(@Nullable Region r, long now) {
        if (r == null) {
            return true;
        }
        if (r.askedSeq >= 0 && now - r.askedAt < TIMEOUT_MILLIS) {
            return false; // awaiting an answer
        }
        return !r.fetched() || now - r.fetchedAt >= REFRESH_MILLIS;
    }

    /** Takes an answer; one for another field, dimension or request is ignored. Returns true when taken. */
    public boolean accept(Payloads.FieldData p, long now) {
        if (!p.field().equals(field) || !p.dimension().equals(dimension)) {
            return false;
        }
        Region target = null;
        for (Region r : held) {
            if (r.askedSeq == p.seq()) {
                target = r;
                break;
            }
        }
        if (target == null) {
            return false;
        }
        Arrays.fill(target.values, Float.NaN);
        int n = Math.min(p.chunks().length, p.values().length);
        for (int i = 0; i < n; i++) {
            int cx = Payloads.FieldData.chunkX(p.chunks()[i]);
            int cz = Payloads.FieldData.chunkZ(p.chunks()[i]);
            if (region(cx) != target.rx || region(cz) != target.rz) {
                continue; // never outside what was asked
            }
            target.values[Math.floorMod(cz, REGION_CHUNKS) * REGION_CHUNKS + Math.floorMod(cx, REGION_CHUNKS)] =
                    p.values()[i];
        }
        target.fetchedAt = now;
        target.askedSeq = -1;
        target.truncated = p.truncated();
        target.version++;
        version++;
        return true;
    }

    /** Regions held. */
    public List<Region> regions() {
        return new ArrayList<>(held);
    }

    /** Drops least recently used regions until at most {@code keep} are held. */
    private void trim(int keep) {
        while (held.size() > keep) {
            int oldest = 0;
            for (int i = 1; i < held.size(); i++) {
                if (held.get(i).lastUse < held.get(oldest).lastUse) {
                    oldest = i;
                }
            }
            Region r = held.remove(oldest);
            regions.remove(key(r.rx, r.rz));
        }
    }

    /**
     * Packs a region's values into {@code out} (row-major, {@link #REGION_CHUNKS} wide, ARGB): each cell
     * the ramp colour at {@code opacity}, transparent where there is no reading. Pure, tested.
     */
    public static void pack(float[] values, int ramp, float min, float max, float opacity, int[] out) {
        int n = Math.min(values.length, out.length);
        for (int i = 0; i < n; i++) {
            out[i] = FieldRamp.argb(ramp, values[i], min, max, opacity);
        }
        for (int i = n; i < out.length; i++) {
            out[i] = 0;
        }
    }

    /** Packs a held region (see {@link #pack(float[], int, float, float, float, int[])}). */
    public static void pack(Region r, int ramp, float min, float max, float opacity, int[] out) {
        pack(r.values(), ramp, min, max, opacity, out);
    }
}

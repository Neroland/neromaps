package za.co.neroland.neromaps.engine;

/**
 * The minimap's toroidal window: an N x N texture where texel = world block mod N, so the minimap
 * is always one surface batch. The window is cut into 16 x 16 chunk slots. Each slot remembers which world chunk
 * and which revision it holds; {@link #retarget} marks slots whose wanted chunk or revision changed, and
 * {@link #pollNearest} hands them out nearest-first. Allocation-free after construction.
 *
 * <p>Pixels already on screen are never replaced by worse ones: a slot that holds its chunk's terrain keeps it when
 * that chunk's data merely leaves memory (a revision of -1: the cave slice moved, a tile was dropped), until real data
 * for it arrives. Only a new chunk in the slot (the window moved) or a new source ({@code sourceVersion}: another
 * dimension, cave mode switched) lets a slot be redrawn as fog.
 */
public final class Clipmap {

    /** Revision of a chunk's source data, or a negative value when there is none. */
    @FunctionalInterface
    public interface Revisions {
        int revision(int chunkX, int chunkZ);
    }

    public final int size;
    public final int slots;
    private final int[] slotChunkX;
    private final int[] slotChunkZ;
    private final int[] slotRevision;
    /** True when the texture holds terrain (not fog) of the slot's chunk from the current source. */
    private final boolean[] held;
    private final long[] dirty;
    private final int[] spiralDx;
    private final int[] spiralDz;
    private int dirtyCount;
    private int centreX;
    private int centreZ;
    private int optionsVersion = Integer.MIN_VALUE;
    private int sourceVersion = Integer.MIN_VALUE;

    public Clipmap(int size) {
        if (size % 16 != 0 || Integer.bitCount(size) != 1) {
            throw new IllegalArgumentException("size");
        }
        this.size = size;
        this.slots = size / 16;
        int n = slots * slots;
        slotChunkX = new int[n];
        slotChunkZ = new int[n];
        slotRevision = new int[n];
        held = new boolean[n];
        dirty = new long[(n + 63) / 64];
        java.util.Arrays.fill(slotChunkX, Integer.MIN_VALUE);
        // nearest-first order of chunk offsets inside the window
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
        }
        int half = slots / 2;
        java.util.Arrays.sort(order, (a, b) -> {
            int ax = a % slots - half;
            int az = a / slots - half;
            int bx = b % slots - half;
            int bz = b / slots - half;
            return Integer.compare(ax * ax + az * az, bx * bx + bz * bz);
        });
        spiralDx = new int[n];
        spiralDz = new int[n];
        for (int i = 0; i < n; i++) {
            spiralDx[i] = order[i] % slots - half;
            spiralDz[i] = order[i] / slots - half;
        }
    }

    public int dirtyCount() {
        return dirtyCount;
    }

    private int slot(int chunkX, int chunkZ) {
        return Math.floorMod(chunkZ, slots) * slots + Math.floorMod(chunkX, slots);
    }

    private void mark(int s) {
        long bit = 1L << (s & 63);
        if ((dirty[s >>> 6] & bit) == 0) {
            dirty[s >>> 6] |= bit;
            dirtyCount++;
        }
    }

    /** Forgets every slot (dimension change, style change): everything refills nearest-first. */
    public void invalidate() {
        java.util.Arrays.fill(slotChunkX, Integer.MIN_VALUE);
        java.util.Arrays.fill(held, false);
        optionsVersion = Integer.MIN_VALUE;
        sourceVersion = Integer.MIN_VALUE;
    }

    /** {@link #retarget(int, int, Revisions, int, int)} with one unchanging source. */
    public void retarget(int playerChunkX, int playerChunkZ, Revisions revisions, int rasterVersion) {
        retarget(playerChunkX, playerChunkZ, revisions, rasterVersion, 0);
    }

    /**
     * Re-centres the window on the player's chunk and marks every slot whose wanted chunk, data revision or
     * raster-options version changed. A slot that still shows its chunk's terrain is left as it is while that chunk's
     * revision is negative (its data is out of memory, not changed), so it never blinks to fog and back. A new
     * {@code sourceVersion} (another dimension or cave mode) redraws every slot, fog included.
     */
    public void retarget(int playerChunkX, int playerChunkZ, Revisions revisions, int rasterVersion,
            int sourceVersion) {
        centreX = playerChunkX;
        centreZ = playerChunkZ;
        boolean all = rasterVersion != optionsVersion;
        optionsVersion = rasterVersion;
        if (sourceVersion != this.sourceVersion) {
            this.sourceVersion = sourceVersion;
            java.util.Arrays.fill(held, false);
            all = true;
        }
        int half = slots / 2;
        for (int dz = -half; dz < half; dz++) {
            for (int dx = -half; dx < half; dx++) {
                int cx = playerChunkX + dx;
                int cz = playerChunkZ + dz;
                int s = slot(cx, cz);
                int rev = revisions.revision(cx, cz);
                if (slotChunkX[s] != cx || slotChunkZ[s] != cz) {
                    // the window moved over this slot: what it shows belongs to another chunk, so it is redrawn
                    slotChunkX[s] = cx;
                    slotChunkZ[s] = cz;
                    slotRevision[s] = rev;
                    held[s] = false;
                    mark(s);
                } else if (all || slotRevision[s] != rev) {
                    slotRevision[s] = rev;
                    if (rev < 0 && held[s]) {
                        continue; // keep the terrain on screen until data for this chunk is back
                    }
                    mark(s);
                }
            }
        }
    }

    /** True when slot {@code s} would be redrawn as fog over the terrain it already shows. */
    private boolean keep(int s) {
        return slotRevision[s] < 0 && held[s];
    }

    /**
     * The dirty slot nearest the centre, cleared, as its chunk key ({@link za.co.neroland.neromaps.tile.TileKey#chunk}),
     * or {@link Long#MIN_VALUE} when none is dirty.
     */
    public long pollNearest() {
        if (dirtyCount == 0) {
            return Long.MIN_VALUE;
        }
        for (int k = 0; k < spiralDx.length; k++) {
            int cx = centreX + spiralDx[k];
            int cz = centreZ + spiralDz[k];
            int s = slot(cx, cz);
            long bit = 1L << (s & 63);
            if ((dirty[s >>> 6] & bit) != 0) {
                dirty[s >>> 6] &= ~bit;
                dirtyCount--;
                if (keep(s)) {
                    continue; // its data left memory after it was marked: the older pixels stay
                }
                held[s] = slotRevision[s] >= 0;
                return za.co.neroland.neromaps.tile.TileKey.chunk(slotChunkX[s], slotChunkZ[s]);
            }
        }
        java.util.Arrays.fill(dirty, 0L);
        dirtyCount = 0;
        return Long.MIN_VALUE;
    }

    /**
     * One slot's revision from its chunk's own revision and its four neighbours' (each feeds the chunk's edge: the
     * hillshade reads north and west, the fog-edge dither all four), so a neighbour's arrival redraws the edge.
     * Negative exactly when the chunk's own data is not in memory.
     */
    public static int combine(int own, int north, int west, int east, int south) {
        if (own < 0) {
            return -1;
        }
        int h = own;
        h = h * 31 + north;
        h = h * 31 + west;
        h = h * 31 + east;
        h = h * 31 + south;
        return h & 0x7FFFFFFF;
    }

    /** Texel x of a world chunk's west edge inside the window. */
    public int texelX(int chunkX) {
        return Math.floorMod(chunkX, slots) * 16;
    }

    public int texelZ(int chunkZ) {
        return Math.floorMod(chunkZ, slots) * 16;
    }
}

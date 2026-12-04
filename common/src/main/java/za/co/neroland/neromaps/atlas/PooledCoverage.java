package za.co.neroland.neromaps.atlas;

import com.mojang.serialization.Codec;

import za.co.neroland.neromaps.item.ChartData;
import za.co.neroland.neromaps.store.ExploredMap;

/**
 * A wall-map array's pooled coverage: the chunks of Charts players have pinned to it, in the dimension the wall shows.
 * A Wall Map draws these chunks to <i>every</i> viewer, on top of what each viewer may see already
 * ({@link za.co.neroland.neromaps.fog.WallMask}). It is the deliberate, physical way to share a survey: the person
 * holding a chart chose to put it on a public wall.
 *
 * <p><b>Nothing names anybody.</b> The pool is one dimension id and region bitsets ({@link ExploredMap}'s layout): no
 * contributor list, no count of contributors, no timestamps. It is world data, like the wall's print, so it stays when
 * a contributor's data is erased (there is nothing of theirs in it to find). Capped at {@value #MAX_REGIONS} regions of
 * 32 x 32 chunks, and only the chunks inside the wall's own printed area are ever pooled.
 *
 * <p>Immutable: every change returns a new pool. Pure; unit-tested.
 */
public final class PooledCoverage {

    /** Regions (32 x 32 chunks) one wall array may pool. */
    public static final int MAX_REGIONS = 64;

    /** The empty pool. */
    public static final PooledCoverage EMPTY = new PooledCoverage("", new ExploredMap());

    /** The pool as stored in a wall panel: {@link ExploredMap}'s own codec (dimension, regions, bits; nothing else). */
    public static final Codec<PooledCoverage> CODEC = ExploredMap.CODEC.xmap(PooledCoverage::fromMap, PooledCoverage::toMap);

    private final String dimension;
    private final ExploredMap map;
    private final int chunks;

    private PooledCoverage(String dimension, ExploredMap map) {
        this.dimension = dimension;
        this.map = map;
        this.chunks = dimension.isEmpty() ? 0 : (int) Math.min(Integer.MAX_VALUE, map.chunkCount(dimension));
    }

    /** What a merge did. */
    public enum Kind {
        /** New chunks were pooled ({@link Outcome#added()} of them). */
        MERGED,
        /** Every chunk the chart covers on this wall was pooled already. */
        NOTHING_NEW,
        /** The chart covers nothing inside the wall's printed area. */
        OUTSIDE,
        /** The chart is of another dimension than the wall shows. */
        WRONG_WORLD,
        /** The chart cannot be read. */
        UNREADABLE,
        /** The pool is full: nothing new fitted. */
        FULL
    }

    /** The result of a merge: the kind, the chunks newly pooled and the pool to keep. */
    public record Outcome(Kind kind, int added, PooledCoverage pool) { }

    /** The dimension the pool covers ("" when empty). */
    public String dimension() {
        return dimension;
    }

    /** Pooled chunks. */
    public int chunkCount() {
        return chunks;
    }

    public boolean isEmpty() {
        return chunks == 0;
    }

    /** Pooled regions (the cap counts these). */
    public int regionCount() {
        return dimension.isEmpty() ? 0 : map.regionCount(dimension);
    }

    public boolean covers(int chunkX, int chunkZ) {
        return !dimension.isEmpty() && map.isExplored(dimension, chunkX, chunkZ);
    }

    /**
     * A read-only view for the fog check ({@link za.co.neroland.neromaps.fog.Visibility#plus}). Callers must not
     * change it.
     */
    public ExploredMap view() {
        return map;
    }

    /** True when the pool applies to a wall that shows {@code wallDimension}. */
    public boolean appliesTo(String wallDimension) {
        return !isEmpty() && dimension.equals(wallDimension);
    }

    /**
     * Pins {@code chart} to a wall that shows {@code wallDimension} over the chunk rectangle
     * {@code [minChunkX, maxChunkX] x [minChunkZ, maxChunkZ]} (inclusive): every covered chunk inside it is pooled, up
     * to {@link #MAX_REGIONS}. A pool of another dimension (the wall was given a new print elsewhere) starts over.
     */
    public Outcome merge(ChartData chart, String wallDimension, int minChunkX, int minChunkZ, int maxChunkX,
            int maxChunkZ) {
        if (chart == null || !chart.readable()) {
            return new Outcome(Kind.UNREADABLE, 0, this);
        }
        if (wallDimension == null || wallDimension.isEmpty() || !chart.dimension().equals(wallDimension)) {
            return new Outcome(Kind.WRONG_WORLD, 0, this);
        }
        ExploredMap next = copyOf(wallDimension);
        long refusedBefore = next.refused();
        int[] inside = {0};
        int[] added = {0};
        chart.forEachChunk((cx, cz) -> {
            if (cx < minChunkX || cx > maxChunkX || cz < minChunkZ || cz > maxChunkZ) {
                return;
            }
            inside[0]++;
            if (next.mark(wallDimension, cx, cz, MAX_REGIONS)) {
                added[0]++;
            }
        });
        if (inside[0] == 0) {
            return new Outcome(Kind.OUTSIDE, 0, this);
        }
        if (added[0] == 0) {
            return new Outcome(next.refused() > refusedBefore ? Kind.FULL : Kind.NOTHING_NEW, 0, this);
        }
        return new Outcome(Kind.MERGED, added[0], new PooledCoverage(wallDimension, next));
    }

    /** The union of this pool and {@code other} when both cover {@code dimension}; capped like a merge. */
    public PooledCoverage union(PooledCoverage other, String dimension) {
        if (other == null || !other.appliesTo(dimension)) {
            return appliesTo(dimension) ? this : EMPTY;
        }
        if (!appliesTo(dimension)) {
            return other;
        }
        ExploredMap next = copyOf(dimension);
        return next.mergeFrom(other.map, dimension, MAX_REGIONS) > 0 ? new PooledCoverage(dimension, next) : this;
    }

    /** This pool kept only while it covers {@code dimension}; otherwise empty. */
    public PooledCoverage keepFor(String dimension) {
        return appliesTo(dimension) ? this : EMPTY;
    }

    private ExploredMap copyOf(String dim) {
        ExploredMap copy = new ExploredMap();
        if (dim.equals(dimension)) {
            copy.mergeFrom(map, dim, MAX_REGIONS);
        }
        return copy;
    }

    private static PooledCoverage fromMap(ExploredMap stored) {
        for (String dim : stored.dimensions()) {
            if (stored.chunkCount(dim) == 0) {
                continue;
            }
            ExploredMap capped = new ExploredMap();
            capped.mergeFrom(stored, dim, MAX_REGIONS);
            return new PooledCoverage(dim, capped); // one dimension only; anything else is dropped
        }
        return EMPTY;
    }

    private ExploredMap toMap() {
        return isEmpty() ? new ExploredMap() : copyOf(dimension);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof PooledCoverage p) || !p.dimension.equals(dimension) || p.chunks != chunks) {
            return false;
        }
        if (isEmpty()) {
            return true;
        }
        boolean[] same = {p.regionCount() == regionCount()};
        map.forEachRegion(dimension, (key, bits) -> {
            if (same[0] && !java.util.Arrays.equals(bits, p.map.regionBits(dimension, key))) {
                same[0] = false;
            }
        });
        return same[0];
    }

    @Override
    public int hashCode() {
        return dimension.hashCode() * 31 + chunks;
    }

    @Override
    public String toString() {
        return isEmpty() ? "Pool[empty]" : "Pool[" + dimension + " " + chunks + " chunks]";
    }
}

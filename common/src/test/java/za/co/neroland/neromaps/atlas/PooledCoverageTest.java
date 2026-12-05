package za.co.neroland.neromaps.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.item.ChartData;

class PooledCoverageTest {

    static final String OW = "minecraft:overworld";
    static final String NE = "minecraft:the_nether";
    static final int BIG = 1_000_000;

    static long[] cover(int... bits) {
        long[] c = new long[ChartData.WORDS];
        for (int b : bits) {
            c[b >>> 6] |= 1L << (b & 63);
        }
        return c;
    }

    static long[] all() {
        long[] c = new long[ChartData.WORDS];
        java.util.Arrays.fill(c, -1L);
        return c;
    }

    @Test
    void aChartMergesOnlyItsChunksInsideTheWallArea() {
        ChartData chart = ChartData.of(OW, 0, 0, cover(0, 1, 2, 33), null); // (0,0) (1,0) (2,0) (1,1)
        PooledCoverage.Outcome o = PooledCoverage.EMPTY.merge(chart, OW, 1, 0, 5, 5);
        assertEquals(PooledCoverage.Kind.MERGED, o.kind());
        assertEquals(3, o.added());
        assertEquals(3, o.pool().chunkCount());
        assertFalse(o.pool().covers(0, 0), "outside the wall's area");
        assertTrue(o.pool().covers(1, 1));
        assertEquals(OW, o.pool().dimension());
    }

    @Test
    void mergingTheSameChartAgainAddsNothing() {
        ChartData chart = ChartData.of(OW, 0, 0, cover(0, 1), null);
        PooledCoverage p = PooledCoverage.EMPTY.merge(chart, OW, -BIG, -BIG, BIG, BIG).pool();
        PooledCoverage.Outcome again = p.merge(chart, OW, -BIG, -BIG, BIG, BIG);
        assertEquals(PooledCoverage.Kind.NOTHING_NEW, again.kind());
        assertSame(p, again.pool());
    }

    @Test
    void aChartOfAnotherWorldOrOutsideOrUnreadableIsRefused() {
        ChartData nether = ChartData.of(NE, 0, 0, cover(0), null);
        assertEquals(PooledCoverage.Kind.WRONG_WORLD, PooledCoverage.EMPTY.merge(nether, OW, -BIG, -BIG, BIG, BIG).kind());
        ChartData far = ChartData.of(OW, 500, 500, cover(0), null);
        assertEquals(PooledCoverage.Kind.OUTSIDE, PooledCoverage.EMPTY.merge(far, OW, 0, 0, 10, 10).kind());
        assertEquals(PooledCoverage.Kind.UNREADABLE,
                PooledCoverage.EMPTY.merge(ChartData.UNREADABLE, OW, 0, 0, 10, 10).kind());
        assertEquals(PooledCoverage.Kind.WRONG_WORLD,
                PooledCoverage.EMPTY.merge(ChartData.of(OW, 0, 0, cover(0), null), "", 0, 0, 10, 10).kind(),
                "a wall with no print takes no chart");
    }

    @Test
    void thePoolIsCappedInRegions() {
        PooledCoverage p = PooledCoverage.EMPTY;
        for (int i = 0; i < PooledCoverage.MAX_REGIONS; i++) {
            PooledCoverage.Outcome o = p.merge(ChartData.of(OW, i * 32, 0, all(), null), OW, -BIG, -BIG, BIG, BIG);
            assertEquals(PooledCoverage.Kind.MERGED, o.kind());
            p = o.pool();
        }
        assertEquals(PooledCoverage.MAX_REGIONS, p.regionCount());
        assertEquals(PooledCoverage.MAX_REGIONS * 1024, p.chunkCount());
        PooledCoverage.Outcome full = p.merge(ChartData.of(OW, 0, 64, all(), null), OW, -BIG, -BIG, BIG, BIG);
        assertEquals(PooledCoverage.Kind.FULL, full.kind());
        assertSame(p, full.pool());
    }

    @Test
    void aPoolOfAnotherDimensionStartsOver() {
        PooledCoverage p = PooledCoverage.EMPTY.merge(ChartData.of(OW, 0, 0, cover(0), null), OW, 0, 0, 9, 9).pool();
        PooledCoverage q = p.merge(ChartData.of(NE, 0, 0, cover(1), null), NE, 0, 0, 9, 9).pool();
        assertEquals(NE, q.dimension());
        assertEquals(1, q.chunkCount());
        assertTrue(p.keepFor(NE).isEmpty());
        assertSame(p, p.keepFor(OW));
    }

    @Test
    void unionsJoinPoolsOfTheSameDimensionOnly() {
        PooledCoverage a = PooledCoverage.EMPTY.merge(ChartData.of(OW, 0, 0, cover(0), null), OW, 0, 0, 99, 99).pool();
        PooledCoverage b = PooledCoverage.EMPTY.merge(ChartData.of(OW, 0, 0, cover(5), null), OW, 0, 0, 99, 99).pool();
        PooledCoverage n = PooledCoverage.EMPTY.merge(ChartData.of(NE, 0, 0, cover(7), null), NE, 0, 0, 99, 99).pool();
        assertEquals(2, a.union(b, OW).chunkCount());
        assertSame(a, a.union(n, OW));
        assertSame(b, PooledCoverage.EMPTY.union(b, OW));
        assertTrue(a.union(b, NE).isEmpty());
    }

    @Test
    void theCodecKeepsOnlyDimensionAndBits() {
        PooledCoverage p = PooledCoverage.EMPTY.merge(ChartData.of(OW, -40, 12, cover(0, 33, 1023), null), OW,
                -BIG, -BIG, BIG, BIG).pool();
        JsonElement json = PooledCoverage.CODEC.encodeStart(JsonOps.INSTANCE, p).getOrThrow();
        String text = json.toString().toLowerCase(java.util.Locale.ROOT);
        for (String banned : new String[] {"owner", "uuid", "player", "name", "time", "by"}) {
            assertFalse(text.contains("\"" + banned), "no " + banned + " key: " + text);
        }
        PooledCoverage back = PooledCoverage.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(p, back);
        assertEquals(3, back.chunkCount());
        assertEquals(PooledCoverage.EMPTY,
                PooledCoverage.CODEC.parse(JsonOps.INSTANCE,
                        PooledCoverage.CODEC.encodeStart(JsonOps.INSTANCE, PooledCoverage.EMPTY).getOrThrow())
                        .getOrThrow());
    }
}

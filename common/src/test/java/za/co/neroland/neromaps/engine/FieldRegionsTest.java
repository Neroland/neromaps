package za.co.neroland.neromaps.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.colour.FieldRamp;
import za.co.neroland.neromaps.network.Payloads;

/** The heat map's region cache, request plan and cell packing. */
class FieldRegionsTest {

    private static final String OW = "minecraft:overworld";

    private static Payloads.FieldData answer(Payloads.FieldRequest r, int cx, int cz, float v) {
        return new Payloads.FieldData(r.seq(), r.field(), r.dimension(),
                new long[] {Payloads.FieldData.pack(cx, cz)}, new float[] {v}, false);
    }

    @Test
    void nothingSelectedAsksNothing() {
        FieldRegions f = new FieldRegions();
        assertNull(f.next(0, 0, 0, 100, 100));
    }

    @Test
    void asksTheCentreRegionFirstAsOneRegionSquare() {
        FieldRegions f = new FieldRegions();
        f.select("a:heat", OW);
        Payloads.FieldRequest r = f.next(0, -600, -600, 600, 600);
        assertNotNull(r);
        assertEquals(FieldRegions.REGION_BLOCKS - 1, r.maxX() - r.minX());
        assertEquals(FieldRegions.REGION_BLOCKS - 1, r.maxZ() - r.minZ());
        assertTrue(r.minX() <= 0 && r.maxX() >= -1, "the region nearest the centre: " + r);
        assertTrue(r.maxX() - r.minX() < 1024, "inside the server's span cap");
    }

    @Test
    void requestsArePacedAndNotRepeatedWhileAwaited() {
        FieldRegions f = new FieldRegions();
        f.select("a:heat", OW);
        Payloads.FieldRequest a = f.next(1_000, 0, 0, 100, 100);
        assertNotNull(a);
        assertNull(f.next(1_100, 0, 0, 100, 100), "within the gap");
        assertNull(f.next(2_000, 0, 0, 100, 100), "awaiting the answer");
        assertNotNull(f.next(1_000 + FieldRegions.TIMEOUT_MILLIS, 0, 0, 100, 100), "asked again after the timeout");
    }

    @Test
    void anAnswerIsTakenOnlyForItsRequestAndRefreshesAfterThirtySeconds() {
        FieldRegions f = new FieldRegions();
        f.select("a:heat", OW);
        Payloads.FieldRequest r = f.next(0, 0, 0, 100, 100);
        assertFalse(f.accept(new Payloads.FieldData(r.seq() + 7, "a:heat", OW, new long[0], new float[0], false), 10),
                "a stale seq is ignored");
        assertFalse(f.accept(new Payloads.FieldData(r.seq(), "a:other", OW, new long[0], new float[0], false), 10),
                "another field is ignored");
        assertTrue(f.accept(answer(r, 1, 2, 3f), 10));
        assertEquals(3f, f.value(1, 2));
        assertTrue(Float.isNaN(f.value(2, 2)));
        assertTrue(f.known(2, 2), "the region is answered: no reading there");
        assertFalse(f.known(500, 500));
        assertNull(f.next(1_000, 0, 0, 100, 100), "fresh");
        assertNotNull(f.next(10 + FieldRegions.REFRESH_MILLIS, 0, 0, 100, 100), "stale after thirty seconds");
    }

    @Test
    void chunksOutsideTheAskedRegionAreDropped() {
        FieldRegions f = new FieldRegions();
        f.select("a:heat", OW);
        Payloads.FieldRequest r = f.next(0, 0, 0, 100, 100);
        f.accept(answer(r, 40, 0, 9f), 5);
        assertTrue(Float.isNaN(f.value(40, 0)));
    }

    @Test
    void negativeChunksLandInTheirOwnRegion() {
        FieldRegions f = new FieldRegions();
        f.select("a:heat", OW);
        Payloads.FieldRequest r = f.next(0, -100, -100, -1, -1);
        assertEquals(-FieldRegions.REGION_BLOCKS, r.minX());
        assertTrue(f.accept(answer(r, -1, -32, 4f), 1));
        assertEquals(4f, f.value(-1, -32));
        assertEquals(-1, FieldRegions.region(-1));
        assertEquals(-1, FieldRegions.region(-32));
        assertEquals(-2, FieldRegions.region(-33));
    }

    @Test
    void anotherFieldOrDimensionDropsEverything() {
        FieldRegions f = new FieldRegions();
        f.select("a:heat", OW);
        Payloads.FieldRequest r = f.next(0, 0, 0, 100, 100);
        f.accept(answer(r, 0, 0, 1f), 1);
        f.select("a:heat", OW);
        assertEquals(1f, f.value(0, 0), "the same selection keeps what it has");
        f.select("a:heat", "minecraft:the_nether");
        assertEquals(0, f.size());
        assertTrue(Float.isNaN(f.value(0, 0)));
    }

    @Test
    void aViewTooWideAsksNothing() {
        FieldRegions f = new FieldRegions();
        f.select("a:heat", OW);
        double far = FieldRegions.REGION_BLOCKS * 20.0;
        assertEquals(-1, FieldRegions.visibleCount(-far, -far, far, far));
        assertNull(f.next(0, -far, -far, far, far));
        assertEquals(1, FieldRegions.visibleCount(0, 0, 10, 10));
    }

    @Test
    void theCacheIsBounded() {
        FieldRegions f = new FieldRegions();
        f.select("a:heat", OW);
        long now = 0;
        for (int i = 0; i < FieldRegions.MAX_REGIONS + 20; i++) {
            double x = i * (double) FieldRegions.REGION_BLOCKS;
            now += FieldRegions.GAP_MILLIS;
            assertNotNull(f.next(now, x, 0, x + 1, 1));
        }
        assertEquals(FieldRegions.MAX_REGIONS, f.size());
    }

    @Test
    void packingPutsOneCellPerChunkRowMajor() {
        float[] values = new float[FieldRegions.CELLS];
        java.util.Arrays.fill(values, Float.NaN);
        values[0] = 0f;
        values[1] = 10f;
        values[FieldRegions.REGION_CHUNKS] = 5f;
        int[] out = new int[FieldRegions.CELLS];
        java.util.Arrays.fill(out, 123);
        FieldRegions.pack(values, FieldRamp.TOXIC, 0f, 10f, 0.6f, out);
        assertEquals(FieldRamp.argb(FieldRamp.TOXIC, 0f, 0f, 10f, 0.6f), out[0]);
        assertEquals(FieldRamp.argb(FieldRamp.TOXIC, 10f, 0f, 10f, 0.6f), out[1]);
        assertEquals(FieldRamp.argb(FieldRamp.TOXIC, 5f, 0f, 10f, 0.6f), out[FieldRegions.REGION_CHUNKS]);
        assertEquals(0, out[2], "no reading is transparent");
        assertEquals(153, out[0] >>> 24);
    }
}

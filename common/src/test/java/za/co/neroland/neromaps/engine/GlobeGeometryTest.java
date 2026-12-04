package za.co.neroland.neromaps.engine;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GlobeGeometryTest {

    @Test
    void theSkinCentreSnapsToTheTileGrid() {
        assertEquals(0, GlobeGeometry.centre(0));
        assertEquals(0, GlobeGeometry.centre(511));
        assertEquals(1024, GlobeGeometry.centre(512));
        assertEquals(-1024, GlobeGeometry.centre(-513));
        assertEquals(0, GlobeGeometry.centre(-512));
    }

    @Test
    void theSkinReadsExactlyFourTiles() {
        for (int x : new int[] {0, 700, -3000, 29_999_000}) {
            int c = GlobeGeometry.centre(x);
            int[] t = GlobeGeometry.tiles(c, c);
            assertEquals(1, t[2] - t[0], "two tile columns at " + x);
            assertEquals(1, t[3] - t[1], "two tile rows at " + x);
        }
        assertArrayEquals(new int[] {-1, -1, 0, 0}, GlobeGeometry.tiles(0, 0));
    }

    @Test
    void texelsSampleTheirCentresAcrossTheWholeArea() {
        assertEquals(-1024 + 16, GlobeGeometry.sampleX(0, 0));
        assertEquals(1024 - 16, GlobeGeometry.sampleX(0, GlobeGeometry.TEX_W - 1));
        assertEquals(-512 + 16, GlobeGeometry.sampleZ(0, 0));
        assertEquals(512 - 16, GlobeGeometry.sampleZ(0, GlobeGeometry.TEX_H - 1));
        assertEquals(GlobeGeometry.AREA_W, GlobeGeometry.sampleX(0, GlobeGeometry.TEX_W) - GlobeGeometry.sampleX(0, 0));
    }

    @Test
    void aWorldCoordinateMapsToItsTileAndPixel() {
        assertEquals(0, GlobeGeometry.tileOf(0));
        assertEquals(-1, GlobeGeometry.tileOf(-1));
        assertEquals(255, GlobeGeometry.pixelInTile(-1), "the last pixel of tile -1");
        assertEquals(4, GlobeGeometry.pixelInTile(16), "four blocks to a pixel at LOD 2");
        assertEquals(1, GlobeGeometry.tileOf(1024));
        assertEquals(0, GlobeGeometry.pixelInTile(1024));
    }

    @Test
    void theSphereIsUnitAndItsSkinStaysInTheTopHalf() {
        float[] s = GlobeGeometry.sphere();
        assertEquals(GlobeGeometry.VERTICES * 5, s.length);
        assertEquals(16 * 8 * 4, GlobeGeometry.VERTICES);
        for (int i = 0; i < GlobeGeometry.VERTICES; i++) {
            int o = i * 5;
            double r = Math.sqrt(s[o] * s[o] + s[o + 1] * s[o + 1] + s[o + 2] * s[o + 2]);
            assertEquals(1.0, r, 1e-5);
            assertTrue(s[o + 3] >= 0f && s[o + 3] <= 1f);
            assertTrue(s[o + 4] >= 0f && s[o + 4] <= 0.5f);
        }
    }

    @Test
    void oneTurnAMinute() {
        assertEquals(0f, GlobeGeometry.spin(0, 0f));
        assertEquals(180f, GlobeGeometry.spin(600, 0f), 1e-4);
        assertEquals(0f, GlobeGeometry.spin(1200, 0f));
    }

    @Test
    void theRingHasFourCornersASegment() {
        float[] r = GlobeGeometry.ring(24, 1.1f, 1.3f);
        assertEquals(24 * 4 * 3, r.length);
        for (int i = 0; i < r.length; i += 3) {
            assertEquals(0f, r[i + 1]);
        }
    }
}

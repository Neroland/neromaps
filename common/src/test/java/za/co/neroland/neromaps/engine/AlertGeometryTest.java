package za.co.neroland.neromaps.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.colour.MapPalette;

class AlertGeometryTest {

    @Test
    void severityPicksColourAndPace() {
        assertEquals(MapPalette.M_SKY, AlertGeometry.colour(AlertGeometry.INFO, false));
        assertEquals(RangeGeometry.AMBER, AlertGeometry.colour(AlertGeometry.WARN, false));
        assertEquals(RangeGeometry.RED, AlertGeometry.colour(AlertGeometry.CRITICAL, false));
        assertEquals(MapPalette.MAP_ACCENT_BRIGHT, AlertGeometry.colour(AlertGeometry.CRITICAL, true),
                "a ping is never coloured as a module's alert");
        assertEquals(MapPalette.M_SKY, AlertGeometry.colour(99, false), "an unknown severity reads as info");
        assertTrue(AlertGeometry.period(AlertGeometry.CRITICAL, false) < AlertGeometry.period(AlertGeometry.INFO,
                false), "the more urgent, the quicker");
        assertEquals("gui.neromaps.alert.severity.warn", AlertGeometry.severityKey(AlertGeometry.WARN));
    }

    @Test
    void animationsOffDrawStill() {
        for (double t = 0; t < 3; t += 0.37) {
            assertEquals(1.0, AlertGeometry.pulse(AlertGeometry.CRITICAL, false, t, false));
            assertEquals(0.5, AlertGeometry.ringPhase(AlertGeometry.WARN, false, t, false));
        }
        double low = 1;
        for (double t = 0; t < 2; t += 0.01) {
            double p = AlertGeometry.pulse(AlertGeometry.INFO, false, t, true);
            assertTrue(p >= AlertGeometry.PULSE_FLOOR - 1e-9 && p <= 1 + 1e-9);
            low = Math.min(low, p);
        }
        assertTrue(low < 0.5, "an animated alert really pulses");
        assertEquals(AlertGeometry.RING_MIN_PX, AlertGeometry.ringRadius(0), 1e-6);
        assertEquals(AlertGeometry.RING_MAX_PX, AlertGeometry.ringRadius(1), 1e-6);
        assertEquals(AlertGeometry.RING_MAX_PX, AlertGeometry.ringRadius(7), 1e-6, "clamped");
        assertNotEquals(AlertGeometry.ringColour(0, false, 0) >>> 24, AlertGeometry.ringColour(0, false, 1) >>> 24,
                "the ring fades as it grows");
    }

    @Test
    void minimapEdgeUsesTheLifelineRule() {
        float[] out = new float[4];
        assertEquals(AlertGeometry.MARK_INSIDE, AlertGeometry.minimapMark(10, -5, 40, true, out));
        assertEquals(10f, out[0], 1e-6);
        assertEquals(-5f, out[1], 1e-6);
        // far east on a round map: on the rim, pointing east
        assertEquals(AlertGeometry.MARK_EDGE, AlertGeometry.minimapMark(400, 0, 40, true, out));
        assertEquals(40f, out[0], 1e-4);
        assertEquals(0f, out[1], 1e-4);
        assertEquals(1f, out[2], 1e-6);
        // north-west on a square map: on the corner's diagonal, at the square's edge
        assertEquals(AlertGeometry.MARK_EDGE, AlertGeometry.minimapMark(-300, -300, 40, false, out));
        assertEquals(-40f, out[0], 1e-3);
        assertEquals(-40f, out[1], 1e-3);
        assertEquals(-0.70710677f, out[2], 1e-5);
        assertEquals(-0.70710677f, out[3], 1e-5);
    }

    @Test
    void worldMapPinsAnOffScreenAlertToTheEdge() {
        float[] out = new float[4];
        assertEquals(AlertGeometry.MARK_INSIDE, AlertGeometry.screenPin(50, 60, 0, 0, 200, 100, 10, out));
        assertEquals(50f, out[0]);
        // straight right of the centre: on the right edge, at the centre's height
        assertEquals(AlertGeometry.MARK_EDGE, AlertGeometry.screenPin(5000, 50, 0, 0, 200, 100, 10, out));
        assertEquals(190f, out[0], 1e-3);
        assertEquals(50f, out[1], 1e-3);
        assertEquals(1f, out[2], 1e-6);
        // far above: on the top edge
        assertEquals(AlertGeometry.MARK_EDGE, AlertGeometry.screenPin(100, -9000, 0, 0, 200, 100, 10, out));
        assertEquals(10f, out[1], 1e-3);
        assertEquals(-1f, out[3], 1e-6);
        // the pin is always within the shrunk rectangle
        for (int a = 0; a < 360; a += 7) {
            double r = Math.toRadians(a);
            AlertGeometry.screenPin((float) (100 + Math.cos(r) * 1e5), (float) (50 + Math.sin(r) * 1e5), 0, 0, 200,
                    100, 10, out);
            assertTrue(out[0] >= 10 - 1e-2 && out[0] <= 190 + 1e-2 && out[1] >= 10 - 1e-2 && out[1] <= 90 + 1e-2);
        }
    }
}

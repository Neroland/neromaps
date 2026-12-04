package za.co.neroland.neromaps.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Flow lines: dash phase, direction, clipping, caps, colours and the hover hit-test. */
class FlowGeometryTest {

    @Test
    void phaseWrapsIntoOnePeriod() {
        double ppb = 2;
        double period = (FlowGeometry.DASH_PX + FlowGeometry.GAP_PX) / ppb;
        for (double t = 0; t < 30; t += 0.37) {
            double p = FlowGeometry.phase(FlowGeometry.FLOWING, t, ppb, true);
            assertTrue(p >= 0 && p < period, "phase " + p + " at " + t);
        }
        assertEquals(0.5, FlowGeometry.wrap(-0.5, 1), 1e-9);
        assertEquals(0.0, FlowGeometry.wrap(3, 1), 1e-9);
        assertEquals(0.0, FlowGeometry.wrap(3, 0), 1e-9, "no period, no phase");
    }

    @Test
    void onlyFlowingLinesMoveAndOnlyWithAnimationsOn() {
        assertTrue(FlowGeometry.phase(FlowGeometry.FLOWING, 0.1, 1, true) > 0);
        assertEquals(0, FlowGeometry.phase(FlowGeometry.FLOWING, 0.1, 1, false), "animations off: still");
        assertEquals(0, FlowGeometry.phase(FlowGeometry.STALLED, 0.1, 1, true), "stalled dashes stand still");
        assertEquals(0, FlowGeometry.phase(FlowGeometry.IDLE, 0.1, 1, true));
        assertTrue(FlowGeometry.dashed(FlowGeometry.FLOWING));
        assertTrue(FlowGeometry.dashed(FlowGeometry.STALLED));
        assertFalse(FlowGeometry.dashed(FlowGeometry.IDLE), "idle is a plain solid line");
    }

    @Test
    void dashesMoveFromTheFirstPointTowardsTheLast() {
        // a point just ahead of a dash's end: as the phase grows, the dash reaches it
        double dash = 5;
        double gap = 4;
        assertTrue(FlowGeometry.inDash(4.5, 0, dash, gap));
        assertFalse(FlowGeometry.inDash(5.5, 0, dash, gap), "in the gap at phase 0");
        assertTrue(FlowGeometry.inDash(5.5, 1, dash, gap), "the dash moved forward along the line");
        // and the emitted first dash of a straight line starts further along as the phase grows
        int[] xz = {0, 0, 100, 0};
        FlowGeometry.Pieces a = new FlowGeometry.Pieces(64);
        FlowGeometry.Pieces b = new FlowGeometry.Pieces(64);
        FlowGeometry.emit(xz, -10, -10, 200, 10, dash, gap, 0, -1, a);
        FlowGeometry.emit(xz, -10, -10, 200, 10, dash, gap, 2, -1, b);
        assertEquals(0.5, a.x0[0], 1e-9, "anchored to the first point's centre");
        assertEquals(2.5, b.x0[0], 1e-9, "shifted towards the last point");
    }

    @Test
    void solidRunsAreClippedToTheView() {
        int[] xz = {-100, 0, 100, 0};
        FlowGeometry.Pieces out = new FlowGeometry.Pieces(8);
        assertTrue(FlowGeometry.emit(xz, -10, -10, 10, 10, 0, 0, 0, 0xFF00FF00, out));
        assertEquals(1, out.count);
        assertEquals(-10, out.x0[0], 1e-9);
        assertEquals(10, out.x1[0], 1e-9);
        assertEquals(0xFF00FF00, out.colour[0]);
        out.clear();
        FlowGeometry.emit(new int[] {0, 50, 10, 50}, -10, -10, 10, 10, 0, 0, 0, -1, out);
        assertEquals(0, out.count, "a line outside the view adds nothing");
    }

    @Test
    void dashesKeepTheirPatternWhenClipped() {
        // the visible part of a long line starts mid-pattern: the first visible dash is cut at the view's edge
        int[] xz = {0, 0, 1000, 0};
        FlowGeometry.Pieces out = new FlowGeometry.Pieces(64);
        FlowGeometry.emit(xz, 503, -5, 530, 5, 5, 4, 0, -1, out);
        assertTrue(out.count > 0);
        for (int i = 0; i < out.count; i++) {
            assertTrue(out.x0[i] >= 503 - 1e-9 && out.x1[i] <= 530 + 1e-9, "inside the view");
            assertTrue(FlowGeometry.inDash((out.x0[i] + out.x1[i]) / 2 - 0.5, 0, 5, 4), "on the pattern");
        }
    }

    @Test
    void theCapStopsEmitting() {
        int[] xz = {0, 0, 4000, 0};
        FlowGeometry.Pieces out = new FlowGeometry.Pieces(FlowGeometry.MINIMAP_CAP);
        assertFalse(FlowGeometry.emit(xz, -1, -1, 4001, 1, 1, 1, 0, -1, out), "full before the line is done");
        assertEquals(FlowGeometry.MINIMAP_CAP, out.count);
        assertFalse(out.add(0, 0, 1, 1, -1));
        assertEquals(FlowGeometry.MINIMAP_CAP, out.count);
    }

    @Test
    void nearestLinesSortFirst() {
        double[] key = {9, 1, 4, 1};
        int[] order = {0, 1, 2, 3};
        FlowGeometry.sortByKey(key, order, 4);
        assertEquals(1, order[0]);
        assertEquals(3, order[1], "stable on a tie");
        assertEquals(2, order[2]);
        assertEquals(0, order[3]);
        assertEquals(0, FlowGeometry.boxDistanceSq(new int[] {0, 0, 10, 10}, 5, 5), 1e-9);
        assertEquals(25, FlowGeometry.boxDistanceSq(new int[] {0, 0, 10, 0}, 16, 1), 1e-9);
    }

    @Test
    void coloursFollowTheFlowState() {
        int base = 0xFF2080C0;
        assertEquals(base, FlowGeometry.colour(FlowGeometry.FLOWING, base, 1, true));
        int idle = FlowGeometry.colour(FlowGeometry.IDLE, base, 1, true);
        assertTrue((idle >>> 24) < 0xFF, "idle is dimmed");
        assertTrue(((idle >> 16) & 0xFF) <= 0x20 && (idle & 0xFF) < 0xC0, "and darker");
        int still = FlowGeometry.colour(FlowGeometry.STALLED, base, 0.7, false);
        assertEquals(FlowGeometry.blend(base, FlowGeometry.AMBER, 0.5), still, "half-way to amber");
        int pulsing = FlowGeometry.colour(FlowGeometry.STALLED, base, FlowGeometry.STALL_PULSE_SECONDS / 2, true);
        assertTrue((pulsing >>> 24) < 0xFF, "the pulse dips at half a period");
        assertEquals(0xFF, FlowGeometry.colour(FlowGeometry.STALLED, base, 0, true) >>> 24, "full at the top");
        assertEquals(FlowGeometry.DEFAULT_COLOUR, FlowGeometry.base(0, 0));
        assertEquals(0xFF123456, FlowGeometry.base(0x123456, 0xFFABCDEF), "no alpha reads as opaque");
        assertEquals(0xFFABCDEF, FlowGeometry.base(0, 0xFFABCDEF), "falls back to the layer colour");
    }

    @Test
    void hoverHitsNearTheLineOnly() {
        int[] xz = {0, 0, 20, 0, 20, 20};
        assertTrue(FlowGeometry.hits(xz, 10, 1, 1.5));
        assertTrue(FlowGeometry.hits(xz, 21, 10, 1.5), "the second segment");
        assertFalse(FlowGeometry.hits(xz, 10, 10, 1.5), "inside the bend, away from both");
        assertFalse(FlowGeometry.hits(xz, 100, 100, 3), "far away: box check");
        assertEquals(0.5, FlowGeometry.distance(xz, 10, 1), 1e-9);
    }

    @Test
    void secondsAreMonotonicWithinAnHour() {
        assertEquals(1.5, FlowGeometry.seconds(1_500_000_000L), 1e-9);
        assertTrue(FlowGeometry.seconds(-1) >= 0);
    }
}

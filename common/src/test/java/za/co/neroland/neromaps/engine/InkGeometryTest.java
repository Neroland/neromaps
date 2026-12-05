package za.co.neroland.neromaps.engine;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.InkLimits;

/** The pen's simplifier, the eraser's hit-test and the minimap's ink clipping. */
class InkGeometryTest {

    @Test
    void simplifyDropsRepeatsAndStraightRuns() {
        int[] raw = {0, 0, 0, 0, 1, 0, 2, 0, 3, 0, 3, 0, 4, 0};
        assertArrayEquals(new int[] {0, 0, 4, 0}, InkGeometry.simplify(raw, 0.5, 64), "a straight line is two points");
        int[] corner = {0, 0, 5, 0, 10, 0, 10, 5, 10, 10};
        assertArrayEquals(new int[] {0, 0, 10, 0, 10, 10}, InkGeometry.simplify(corner, 0.5, 64), "corners stay");
        assertArrayEquals(new int[0], InkGeometry.simplify(new int[] {1}, 1, 64), "a dangling value is dropped");
        assertArrayEquals(new int[] {3, 4}, InkGeometry.simplify(new int[] {3, 4, 3, 4}, 1, 64));
    }

    @Test
    void simplifyAlwaysFitsTheCapAndKeepsTheEnds() {
        int n = 2000;
        int[] wiggle = new int[n * 2];
        for (int i = 0; i < n; i++) {
            wiggle[i * 2] = i;
            wiggle[i * 2 + 1] = (int) Math.round(Math.sin(i * 0.37) * 40 + (i % 7));
        }
        int[] out = InkGeometry.simplifyStroke(wiggle, 0.25);
        assertTrue(out.length / 2 <= InkLimits.MAX_POINTS, "at most " + InkLimits.MAX_POINTS + " points");
        assertTrue(out.length / 2 >= 2);
        assertEquals(wiggle[0], out[0]);
        assertEquals(wiggle[1], out[1]);
        assertEquals(wiggle[n * 2 - 2], out[out.length - 2]);
        assertEquals(wiggle[n * 2 - 1], out[out.length - 1]);
        assertTrue(InkItem.stroke(0, 1, out).valid(), "a simplified stroke is a valid item");
    }

    @Test
    void toleranceFollowsTheZoom() {
        assertEquals(0.5, InkGeometry.toleranceFor(0.01));
        assertEquals(4.0, InkGeometry.toleranceFor(4.0));
        assertEquals(64.0, InkGeometry.toleranceFor(1000));
    }

    @Test
    void eraserHitsLinesZonesAndNotes() {
        InkItem stroke = InkItem.stroke(0, 1, 0, 0, 10, 0);
        assertTrue(InkGeometry.hits(stroke, 5.5, 0.5, 0.1), "on the line");
        assertTrue(InkGeometry.hits(stroke, 5.5, 1.5, 1.0), "within reach");
        assertFalse(InkGeometry.hits(stroke, 5.5, 4.5, 1.0), "out of reach");
        assertFalse(InkGeometry.hits(stroke, 14.5, 0.5, 1.0), "past the end");
        InkItem thick = InkItem.stroke(0, 3, 0, 0, 10, 0);
        assertTrue(InkGeometry.hits(thick, 5.5, 2.5, 0.6), "a wider pen is easier to hit");
        InkItem zone = InkItem.zone(0, 0, 0, 20, 0, 20, 20, 0, 20);
        assertTrue(InkGeometry.hits(zone, 10.5, 10.5, 0.1), "inside a zone");
        assertTrue(InkGeometry.hits(zone, 0.5, 10.5, 0.1), "on its closing edge");
        assertFalse(InkGeometry.hits(zone, 30.5, 10.5, 1.0), "outside");
        InkItem note = InkItem.note(0, 7, 7, "x");
        assertTrue(InkGeometry.hits(note, 7.5, 8.5, 1.0));
        assertFalse(InkGeometry.hits(note, 7.5, 12.5, 1.0));
        assertTrue(InkGeometry.inside(zone, 1, 1));
        assertFalse(InkGeometry.inside(zone, -1, 1));
    }

    @Test
    void theTopmostItemIsErasedFirst() {
        InkItem under = InkItem.zone(0, 0, 0, 20, 0, 20, 20);
        InkItem over = InkItem.stroke(0, 1, 0, 5, 20, 5);
        assertEquals(1, InkGeometry.hitIndex(List.of(under, over), 10.5, 5.5, 0.5));
        assertEquals(0, InkGeometry.hitIndex(List.of(under, over), 15.5, 2.5, 0.2));
        assertEquals(-1, InkGeometry.hitIndex(List.of(under, over), -50, -50, 1));
        assertEquals(1.0, InkGeometry.segmentDistance(0, 1, -5, 0, 5, 0), 1e-9);
    }

    @Test
    void minimapInkIsClippedToTheShape() {
        MinimapFrame f = new MinimapFrame();
        // square, half-side 10: a line straight through is cut at both edges
        assertTrue(f.clip(-30, 0, 30, 0, false, 10));
        assertEquals(-10f, f.clipAx(), 1e-4);
        assertEquals(10f, f.clipBx(), 1e-4);
        assertFalse(f.clip(-30, 20, 30, 20, false, 10), "outside the square");
        // round, radius 10: cut on the circle
        assertTrue(f.clip(0, 0, 0, 30, true, 10));
        assertEquals(0f, f.clipAy(), 1e-4);
        assertEquals(10f, f.clipBy(), 1e-4);
        assertFalse(f.clip(9, 9, 9, 30, true, 10), "the square's corner is not on a round map");
        assertTrue(f.clip(1, 1, 2, 2, true, 10), "inside stays whole");
        assertEquals(2f, f.clipBx(), 1e-4);
    }

    @Test
    void minimapInkLeavesRoomForMarkersAndTheArrow() {
        MinimapFrame f = new MinimapFrame();
        for (int i = 0; i < MinimapFrame.INK_CAPACITY + 10; i++) {
            f.addInk(0, 0, 1, 1, 0xFFFFFFFF, 1f);
        }
        assertEquals(MinimapFrame.INK_CAPACITY, f.inkCount());
        for (int i = 0; i < 40; i++) {
            f.addMarker(0.5, 0.5, 0xFFFFFFFF);
        }
        MinimapLayout l = new MinimapLayout();
        l.size = 128;
        f.update(l, false, false, 0f, 0, 0, 1f, 256, za.co.neroland.neromaps.settings.MinimapSettings.Border.NONE,
                false);
        QuadBatch b = f.overlay;
        assertTrue(b.quads <= b.capacity);
        int dots = 0;
        for (int q = 0; q < b.quads; q++) {
            if (b.uv[q * 8] == Sprites.DOT_U0) {
                dots++;
            }
        }
        assertEquals(40, dots, "every marker still drawn under a full load of ink");
        // the arrow is the last quad, so it was never crowded out
        assertEquals(Sprites.ARROW_U0, b.uv[(b.quads - 1) * 8], 1e-6);
    }
}

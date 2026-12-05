package za.co.neroland.neromaps.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.settings.MinimapSettings;

/** The Lifeline: ring maths and clipping, the nearest safe point, the no-return rule and the colour states. */
class RangeGeometryTest {

    @Test
    void theRingIsHalfTheReach() {
        assertEquals(150, RangeGeometry.ringRadius(300), 1e-9, "there and back");
        assertEquals(0, RangeGeometry.ringRadius(-5), 1e-9);
    }

    @Test
    void theSmallestReachInThisDimensionIsShown() {
        int[] reach = {500, 120, 80};
        String[] dims = {"minecraft:overworld", "minecraft:overworld", "minecraft:the_nether"};
        assertEquals(1, RangeGeometry.pick(reach, dims, 3, "minecraft:overworld"));
        assertEquals(2, RangeGeometry.pick(reach, dims, 3, "minecraft:the_nether"));
        assertEquals(-1, RangeGeometry.pick(reach, dims, 3, "minecraft:the_end"));
        assertEquals(-1, RangeGeometry.pick(reach, dims, 0, "minecraft:overworld"));
    }

    @Test
    void aWholeRingInsideHasEverySegment() {
        float[] out = new float[RangeGeometry.RING_SEGMENTS * RangeGeometry.RING_STRIDE];
        assertEquals(RangeGeometry.RING_SEGMENTS, RangeGeometry.ring(30, 40, true, out));
        assertEquals(RangeGeometry.RING_SEGMENTS, RangeGeometry.ring(30, 40, false, out));
        for (int i = 0; i < RangeGeometry.RING_SEGMENTS; i++) {
            float x = out[i * 4];
            float y = out[i * 4 + 1];
            assertEquals(30, Math.sqrt(x * x + y * y), 1e-3, "every vertex on the circle");
        }
        // consecutive segments join up and the ring closes
        assertEquals(out[2], out[4], 1e-5);
        int last = (RangeGeometry.RING_SEGMENTS - 1) * 4;
        assertEquals(out[0], out[last + 2], 1e-4);
        assertEquals(out[1], out[last + 3], 1e-4);
    }

    @Test
    void aRoundMapShowsARingOnlyWhenItFits() {
        float[] out = new float[RangeGeometry.RING_SEGMENTS * RangeGeometry.RING_STRIDE];
        assertEquals(RangeGeometry.RING_INSIDE, RangeGeometry.ringPlacement(40, 40, true));
        assertEquals(RangeGeometry.RING_NONE, RangeGeometry.ringPlacement(41, 40, true));
        assertEquals(0, RangeGeometry.ring(50, 40, true, out), "larger than a round view: nothing drawn");
        assertEquals(0, RangeGeometry.ring(0, 40, true, out));
    }

    @Test
    void aSquareMapClipsACrossingRingToItsEdges() {
        float[] out = new float[RangeGeometry.RING_SEGMENTS * RangeGeometry.RING_STRIDE];
        assertEquals(RangeGeometry.RING_CROSSING, RangeGeometry.ringPlacement(50, 40, false));
        assertEquals(RangeGeometry.RING_NONE, RangeGeometry.ringPlacement(57, 40, false), "past the corners");
        int n = RangeGeometry.ring(50, 40, false, out);
        assertTrue(n > 0 && n < RangeGeometry.RING_SEGMENTS, "only the corner arcs remain");
        for (int i = 0; i < n * 4; i++) {
            assertTrue(Math.abs(out[i]) <= 40 + 1e-3, "inside the square");
        }
        assertEquals(0, RangeGeometry.ring(60, 40, false, out));
    }

    @Test
    void squareClipCutsAtTheEdge() {
        float[] o = new float[4];
        assertTrue(RangeGeometry.clipSquare(0, 0, 20, 0, 10, o, 0));
        assertEquals(10, o[2], 1e-5);
        assertFalse(RangeGeometry.clipSquare(15, 15, 20, 20, 10, o, 0));
        assertTrue(RangeGeometry.clipSquare(-20, 5, 20, 5, 10, o, 0));
        assertEquals(-10, o[0], 1e-5);
        assertEquals(10, o[2], 1e-5);
    }

    @Test
    void theNearestSafePointWins() {
        int[] safe = {100, 0, 10, 10, -50, -50};
        assertEquals(1, RangeGeometry.nearestSafe(safe, 0, 0));
        assertEquals(0, RangeGeometry.nearestSafe(safe, 90, 0));
        assertEquals(-1, RangeGeometry.nearestSafe(new int[0], 0, 0));
        assertEquals(5, RangeGeometry.distance(3, 4, 0.5, 0.5), 1e-9, "to the block centre");
    }

    @Test
    void pointOfNoReturnIsASafePointBeyondTheWholeReach() {
        assertTrue(RangeGeometry.pastNoReturn(100, 101));
        assertFalse(RangeGeometry.pastNoReturn(100, 100), "just reachable");
        assertFalse(RangeGeometry.pastNoReturn(100, Double.NaN), "no safe point: never");
    }

    @Test
    void colourStatesAtTheThresholds() {
        assertEquals(RangeGeometry.NORMAL, RangeGeometry.state(200, 50, 20));
        assertEquals(RangeGeometry.WARN, RangeGeometry.state(50, 50, 20), "at the warning distance");
        assertEquals(RangeGeometry.WARN, RangeGeometry.state(49, 50, Double.NaN));
        assertEquals(RangeGeometry.NO_RETURN, RangeGeometry.state(200, 50, 250), "no return beats normal");
        assertEquals(RangeGeometry.NO_RETURN, RangeGeometry.state(40, 50, 60), "and warning");
        assertEquals(RangeGeometry.CALM, RangeGeometry.colour(RangeGeometry.NORMAL, 0, 0, true));
        assertEquals(0xFF112233, RangeGeometry.colour(RangeGeometry.NORMAL, 0x112233, 0, true));
        assertEquals(RangeGeometry.AMBER, RangeGeometry.colour(RangeGeometry.WARN, 0x112233, 0, true));
        assertEquals(RangeGeometry.RED, RangeGeometry.colour(RangeGeometry.NO_RETURN, 0, 0.3, false), "steady");
        int pulsing = RangeGeometry.colour(RangeGeometry.NO_RETURN, 0, RangeGeometry.PULSE_SECONDS / 2, true);
        assertTrue((pulsing >>> 24) < 0xFF, "pulses with animations on");
        assertEquals(RangeGeometry.RED & 0xFFFFFF, pulsing & 0xFFFFFF);
    }

    @Test
    void aSafePointOnTheMapIsMarkedInPlaceElseOnTheRim() {
        float[] m = new float[4];
        assertEquals(RangeGeometry.MARK_INSIDE, RangeGeometry.safeMark(10, -5, 40, true, m));
        assertEquals(10, m[0], 1e-5);
        assertEquals(RangeGeometry.MARK_EDGE, RangeGeometry.safeMark(100, 0, 40, true, m));
        assertEquals(40, m[0], 1e-4);
        assertEquals(1, m[2], 1e-5, "points towards it");
        // square: a diagonal point lands on the corner region, on the square's edge
        assertEquals(RangeGeometry.MARK_EDGE, RangeGeometry.safeMark(100, 100, 40, false, m));
        assertEquals(40, m[0], 1e-3);
        assertEquals(40, m[1], 1e-3);
        assertEquals(RangeGeometry.MARK_INSIDE, RangeGeometry.safeMark(39, 39, 40, false, m), "a corner is inside");
        assertEquals(RangeGeometry.MARK_EDGE, RangeGeometry.safeMark(39, 39, 40, true, m), "but not on a round map");
    }

    @Test
    void theMinimapDrawsLinesAndTheLifelineButNeverCrowdsOutTheArrow() {
        MinimapFrame f = new MinimapFrame();
        for (int i = 0; i < FlowGeometry.MINIMAP_CAP; i++) {
            f.lines.add(-10, i % 20, 10, i % 20, 0xFF00FF00);
        }
        for (int i = 0; i < MinimapFrame.INK_CAPACITY; i++) {
            f.addInk(0, 0, 1, 1, 0xFFFFFFFF, 1f);
        }
        for (int i = 0; i < 200; i++) {
            f.addMarker(0.5, 0.5, 0xFFFFFFFF);
        }
        f.ringBlocks = 20;
        f.ringColour = 0xFF123457;
        f.safeShown = true;
        f.safeX = 500;
        f.safeZ = 0;
        f.safeColour = 0xFFFFB000;
        MinimapLayout l = new MinimapLayout();
        l.size = 128;
        f.update(l, true, false, 0f, 0, 0, 1f, 256, MinimapSettings.Border.NERO, false);
        QuadBatch b = f.overlay;
        assertTrue(b.quads <= b.capacity);
        int ring = 0;
        int dots = 0;
        for (int q = 0; q < b.quads; q++) {
            if (b.colour[q] == 0xFF123457) {
                ring++;
            }
            if (b.uv[q * 8] == Sprites.DOT_U0) {
                dots++;
            }
        }
        assertEquals(RangeGeometry.RING_SEGMENTS, ring, "the whole ring under a full load of lines and ink");
        assertEquals(200, dots, "every marker");
        assertEquals(Sprites.ARROW_U0, b.uv[(b.quads - 1) * 8], 1e-6, "the player arrow last");
    }

    @Test
    void aTriangleIsWoundLikeARect() {
        QuadBatch b = new QuadBatch(4);
        MinimapFrame.triangle(b, 0, 0, 10, 0, 0, 10, -1);
        MinimapFrame.triangle(b, 0, 0, 0, 10, 10, 0, -1);
        for (int q = 0; q < 2; q++) {
            int o = q * 8;
            float cross = (b.xy[o + 2] - b.xy[o]) * (b.xy[o + 5] - b.xy[o + 3])
                    - (b.xy[o + 3] - b.xy[o + 1]) * (b.xy[o + 4] - b.xy[o + 2]);
            assertTrue(cross < 0, "same winding as QuadBatch.rect");
        }
    }
}

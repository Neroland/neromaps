package za.co.neroland.neromaps.engine;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.network.Payloads;

/** The Star Chart's layout: deterministic, no overlap, hit-testing, bounds and the enter rule. */
class StarChartLayoutTest {

    private static Payloads.Body body(String id, String parent, int orbit, int size, int kind, String dim,
            boolean visited) {
        return new Payloads.Body(id, dim, parent, orbit, size, kind, "neromaps:generic", Payloads.Label.NONE, visited);
    }

    private static List<Payloads.Body> system(int children) {
        List<Payloads.Body> out = new ArrayList<>();
        out.add(body("s:sun", "", 0, 12, StarChartLayout.STAR, "", true));
        for (int i = 0; i < children; i++) {
            out.add(body("s:p" + i, "s:sun", i % 4, 4 + i % 8, StarChartLayout.PLANET, "s:dim" + i, i % 2 == 0));
            out.add(body("s:m" + i, "s:p" + i, 0, 2, StarChartLayout.MOON, "", false));
        }
        out.add(body("s:station", "s:p0", 1, 3, StarChartLayout.STATION, "s:orbit", true));
        return out;
    }

    private static double[] pos(StarChartLayout l, double t, boolean animate) {
        double[] p = new double[l.size() * 2];
        l.positions(t, animate, p);
        return p;
    }

    @Test
    void theSameChartLaysOutTheSameWayInAnyOrder() {
        List<Payloads.Body> a = system(6);
        List<Payloads.Body> b = new ArrayList<>(a);
        Collections.reverse(b);
        StarChartLayout la = StarChartLayout.of(a);
        StarChartLayout lb = StarChartLayout.of(b);
        double[] pa = pos(la, 0, false);
        double[] pb = pos(lb, 0, false);
        for (int i = 0; i < la.size(); i++) {
            int j = lb.indexOf(la.body(i).id());
            assertEquals(pa[i * 2], pb[j * 2], 1e-9);
            assertEquals(pa[i * 2 + 1], pb[j * 2 + 1], 1e-9);
        }
        assertArrayEquals(pa, pos(StarChartLayout.of(a), 0, false), "deterministic");
    }

    @Test
    void theRootSitsAtTheCentreAndRingsGrowOutward() {
        StarChartLayout l = StarChartLayout.of(system(8));
        double[] p = pos(l, 0, false);
        int root = l.indexOf("s:sun");
        assertEquals(root, l.root());
        assertEquals(0, p[root * 2], 1e-9);
        assertEquals(0, p[root * 2 + 1], 1e-9);
        double r0 = l.ringRadius(l.indexOf("s:p0")); // orbit 0
        double r1 = l.ringRadius(l.indexOf("s:p1")); // orbit 1
        double r3 = l.ringRadius(l.indexOf("s:p3")); // orbit 3
        assertTrue(r0 > l.radius(root), "the first ring clears the star");
        assertTrue(r1 > r0 && r3 > r1, "higher orbit slots lie further out");
        assertEquals(r0, l.ringRadius(l.indexOf("s:p4")), 1e-9, "same slot, same ring");
        double moon = l.ringRadius(l.indexOf("s:m0"));
        assertTrue(moon > 0 && moon < r0, "moons ride small rings about their planet");
        assertTrue(l.extent() >= r3);
    }

    @Test
    void noTwoBodiesOverlapWithUpToTwelveChildren() {
        for (int n = 1; n <= 12; n++) {
            StarChartLayout l = StarChartLayout.of(system(n));
            for (double t : new double[] {0, 37.5, 900}) {
                double[] p = pos(l, t, true);
                for (int i = 0; i < l.size(); i++) {
                    for (int j = i + 1; j < l.size(); j++) {
                        double dx = p[i * 2] - p[j * 2];
                        double dy = p[i * 2 + 1] - p[j * 2 + 1];
                        assertTrue(Math.sqrt(dx * dx + dy * dy) >= l.radius(i) + l.radius(j),
                                n + " children: " + l.body(i).id() + " overlaps " + l.body(j).id() + " at " + t);
                    }
                }
            }
        }
    }

    @Test
    void driftOnlyWithAnimation() {
        StarChartLayout l = StarChartLayout.of(system(3));
        assertArrayEquals(pos(l, 0, false), pos(l, 500, false));
        assertFalse(java.util.Arrays.equals(pos(l, 0, true), pos(l, 500, true)));
    }

    @Test
    void hitTestFindsTheBodyUnderThePointer() {
        StarChartLayout l = StarChartLayout.of(system(4));
        double[] p = pos(l, 0, false);
        int planet = l.indexOf("s:p2");
        assertEquals(planet, l.hit(p, p[planet * 2] + 1, p[planet * 2 + 1], 0));
        assertEquals(l.root(), l.hit(p, 0, 0, 0));
        assertEquals(-1, l.hit(p, l.extent() + 500, 0, 2));
    }

    @Test
    void boundsAndZoomAreClamped() {
        StarChartLayout l = StarChartLayout.of(system(5));
        assertEquals(l.extent(), l.clampPan(1e9), 1e-9);
        assertEquals(-l.extent(), l.clampPan(-1e9), 1e-9);
        assertEquals(StarChartLayout.MAX_ZOOM, StarChartLayout.clampZoom(100));
        assertEquals(StarChartLayout.MIN_ZOOM, StarChartLayout.clampZoom(0));
        double z = l.fitZoom(200, 150);
        assertTrue(z * l.extent() <= 150 || z == StarChartLayout.MIN_ZOOM);
    }

    @Test
    void loopsAndOrphansStillLayOut() {
        List<Payloads.Body> b = List.of(body("a:x", "a:y", 0, 3, StarChartLayout.PLANET, "", true),
                body("a:y", "a:x", 0, 3, StarChartLayout.PLANET, "", true),
                body("a:z", "a:missing", 2, 3, StarChartLayout.MOON, "", true));
        StarChartLayout l = StarChartLayout.of(b);
        assertTrue(l.root() >= 0);
        for (int i = 0; i < l.size(); i++) {
            int at = i;
            int steps = 0;
            while (at >= 0 && steps++ < 10) {
                at = l.parent(at);
            }
            assertTrue(at < 0, "every chain ends at the root");
        }
        assertEquals(0, StarChartLayout.of(List.of()).extent());
        assertEquals(-1, StarChartLayout.of(List.of()).root());
    }

    @Test
    void onlyVisitedMappedBodiesCanBeEntered() {
        Payloads.Body visited = body("s:p", "", 0, 3, StarChartLayout.PLANET, "s:dim", true);
        Payloads.Body unvisited = body("s:q", "", 0, 3, StarChartLayout.PLANET, "s:dim", false);
        Payloads.Body noDim = body("s:r", "", 0, 3, StarChartLayout.PLANET, "", true);
        assertTrue(StarChartLayout.enterable(visited, d -> d.equals("s:dim")));
        assertFalse(StarChartLayout.enterable(visited, d -> false), "the world map cannot show it");
        assertFalse(StarChartLayout.enterable(unvisited, d -> true));
        assertFalse(StarChartLayout.enterable(noDim, d -> true));
    }

    @Test
    void youAreHerePrefersAStation() {
        StarChartLayout l = StarChartLayout.of(List.of(
                body("s:p", "", 0, 3, StarChartLayout.PLANET, "s:dim", true),
                body("s:st", "s:p", 0, 3, StarChartLayout.STATION, "s:dim", true)));
        assertEquals(l.indexOf("s:st"), l.here("s:dim"));
        assertEquals(-1, l.here("s:else"));
    }
}

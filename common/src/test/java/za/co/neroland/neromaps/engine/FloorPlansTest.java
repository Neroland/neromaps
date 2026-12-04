package za.co.neroland.neromaps.engine;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Floor plans: inside tests, clustering, floors, the plan for a position, the world-map cluster and the indoor mode. */
class FloorPlansTest {

    static FloorPlans.Room rect(String layer, String key, int x0, int z0, int x1, int z1, int minY, int maxY) {
        return new FloorPlans.Room(layer, key, FloorPlans.RECT, new int[] {x0, z0, x1, z1}, minY, maxY, 0xFF336699);
    }

    /** A three-floor ruin at the origin: two rooms on the ground floor, one above, one in the cellar. */
    static List<FloorPlans.Room> ruin() {
        return List.of(rect("ruins", "a", 0, 0, 9, 9, 60, 64), rect("ruins", "b", 12, 0, 20, 9, 60, 65),
                rect("ruins", "c", 0, 0, 20, 9, 66, 70), rect("ruins", "d", 0, 0, 9, 9, 50, 58));
    }

    @Test
    void insideEveryShape() {
        assertTrue(FloorPlans.inside(FloorPlans.RECT, new int[] {0, 0, 9, 9}, 9.9, 0));
        assertFalse(FloorPlans.inside(FloorPlans.RECT, new int[] {0, 0, 9, 9}, 10.0, 0));
        assertTrue(FloorPlans.inside(FloorPlans.CIRCLE, new int[] {0, 0, 5}, 4.0, 0.5));
        assertFalse(FloorPlans.inside(FloorPlans.CIRCLE, new int[] {0, 0, 5}, 6.0, 0.5));
        assertTrue(FloorPlans.inside(FloorPlans.CHUNKS, new int[] {1, -1}, 20, -3));
        assertFalse(FloorPlans.inside(FloorPlans.CHUNKS, new int[] {1, -1}, 20, 3));
        int[] tri = {0, 0, 10, 0, 0, 10};
        assertTrue(FloorPlans.inside(FloorPlans.POLYGON, tri, 2, 2));
        assertFalse(FloorPlans.inside(FloorPlans.POLYGON, tri, 8, 8));
        assertFalse(FloorPlans.inside(FloorPlans.POLYGON, new int[] {0, 0, 1, 1}, 0.5, 0.5), "two points: no inside");
        assertArrayEquals(new int[] {16, -16, 31, -1}, FloorPlans.box(FloorPlans.CHUNKS, new int[] {1, -1}));
        FloorPlans.Room r = rect("l", "k", 0, 0, 4, 4, 10, 12);
        assertTrue(FloorPlans.contains(r, 2, 12.9, 2));
        assertFalse(FloorPlans.contains(r, 2, 13, 2));
        assertFalse(FloorPlans.contains(r, 2, 9.5, 2));
    }

    @Test
    void floorsMergeOverlappingBands() {
        List<int[]> floors = FloorPlans.floors(ruin());
        assertEquals(3, floors.size());
        assertArrayEquals(new int[] {50, 58}, floors.get(0));
        assertArrayEquals(new int[] {60, 65}, floors.get(1), "60..64 and 60..65 are one floor");
        assertArrayEquals(new int[] {66, 70}, floors.get(2));
        assertTrue(FloorPlans.sameFloor(new int[] {0, 9}, new int[] {4, 9}), "6 of the shorter 6: same floor");
        assertFalse(FloorPlans.sameFloor(new int[] {0, 9}, new int[] {8, 17}), "2 of 10: different floors");
        assertFalse(FloorPlans.sameFloor(new int[] {0, 3}, new int[] {2, 5}), "exactly half is not more than half");
        assertEquals(2, FloorPlans.floorOfY(floors, 67.5));
        assertEquals(-1, FloorPlans.floorOfY(floors, 59));
    }

    @Test
    void thePlanForAPosition() {
        FloorPlans.Plan p = FloorPlans.plan(ruin(), 5, 62, 5);
        assertNotNull(p);
        assertEquals(4, p.cluster().size());
        assertEquals(3, p.floors().size());
        assertEquals(1, p.floor());
        assertEquals("a", p.inside().key());
        assertEquals(List.of("a", "b"), p.rooms().stream().map(FloorPlans.Room::key).sorted().toList(),
                "only the current floor's rooms are drawn");
        assertArrayEquals(new int[] {2, 3}, FloorPlans.label(p.floor(), p.floors().size()));
        FloorPlans.Plan up = FloorPlans.plan(ruin(), 15, 68, 5);
        assertNotNull(up);
        assertEquals(2, up.floor());
        assertNull(FloorPlans.plan(ruin(), 5, 59, 5), "between floors: not inside any band");
        assertNull(FloorPlans.plan(ruin(), 50, 62, 5), "outside every shape");
    }

    @Test
    void clustersAreOneLayerWithinTheGap() {
        List<FloorPlans.Room> rooms = new ArrayList<>(ruin());
        rooms.add(rect("ruins", "far", 1000, 0, 1010, 10, 60, 64)); // another ruin
        rooms.add(rect("other_layer", "x", 0, 0, 9, 9, 60, 64)); // same place, other layer
        rooms.add(rect("ruins", "near", 20 + 97, 0, 130, 9, 60, 64)); // a 96-block gap: same structure
        FloorPlans.Plan p = FloorPlans.plan(rooms, 5, 62, 5);
        assertNotNull(p);
        List<String> keys = p.cluster().stream().map(FloorPlans.Room::key).toList();
        assertTrue(keys.contains("near"));
        assertFalse(keys.contains("far"));
        assertFalse(keys.contains("x"));
        assertEquals(96, FloorPlans.gap(rect("l", "a", 0, 0, 20, 9, 0, 1), rect("l", "b", 117, 0, 130, 9, 0, 1)));
        assertEquals(97, FloorPlans.gap(rect("l", "a", 0, 0, 20, 9, 0, 1), rect("l", "b", 118, 0, 130, 9, 0, 1)));
    }

    @Test
    void theWorldMapClusterUnderAPoint() {
        List<FloorPlans.Room> c = FloorPlans.clusterAt(ruin(), 10, 5);
        assertNotNull(c, "between two rooms, still inside the structure's box");
        assertEquals(4, c.size());
        assertNull(FloorPlans.clusterAt(ruin(), 200, 5));
        assertNull(FloorPlans.clusterAt(List.of(), 0, 0));
    }

    @Test
    void onlyTheNearestAreasAreLookedAt() {
        List<FloorPlans.Room> many = new ArrayList<>();
        for (int i = 0; i < FloorPlans.MAX_AREAS + 50; i++) {
            many.add(rect("l", "r" + i, i * 200, 0, i * 200 + 5, 5, 0, 10));
        }
        List<FloorPlans.Room> near = FloorPlans.nearest(many, 0, 0, FloorPlans.MAX_AREAS);
        assertEquals(FloorPlans.MAX_AREAS, near.size());
        assertEquals("r0", near.get(0).key());
        assertEquals("r" + (FloorPlans.MAX_AREAS + 10),
                FloorPlans.nearest(many, (FloorPlans.MAX_AREAS + 10) * 200 + 2, 2, 1).get(0).key(),
                "the cap is counted around the position");
        FloorPlans.Plan far = FloorPlans.plan(many, (FloorPlans.MAX_AREAS + 10) * 200 + 2, 5, 2);
        assertNotNull(far);
        assertEquals(1, far.cluster().size(), "rooms 200 blocks apart are separate structures");
    }

    @Test
    void indoorModeHasHysteresisAndFades() {
        FloorPlans.Mode m = new FloorPlans.Mode();
        assertFalse(m.update(false, 0));
        assertEquals(0f, m.blend(0, true));
        assertTrue(m.update(true, 1000), "enters at once");
        assertEquals(0f, m.blend(1000, true), 1e-6f);
        assertEquals(0.5f, m.blend(1125, true), 1e-6f);
        assertEquals(1f, m.blend(1250, true), 1e-6f);
        assertEquals(1f, m.blend(1000, false), "no animation: jumps");
        assertTrue(m.update(false, 2000));
        assertTrue(m.update(false, 3000), "still indoor 2 s after the last time inside");
        assertTrue(m.update(true, 3500), "back inside: the timer starts again");
        assertTrue(m.update(false, 5400));
        assertFalse(m.update(false, 5501), "leaves after more than 2 s outside");
        assertEquals(1f, m.blend(5501, true), 1e-6f);
        assertEquals(0f, m.blend(5751, true), 1e-6f);
        m.reset();
        assertFalse(m.indoor());
    }
}

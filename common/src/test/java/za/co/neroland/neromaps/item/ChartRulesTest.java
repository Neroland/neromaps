package za.co.neroland.neromaps.item;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.store.ExploredMap;
import za.co.neroland.neromaps.store.Waypoint;

/** Drawing a chart (own explored chunks only) and reading one (new chunks, idempotence, the waypoint cap). */
class ChartRulesTest {

    static final String OW = "minecraft:overworld";

    static Waypoint wp(int id, String name, String dim, int x, int y, int z) {
        return new Waypoint(id, Waypoint.DEFAULT_SET, name, 0xFFFFFF, Waypoint.DEFAULT_ICON, dim, x, y, z, false, false,
                false);
    }

    @Test
    void drawingCopiesOnlyTheDrawersOwnChunksInTheSquare() {
        ExploredMap own = new ExploredMap();
        own.mark(OW, 0, 0, 4096);
        own.mark(OW, 15, 15, 4096);
        own.mark(OW, -16, -16, 4096);
        own.mark(OW, 16, 0, 4096); // just outside (the square is -16..15 around chunk 0)
        own.mark("minecraft:the_nether", 1, 1, 4096); // another dimension
        ExploredMap someoneElse = new ExploredMap();
        someoneElse.mark(OW, 5, 5, 4096);
        ChartData c = ChartRules.draw(own, OW, 0, 0, null);
        assertTrue(c.readable());
        assertEquals(-16, c.originX());
        assertEquals(-16, c.originZ());
        assertEquals(3, c.chunkCount());
        assertTrue(c.covers(0, 0));
        assertTrue(c.covers(15, 15));
        assertTrue(c.covers(-16, -16));
        assertFalse(c.covers(16, 0));
        assertFalse(c.covers(5, 5), "another player's chunk never reaches the chart");
        assertFalse(c.covers(1, 1));
    }

    @Test
    void theMarkIsOneOfTheDrawersOwnWaypointsInTheSquare() {
        List<Waypoint> own = List.of(wp(1, "Home", OW, 10, 64, 10), wp(2, "Far", OW, 5000, 64, 0),
                wp(3, "Nether", "minecraft:the_nether", 10, 64, 10));
        List<Waypoint> c = ChartRules.markCandidates(own, OW, 0, 0);
        assertEquals(1, c.size());
        assertEquals(1, c.get(0).id());
        ChartData.Mark m = ChartRules.markOf(c.get(0));
        assertNotNull(m);
        assertFalse(m.translated(), "a waypoint name is player text");
        assertEquals("Home", m.label());
        assertEquals(64, m.y().getAsInt());
        ChartData chart = ChartRules.draw(new ExploredMap(), OW, 0, 0, m);
        assertEquals(m, chart.mark());
        // a mark outside the square is dropped
        ChartData.Mark far = ChartRules.markOf(own.get(1));
        assertNull(ChartRules.draw(new ExploredMap(), OW, 0, 0, far).mark());
    }

    @Test
    void readingCountsNewChunksAndIsIdempotent() {
        ChartData chart = ChartRules.draw(explored(OW, 0, 0, 1, 0, 2, 0), OW, 0, 0, null);
        ExploredMap reader = explored(OW, 1, 0);
        assertEquals(2, ChartRules.newChunks(chart, reader));
        int first = ChartRules.applyCoverage(chart, (x, z) -> reader.mark(OW, x, z, 4096));
        assertEquals(2, first);
        assertEquals(0, ChartRules.newChunks(chart, reader));
        int second = ChartRules.applyCoverage(chart, (x, z) -> reader.mark(OW, x, z, 4096));
        assertEquals(0, second, "reading the same chart twice changes nothing");
    }

    @Test
    void theMarkRespectsTheWaypointCapAndIsNotAddedTwice() {
        ChartData chart = ChartData.of(OW, -16, -16, null,
                new ChartData.Mark(10, OptionalInt.of(64), 10, "Camp", false));
        List<Waypoint> own = new ArrayList<>();
        assertEquals(ChartRules.MarkOutcome.ADDED, ChartRules.markPlan(chart, own, 2));
        own.add(wp(1, "Camp", OW, 10, 64, 10));
        assertEquals(ChartRules.MarkOutcome.ALREADY, ChartRules.markPlan(chart, own, 2));
        List<Waypoint> full = List.of(wp(1, "A", OW, 0, 0, 0), wp(2, "B", OW, 1, 1, 1));
        assertEquals(ChartRules.MarkOutcome.LIMIT, ChartRules.markPlan(chart, full, 2));
        assertEquals(ChartRules.MarkOutcome.NONE, ChartRules.markPlan(ChartData.of(OW, 0, 0, null, null), own, 2));
        // without a height, any waypoint on the column counts
        ChartData noY = ChartData.of(OW, -16, -16, null, new ChartData.Mark(10, OptionalInt.empty(), 10, "a.b", true));
        assertTrue(ChartRules.alreadyMarked(List.of(wp(1, "x", OW, 10, 200, 10)), OW, noY.mark()));
        assertFalse(ChartRules.alreadyMarked(List.of(wp(1, "x", "minecraft:the_nether", 10, 200, 10)), OW,
                noY.mark()));
    }

    @Test
    void waypointNames() {
        ChartData.Mark text = new ChartData.Mark(0, OptionalInt.empty(), 0, "Old mine", false);
        assertEquals("Old mine", ChartRules.waypointName(text, "ignored"));
        ChartData.Mark key = new ChartData.Mark(0, OptionalInt.empty(), 0, "neroruins.chart.sunken_vault", true);
        assertEquals("Sunken Vault Entrance", ChartRules.waypointName(key, "Sunken Vault Entrance"));
        assertEquals("sunken vault", ChartRules.waypointName(key, "neroruins.chart.sunken_vault"),
                "an untranslated key falls back to its last segment");
        assertEquals("sunken vault", ChartRules.waypointName(key, null));
        assertTrue(ChartRules.waypointName(key, "x".repeat(80)).length() <= 32);
    }

    @Test
    void originIsClampedToTheWorld() {
        assertEquals(-16, ChartRules.origin(0));
        assertEquals(ChartData.MAX_CHUNK, ChartRules.origin(Integer.MAX_VALUE));
        assertEquals(-ChartData.MAX_CHUNK, ChartRules.origin(Integer.MIN_VALUE));
    }

    static ExploredMap explored(String dim, int... xz) {
        ExploredMap m = new ExploredMap();
        for (int i = 0; i + 1 < xz.length; i += 2) {
            m.mark(dim, xz[i], xz[i + 1], 4096);
        }
        return m;
    }
}

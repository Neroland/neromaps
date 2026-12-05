package za.co.neroland.neromaps.server.tiles;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.tile.Fixtures;
import za.co.neroland.neromaps.tile.Tile;
import za.co.neroland.neromaps.tile.TileCodec;

/** The pure time-lapse rules: day stamping, when a snapshot is kept, which snapshot shows a day, request checks. */
class HistoryRulesTest {

    static Tile changed(Tile t, int x, int z) {
        Tile out = t.copy();
        int i = Tile.index(x, z);
        out.set(x, z, Tile.F_PRESENT, t.height[i] + 7, out.internBlock("minecraft:gold_block"),
                out.internBiome("minecraft:desert"), 0);
        return out;
    }

    @Test
    void daysAreUtcEpochDays() {
        assertEquals(0, HistoryRules.epochDay(0));
        assertEquals(0, HistoryRules.epochDay(HistoryRules.DAY_MILLIS - 1));
        assertEquals(1, HistoryRules.epochDay(HistoryRules.DAY_MILLIS));
        assertEquals(-1, HistoryRules.epochDay(-1), "before 1970 rounds down, never towards zero");
        // 2026-12-04T13:00Z
        assertEquals(java.time.LocalDate.of(2026, 12, 4).toEpochDay(),
                HistoryRules.epochDay(java.time.Instant.parse("2026-12-04T13:00:00Z").toEpochMilli()));
    }

    @Test
    void aSnapshotIsDueOncePerInterval() {
        assertTrue(HistoryRules.due(HistoryRules.NONE, 100, 7), "first snapshot of a tile");
        assertFalse(HistoryRules.due(100, 100, 7));
        assertFalse(HistoryRules.due(100, 106, 7));
        assertTrue(HistoryRules.due(100, 107, 7));
        assertFalse(HistoryRules.due(100, 100, 0), "an interval below one day acts as one day");
        assertTrue(HistoryRules.due(100, 101, 0));
    }

    @Test
    void onlyAChangedStoredTileIsKept() {
        byte[] a = TileCodec.encode(Fixtures.plains());
        byte[] b = TileCodec.encode(changed(Fixtures.plains(), 40, 40));
        assertFalse(HistoryRules.keep(null, b, HistoryRules.NONE, 100, 7), "first write: nothing to keep");
        assertTrue(HistoryRules.keep(a, b, HistoryRules.NONE, 100, 7), "first change of a tile");
        assertFalse(HistoryRules.keep(a, a.clone(), HistoryRules.NONE, 100, 7), "unchanged content");
        assertFalse(HistoryRules.keep(a, b, 98, 100, 7), "inside the interval");
        assertTrue(HistoryRules.keep(a, b, 93, 100, 7), "the interval passed");
        assertFalse(HistoryRules.keep(new byte[] {1, 2, 3}, b, HistoryRules.NONE, 100, 7), "unreadable header");
    }

    @Test
    void aLookWrittenTodayIsNeverKeptAsAnEarlierDay() {
        byte[] a = TileCodec.encode(Fixtures.plains());
        byte[] b = TileCodec.encode(changed(Fixtures.plains(), 40, 40));
        assertFalse(HistoryRules.keep(a, b, HistoryRules.NONE, 100, 1, true),
                "a tile filling in on its first day keeps nothing");
        assertTrue(HistoryRules.keep(a, b, HistoryRules.NONE, 100, 1, false), "a look that lasted into today");
        assertTrue(HistoryRules.keep(a, b, 99, 100, 1, false), "daily: yesterday's snapshot does not block today's");
        assertFalse(HistoryRules.keep(a, b, 100, 100, 1, false), "one snapshot per tile per day");
    }

    @Test
    void aDayIsShownByTheOldestSnapshotOnOrAfterIt() {
        int[] days = {10, 17, 24};
        assertEquals(0, HistoryRules.asOf(days, 3));
        assertEquals(0, HistoryRules.asOf(days, 10));
        assertEquals(1, HistoryRules.asOf(days, 11));
        assertEquals(2, HistoryRules.asOf(days, 24));
        assertEquals(-1, HistoryRules.asOf(days, 25), "later than every snapshot: the live tile");
        assertEquals(-1, HistoryRules.asOf(new int[0], 5));
    }

    @Test
    void newestKeepsTheLatestDaysAscending() {
        assertArrayEquals(new int[] {3, 4}, HistoryRules.newest(new int[] {1, 2, 3, 4}, 2));
        assertArrayEquals(new int[] {1, 2}, HistoryRules.newest(new int[] {1, 2}, 512));
        assertArrayEquals(new int[0], HistoryRules.newest(new int[] {1, 2}, -1));
    }

    @Test
    void requestsAreChecked() {
        assertTrue(HistoryRules.acceptTiles(true, 2, 0, 100, 100));
        assertTrue(HistoryRules.acceptTiles(true, 2, 2, 101, 100), "a client clock a day ahead");
        assertFalse(HistoryRules.acceptTiles(false, 2, 0, 100, 100), "policy off");
        assertFalse(HistoryRules.acceptTiles(true, 1, 0, 100, 100), "protocol 1");
        assertFalse(HistoryRules.acceptTiles(true, 2, 3, 100, 100), "LOD above the served range");
        assertFalse(HistoryRules.acceptTiles(true, 2, -1, 100, 100));
        assertFalse(HistoryRules.acceptTiles(true, 2, 0, 102, 100), "the future");
        assertFalse(HistoryRules.acceptTiles(true, 2, 0, -5, 100), "before 1970");
        assertTrue(HistoryRules.validDay(Integer.MAX_VALUE, Integer.MAX_VALUE), "no overflow");
    }
}

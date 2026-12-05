package za.co.neroland.neromaps.server.tiles;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import za.co.neroland.neromaps.cache.TileDiskCache;
import za.co.neroland.neromaps.fog.TileMask;
import za.co.neroland.neromaps.fog.Visibility;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.store.MapPlayerState;
import za.co.neroland.neromaps.tile.Fixtures;
import za.co.neroland.neromaps.tile.Tile;
import za.co.neroland.neromaps.tile.TileCodec;

/** The time-lapse store on a temporary directory: snapshots, day selection, eviction, index rebuild, corruption. */
class TileHistoryTest {

    static final String OW = "minecraft:overworld";
    static final String NETHER = "minecraft:the_nether";

    /** Mutable settings: tests move the clock and the cap. */
    static final class S implements TileHistory.Settings {
        boolean enabled = true;
        int interval = 7;
        long max = 64L << 20;
        int today = 20_000;

        public boolean enabled() { return enabled; }
        public int intervalDays() { return interval; }
        public long maxBytes() { return max; }
        public int today() { return today; }
    }

    static byte[] version(int n) {
        Tile t = Fixtures.plains();
        if (n > 0) {
            t = HistoryRulesTest.changed(t, n % 256, (n * 7) % 256);
        }
        return TileCodec.encode(t);
    }

    @Test
    void firstWriteUnchangedContentAndTheIntervalDecideWhatIsKept(@TempDir Path dir) {
        S s = new S();
        TileHistory h = new TileHistory(dir, s);
        h.captured(OW, 0, 0, null, version(0));
        assertEquals(0, h.snapshotCount(), "a tile's first capture has nothing to keep");
        h.captured(OW, 0, 0, version(0), version(0));
        assertEquals(0, h.snapshotCount(), "unchanged content keeps nothing");
        assertTrue(h.wants(OW, 0, 0));
        h.captured(OW, 0, 0, version(0), version(1));
        assertEquals(1, h.snapshotCount(), "the first change keeps the old look");
        assertEquals(s.today, h.newest(OW, 0, 0));
        assertFalse(h.wants(OW, 0, 0), "the store skips reading the old file inside the interval");
        h.captured(OW, 0, 0, version(1), version(2));
        assertEquals(1, h.snapshotCount(), "inside the interval");
        s.today += 7;
        h.captured(OW, 0, 0, version(2), version(3));
        assertEquals(2, h.snapshotCount());
        s.enabled = false;
        s.today += 7;
        assertFalse(h.wants(OW, 0, 0));
        h.captured(OW, 0, 0, version(3), version(4));
        assertEquals(2, h.snapshotCount(), "policy off keeps nothing");
    }

    @Test
    void aTileWrittenTodayKeepsItsLookOnlyOnceTheDayTurns(@TempDir Path dir) {
        S s = new S();
        s.interval = 1;
        TileHistory h = new TileHistory(dir, s);
        int d0 = s.today;
        // day 0: the tile is captured for the first time, then fills in as more of it is explored
        h.captured(OW, 0, 0, null, version(0));
        h.written(OW, 0, 0);
        assertTrue(h.wants(OW, 0, 0));
        h.captured(OW, 0, 0, version(0), version(1));
        h.written(OW, 0, 0);
        assertEquals(0, h.snapshotCount(), "a look from today is not an earlier day");
        assertEquals(0, h.dayCount());
        // day 1: the first change keeps the look the tile ended day 0 with
        s.today++;
        h.captured(OW, 0, 0, version(1), version(2));
        h.written(OW, 0, 0);
        assertEquals(1, h.snapshotCount());
        assertEquals(1, h.dayCount());
        assertArrayEquals(version(1), h.asOf(OW, 0, 0, d0).bytes(), "day 0 as it ended");
        h.captured(OW, 0, 0, version(2), version(3));
        assertEquals(1, h.snapshotCount(), "one snapshot per tile per day");
        // day 2: daily again, and another tile written only yesterday is kept too
        h.written(OW, 1, 0);
        s.today++;
        h.captured(OW, 0, 0, version(3), version(4));
        h.captured(OW, 1, 0, version(0), version(1));
        assertEquals(3, h.snapshotCount());
        assertArrayEquals(new int[] {d0 + 1, d0 + 2}, h.days(OW, 512));
        assertEquals(2, h.dayCount());
    }

    @Test
    void aDayShowsTheOldestSnapshotStampedOnOrAfterIt(@TempDir Path dir) throws Exception {
        S s = new S();
        TileHistory h = new TileHistory(dir, s);
        int d0 = s.today;
        h.captured(OW, 3, -2, version(0), version(1)); // v0 was the look up to d0
        s.today += 10;
        h.captured(OW, 3, -2, version(1), version(2)); // v1 up to d0 + 10
        assertArrayEquals(new int[] {d0, d0 + 10}, h.days(OW, 512));
        assertArrayEquals(new int[] {d0 + 10}, h.days(OW, 1));
        assertArrayEquals(new int[0], h.days(NETHER, 512));
        assertArrayEquals(version(0), h.asOf(OW, 3, -2, d0 - 100).bytes());
        assertArrayEquals(version(0), h.asOf(OW, 3, -2, d0).bytes());
        assertArrayEquals(version(1), h.asOf(OW, 3, -2, d0 + 1).bytes());
        assertNull(h.asOf(OW, 3, -2, d0 + 11), "later than every snapshot: the live tile answers");
        assertNull(h.asOf(OW, 0, 0, d0), "never kept");
    }

    @Test
    void evictionDropsTheOldestDaysFirstAcrossDimensions(@TempDir Path dir) {
        S s = new S();
        TileHistory h = new TileHistory(dir, s);
        int d0 = s.today;
        h.captured(NETHER, 0, 0, version(0), version(1)); // day d0, nether
        s.today++;
        h.captured(OW, 0, 0, version(0), version(1)); // day d0 + 1
        s.today++;
        h.captured(OW, 1, 0, version(0), version(1)); // day d0 + 2
        s.today++;
        h.captured(NETHER, 1, 0, version(0), version(1)); // day d0 + 3
        assertEquals(4, h.snapshotCount());
        long each = h.bytes() / 4;
        s.max = each * 3; // one over the cap: evicts down to 90 % of it, oldest first
        s.today++;
        h.captured(OW, 2, 0, version(0), version(1)); // day d0 + 4 tips it over
        // five equal snapshots over a cap of three: down to 90 % of the cap leaves two
        assertTrue(h.bytes() <= s.max - s.max / 10, "under 90 % of the cap: " + h.bytes());
        assertEquals(2, h.snapshotCount());
        assertNull(h.asOf(NETHER, 0, 0, d0), "the oldest day went first, whatever its dimension");
        assertNull(h.asOf(OW, 0, 0, d0), "then the next oldest");
        assertNull(h.asOf(OW, 1, 0, d0), "then the next");
        assertNotNull(h.asOf(NETHER, 1, 0, d0), "the two newest stay");
        assertNotNull(h.asOf(OW, 2, 0, d0));
        assertFalse(Files.exists(h.file(TileHistory.dimensionKey(NETHER), d0, 0, 0)), "the file went too");
        assertFalse(Files.exists(h.file(TileHistory.dimensionKey(NETHER), d0, 0, 0).getParent()),
                "and its empty day directory");
        assertEquals(3, h.counters()[2], "three evicted");
    }

    @Test
    void theIndexIsSavedLoadedAndRebuiltWhenMissingOrDamaged(@TempDir Path dir) throws IOException {
        S s = new S();
        TileHistory h = new TileHistory(dir, s);
        int d0 = s.today;
        h.captured(OW, 0, 0, version(0), version(1));
        h.captured(NETHER, -5, 9, version(0), version(2));
        h.saveIndex();
        Path index = dir.resolve(TileHistory.INDEX);
        assertTrue(Files.exists(index));

        TileHistory fromIndex = new TileHistory(dir, s);
        fromIndex.load();
        assertFalse(fromIndex.rebuilt(), "a good index is trusted");
        assertEquals(2, fromIndex.snapshotCount());
        assertEquals(h.bytes(), fromIndex.bytes());
        // a snapshot keeps the look being replaced (version 0), never the new one (live tile answers that)
        assertArrayEquals(version(0), fromIndex.asOf(NETHER, -5, 9, d0).bytes());
        assertArrayEquals(version(0), fromIndex.asOf(OW, 0, 0, d0).bytes());

        // the first change after a load deletes the index: it would no longer be true
        s.today += 7;
        fromIndex.captured(OW, 0, 0, version(1), version(3));
        assertFalse(Files.exists(index));

        // damaged index: rebuilt from the files, an interrupted write cleaned up, a foreign file left alone
        Files.write(index, new byte[] {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20});
        Path tmp = fromIndex.file(TileHistory.dimensionKey(OW), d0, 0, 0).resolveSibling("0.0.nmt.tmp");
        Files.write(tmp, new byte[] {1});
        Path foreign = dir.resolve("README.txt");
        Files.writeString(foreign, "x");
        TileHistory rebuilt = new TileHistory(dir, s);
        rebuilt.load();
        assertTrue(rebuilt.rebuilt());
        assertEquals(3, rebuilt.snapshotCount());
        assertArrayEquals(new int[] {d0, d0 + 7}, rebuilt.days(OW, 512));
        assertFalse(Files.exists(tmp));
        assertTrue(Files.exists(foreign));

        // missing index: the same
        Files.delete(index);
        TileHistory scanned = new TileHistory(dir, s);
        scanned.load();
        assertTrue(scanned.rebuilt());
        assertEquals(3, scanned.snapshotCount());
    }

    @Test
    void aCorruptSnapshotIsDeletedAndTheNextOneAnswers(@TempDir Path dir) throws IOException {
        S s = new S();
        TileHistory h = new TileHistory(dir, s);
        int d0 = s.today;
        h.captured(OW, 0, 0, version(0), version(1));
        s.today += 7;
        h.captured(OW, 0, 0, version(1), version(2));
        Path bad = h.file(TileHistory.dimensionKey(OW), d0, 0, 0);
        Files.write(bad, new byte[] {9, 9, 9});
        TileHistory.Snapshot snap = h.asOf(OW, 0, 0, d0);
        assertNotNull(snap);
        assertEquals(d0 + 7, snap.day(), "the next snapshot answers");
        assertFalse(Files.exists(bad));
        assertEquals(1, h.snapshotCount());
        assertEquals(1, h.counters()[1], "counted as corrupt");
        Files.delete(h.file(TileHistory.dimensionKey(OW), d0 + 7, 0, 0));
        assertNull(h.asOf(OW, 0, 0, d0), "a vanished file is forgotten");
        assertEquals(0, h.snapshotCount());
    }

    @Test
    void clearDeletesEverything(@TempDir Path dir) {
        S s = new S();
        TileHistory h = new TileHistory(dir.resolve("history"), s);
        h.captured(OW, 0, 0, version(0), version(1));
        h.saveIndex();
        h.clear();
        assertEquals(0, h.snapshotCount());
        assertEquals(0, h.bytes());
        assertFalse(Files.exists(dir.resolve("history")));
        TileHistory again = new TileHistory(dir.resolve("history"), s);
        again.load();
        assertEquals(0, again.snapshotCount());
    }

    @Test
    void historyIsMaskedExactlyLikeALiveTile(@TempDir Path dir) throws Exception {
        S s = new S();
        TileHistory h = new TileHistory(dir.resolve("history"), s);
        int d0 = s.today;
        byte[] old = version(0);
        h.captured(OW, 0, 0, old, version(1));
        TileDiskCache disk = new TileDiskCache(dir.resolve("tiles"), 64L << 20);
        disk.scan();
        ServerTileStore live = new ServerTileStore(disk, dir.resolve("tiles/minecraft/overworld"), 8L << 20,
                new CapturePerf(), k -> { });

        UUID viewer = UUID.randomUUID();
        MapPlayerState state = new MapPlayerState();
        state.markExplored(viewer, OW, 0, 0, 4096);
        state.markExplored(viewer, OW, 3, 5, 4096); // two chunks of the tile, nothing else
        Visibility v = Visibility.of(state, viewer, OW, false);
        TileMask mask = TileMask.of(v, 0, 0, 0);
        assertFalse(mask.all());
        assertFalse(mask.none());

        Payloads.HistoryTile ht = HistoryService.answer(h, live, OW, 0, 0, 0, d0, mask, 0L);
        TileService.Reply r = TileService.answer(new ServerTileStore.Encoded(old, TileCodec.contentHash(old)), mask, 0L);
        assertNotNull(ht);
        assertNotNull(r);
        assertEquals(r.etag(), ht.etag(), "the mixed etag of a live tile");
        assertArrayEquals(r.bytes(), ht.data(), "the masked bytes of a live tile");
        Tile seen = TileCodec.decode(ht.data());
        assertTrue(seen.present(Tile.index(3, 3)), "explored chunk (0,0)");
        assertTrue(seen.present(Tile.index(3 * 16 + 1, 5 * 16 + 1)), "explored chunk (3,5)");
        assertFalse(seen.present(Tile.index(100, 100)), "unexplored chunks are blank in the past too");

        Payloads.HistoryTile same = HistoryService.answer(h, live, OW, 0, 0, 0, d0, mask, ht.etag());
        assertNotNull(same);
        assertEquals(0, same.data().length, "an etag the client holds: unchanged");

        TileMask hidden = TileMask.of(Visibility.of(state, UUID.randomUUID(), OW, false), 0, 0, 0);
        assertTrue(hidden.none(), "another player explored nothing");

        Payloads.HistoryTile lod1 = HistoryService.answer(h, live, OW, 1, 0, 0, d0, TileMask.of(v, 1, 0, 0), 0L);
        assertNotNull(lod1, "higher levels are rebuilt from the day's LOD-0 tiles");
        assertNull(HistoryService.answer(h, live, OW, 0, 7, 7, d0, mask, 0L), "never captured: nothing");
    }
}

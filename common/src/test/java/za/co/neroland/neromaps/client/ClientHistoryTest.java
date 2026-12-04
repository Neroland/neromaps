package za.co.neroland.neromaps.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.tile.Fixtures;
import za.co.neroland.neromaps.tile.TileCodec;
import za.co.neroland.neromaps.tile.TileKey;

/** The client's time-lapse state: dates, the viewed day, the 64-tile memory-only cache and when it is dropped. */
class ClientHistoryTest {

    static final String OW = "minecraft:overworld";
    static final byte[] PLAINS = TileCodec.encode(Fixtures.plains());

    static Payloads.HistoryTile tile(int day, int tx, int tz) {
        return new Payloads.HistoryTile(OW, 0, tx, tz, day, 42L, PLAINS);
    }

    @Test
    void datesAreSortedAndBumpTheVersion() {
        ClientHistory h = new ClientHistory();
        assertNull(h.dates(OW), "not answered yet");
        int v = h.version();
        h.dates(new Payloads.HistoryDates(OW, new int[] {30, 10, 20}));
        assertArrayEquals(new int[] {10, 20, 30}, h.dates(OW));
        assertTrue(h.version() > v);
        int v2 = h.version();
        h.view(OW, 10);
        assertEquals(v2, h.version(), "moving the slider does not rebuild the screen");
    }

    @Test
    void onlyTilesForTheViewedDayAreHeld() {
        ClientHistory h = new ClientHistory();
        h.accept(tile(10, 0, 0));
        assertEquals(0, h.heldTiles(), "nothing while showing now");
        h.view(OW, 10);
        assertTrue(h.showing(OW));
        assertFalse(h.showing("minecraft:the_nether"));
        h.accept(tile(11, 0, 0));
        assertEquals(0, h.heldTiles(), "an answer for another day");
        h.accept(tile(10, 0, 0));
        assertNotNull(h.tile(0, 0, 0));
        assertEquals(42L, h.etag(0, 0, 0));
        h.accept(new Payloads.HistoryTile(OW, 0, 1, 0, 10, 1L, new byte[] {1, 2, 3}));
        assertNull(h.tile(0, 1, 0), "a malformed tile is dropped");
        h.view(OW, 20);
        assertEquals(0, h.heldTiles(), "another day drops what was held");
        assertEquals(0L, h.etag(0, 0, 0));
        h.view(OW, ClientHistory.LIVE);
        assertFalse(h.showing(OW));
    }

    @Test
    void atMostSixtyFourTilesLeastRecentlyUsedFirst() {
        ClientHistory h = new ClientHistory();
        h.view(OW, 10);
        for (int i = 0; i < ClientHistory.MAX_TILES; i++) {
            h.accept(tile(10, i, 0));
        }
        assertNotNull(h.tile(0, 0, 0)); // touch the first
        h.accept(tile(10, 999, 0));
        assertEquals(ClientHistory.MAX_TILES, h.heldTiles());
        assertNotNull(h.tile(0, 0, 0), "recently used stays");
        assertNull(h.tile(0, 1, 0), "least recently used went");
        assertEquals(0L, h.etag(0, 1, 0), "with its etag, so it is asked for afresh");
    }

    @Test
    void askingIsThrottled() {
        ClientHistory h = new ClientHistory();
        h.view(OW, 10);
        long key = TileKey.tile(0, 5, 5);
        assertTrue(h.shouldAsk(key, 1000));
        assertFalse(h.shouldAsk(key, 1000 + ClientHistory.ASK_AGAIN_MS - 1));
        assertTrue(h.shouldAsk(key, 1000 + ClientHistory.ASK_AGAIN_MS));
        h.accept(tile(10, 5, 5));
        assertFalse(h.shouldAsk(key, 999_999), "held");
    }

    @Test
    void policyOffAndDisconnectDropEverything() {
        ClientHistory h = new ClientHistory();
        h.dates(new Payloads.HistoryDates(OW, new int[] {10}));
        h.view(OW, 10);
        h.accept(tile(10, 0, 0));
        h.hello(PolicySnapshot.of(1, 1 << 18, 10, 8));
        assertEquals(1, h.heldTiles(), "time-lapse still on");
        h.hello(PolicySnapshot.of(2, 0, 10, 8));
        assertEquals(0, h.heldTiles());
        assertNull(h.dates(OW));
        assertEquals(ClientHistory.LIVE, h.day());
        h.dates(new Payloads.HistoryDates(OW, new int[] {10}));
        h.clear();
        assertNull(h.dates(OW));
    }
}

package za.co.neroland.neromaps.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** Sharing ink sheets: consent only, one sheet per grant, read-only for the viewer, gone with the sheet. */
class InkConsentTest {

    static final UUID A = MapPlayerStateTest.A;
    static final UUID B = MapPlayerStateTest.B;
    static final UUID C = MapPlayerStateTest.C;

    @Test
    void aSheetIsSeenOnlyAfterAcceptance() {
        MapPlayerState s = new MapPlayerState();
        ConsentLedger l = new ConsentLedger(s, new Random(11)::nextLong);
        int id = InkStoreTest.sheet(s, A, "Trail");
        s.inkAdd(A, id, InkStoreTest.line(0, 0, 9, 9), "");
        long[] req = new long[1];
        assertEquals(ConsentLedger.Offer.SENT, l.offer(A, B, ShareScope.inkSheet(id), 1, req));
        assertTrue(l.inkSharedWith(B).isEmpty(), "nothing before acceptance");
        assertNotNull(l.accept(B, req[0]));
        List<ConsentLedger.SharedSheet> seen = l.inkSharedWith(B);
        assertEquals(1, seen.size());
        assertEquals(A, seen.get(0).sharer());
        assertEquals("Trail", seen.get(0).sheet().name());
        assertTrue(l.inkSharedWith(C).isEmpty(), "nobody else sees it");
        assertTrue(l.inkSharedWith(A).isEmpty(), "one direction only");
        assertEquals(List.of(B), l.inkViewersOf(A, id));
        assertEquals(ConsentLedger.Offer.ALREADY_SHARED, l.offer(A, B, ShareScope.inkSheet(id), 1, req));
        // a later edit is what the viewer sees: the grant names the sheet, not a copy
        s.inkAdd(A, id, InkStoreTest.line(1, 1, 2, 2), "");
        assertEquals(2, l.inkSharedWith(B).get(0).sheet().items().size());
        // either side ends it
        assertEquals(1, l.revoke(B, A, ShareScope.Kind.INK_SHEET).size());
        assertTrue(l.inkSharedWith(B).isEmpty());
    }

    @Test
    void refusalsAndOtherSheetsStayPrivate() {
        MapPlayerState s = new MapPlayerState();
        ConsentLedger l = new ConsentLedger(s, new Random(13)::nextLong);
        long[] req = new long[1];
        assertEquals(ConsentLedger.Offer.NO_SUCH_SHEET, l.offer(A, B, ShareScope.inkSheet(1), 1, req));
        int one = InkStoreTest.sheet(s, A, "One");
        int two = InkStoreTest.sheet(s, A, "Two");
        assertEquals(ConsentLedger.Offer.NO_SUCH_SHEET, l.offer(B, C, ShareScope.inkSheet(one), 1, req),
                "nobody can share someone else's sheet");
        l.offer(A, B, ShareScope.inkSheet(one), 1, req);
        assertNull(l.accept(C, req[0]), "a third player cannot accept");
        l.accept(B, req[0]);
        assertEquals(1, l.inkSharedWith(B).size(), "only the sheet that was offered");
        assertEquals(one, l.inkSharedWith(B).get(0).sheet().id());
        assertTrue(l.inkViewersOf(A, two).isEmpty());
        assertEquals(-1, ShareScope.livePosition().sheetId(), "other scopes name no sheet");
        assertEquals(ShareScope.Kind.INK_SHEET, ShareScope.inkSheet(two).kind());
        assertEquals(two, ShareScope.inkSheet(two).sheetId());
    }

    @Test
    void deletingASheetEndsItsSharesAndPendingOffers() {
        MapPlayerState s = new MapPlayerState();
        ConsentLedger l = new ConsentLedger(s, new Random(17)::nextLong);
        int id = InkStoreTest.sheet(s, A, "Gone soon");
        int keep = InkStoreTest.sheet(s, A, "Kept");
        long[] r1 = new long[1];
        l.offer(A, B, ShareScope.inkSheet(id), 1, r1);
        l.accept(B, r1[0]);
        long[] r2 = new long[1];
        l.offer(A, C, ShareScope.inkSheet(id), 1, r2); // still pending on C's record
        long[] r3 = new long[1];
        l.offer(A, B, ShareScope.inkSheet(keep), 1, r3);
        l.accept(B, r3[0]);
        assertEquals(MapPlayerState.Result.OK, s.inkDelete(A, id));
        assertEquals(1, l.inkSharedWith(B).size(), "the other sheet's share stays");
        assertEquals(keep, l.inkSharedWith(B).get(0).sheet().id());
        assertTrue(s.find(C).isEmpty() || s.find(C).orElseThrow().incoming().isEmpty(),
                "a pending offer of a deleted sheet goes too");
        assertNull(l.accept(C, r2[0]));
    }

    @Test
    void acceptingAfterTheSheetWentGrantsNothing() {
        MapPlayerState s = new MapPlayerState();
        ConsentLedger l = new ConsentLedger(s, new Random(19)::nextLong);
        int id = InkStoreTest.sheet(s, A, "Short lived");
        InkStoreTest.sheet(s, A, "Other");
        long[] req = new long[1];
        l.offer(A, B, ShareScope.inkSheet(id), 1, req);
        // the sheet goes by another path than delete (a store edited by hand, an older save): the accept refuses
        s.find(A).orElseThrow().ink.remove(id);
        assertNull(l.accept(B, req[0]));
        assertTrue(l.inkSharedWith(B).isEmpty());
    }

    @Test
    void erasureEndsInkGrantsBothWays() {
        MapPlayerState s = new MapPlayerState();
        ConsentLedger l = new ConsentLedger(s, new Random(23)::nextLong);
        int a = InkStoreTest.sheet(s, A, "A's sheet");
        int b = InkStoreTest.sheet(s, B, "B's sheet");
        long[] r1 = new long[1];
        l.offer(A, B, ShareScope.inkSheet(a), 1, r1);
        l.accept(B, r1[0]); // A -> B on A's record
        long[] r2 = new long[1];
        l.offer(B, A, ShareScope.inkSheet(b), 1, r2);
        l.accept(A, r2[0]); // B -> A on B's record
        List<UUID> touched = s.erase(A);
        assertTrue(touched.contains(B), "B viewed A's sheet and B shared with A: B is refreshed");
        assertTrue(l.inkSharedWith(B).isEmpty(), "A's sheet is gone with A");
        assertTrue(s.find(B).orElseThrow().grants().isEmpty(), "B's grant to A is gone");
        assertFalse(s.retains(A));
        assertEquals(1, s.find(B).orElseThrow().ink().sheets().size(), "B keeps their own sheet");
    }
}

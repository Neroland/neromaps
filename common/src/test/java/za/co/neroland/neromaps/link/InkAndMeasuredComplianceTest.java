package za.co.neroland.neromaps.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import za.co.neroland.nerolandcore.data.ErasureConformance;
import za.co.neroland.nerolandcore.data.PlayerDataErasure;
import za.co.neroland.neromaps.data.NeroMapsData;
import za.co.neroland.neromaps.store.ConsentLedger;
import za.co.neroland.neromaps.store.Grant;
import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.MapPlayerState;
import za.co.neroland.neromaps.store.PlayerExport;
import za.co.neroland.neromaps.store.PlayerRecord;
import za.co.neroland.neromaps.store.PlayerStore;
import za.co.neroland.neromaps.store.ShareScope;
import za.co.neroland.neromaps.store.Waypoint;

/**
 * The 1.0 data in the one player store: ink sheets, ink share grants, measured chunks and waypoints a chart made. Each
 * is exported, erased through Core's hook (and so by Core's retention sweep, which calls the same eraser) and probed
 * by Core's conformance harness.
 */
class InkAndMeasuredComplianceTest {

    static final UUID A = PrivacyComplianceTest.A;
    static final UUID B = PrivacyComplianceTest.B;
    static final String OW = FakeWorld.OW;
    static final String FIELD = "testmod:radiation";

    static MapPlayerState seeded() {
        MapPlayerState s = new MapPlayerState();
        int[] id = new int[1];
        s.inkCreate(A, "Alpha Ink", OW, 0x56B4E9, "", id);
        s.inkAdd(A, id[0], InkItem.note(0xE69F00, 10, 20, "Alpha note"), "");
        s.markMeasured(A, FIELD, OW, 4, 4, 1);
        // a waypoint a chart made is an ordinary waypoint on the reader's record
        s.addWaypoint(A, new Waypoint(0, "default", "Charted Vault", 0xE69F00, "neromaps:glyph/dot", OW, 64, 70, 64,
                false, true, true), 100, "", null);
        // B shares an ink sheet with A, and A one with B
        int[] bId = new int[1];
        s.inkCreate(B, "Bravo Ink", OW, 0x009E73, "", bId);
        ConsentLedger l = new ConsentLedger(s, new java.util.Random(3)::nextLong);
        long[] r = new long[1];
        l.offer(B, A, ShareScope.inkSheet(bId[0]), 1, r);
        l.accept(A, r[0]);
        l.offer(A, B, ShareScope.inkSheet(id[0]), 1, r);
        l.accept(B, r[0]);
        return s;
    }

    static boolean hasInk(MapPlayerState s, UUID who) {
        return s.find(who).map(r -> !r.ink().isEmpty()).orElse(false);
    }

    static boolean hasMeasured(MapPlayerState s, UUID who) {
        return s.find(who).map(r -> !r.measured().isEmpty()).orElse(false);
    }

    static boolean grantedInkTo(MapPlayerState s, UUID who) {
        for (UUID owner : new UUID[] {A, B}) {
            PlayerRecord r = s.find(owner).orElse(null);
            if (r != null) {
                for (Grant g : r.grants()) {
                    if (g.to().equals(who) && g.scope().kind() == ShareScope.Kind.INK_SHEET) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Test
    void exportHoldsInkMeasuredAndChartWaypoints() {
        MapPlayerState s = seeded();
        String text = PlayerExport.build(s, A).toString();
        assertTrue(text.contains("Alpha Ink") && text.contains("Alpha note"), "own ink");
        assertTrue(text.contains("measured") && text.contains(FIELD), "own measured chunks");
        assertTrue(text.contains("Charted Vault"), "chart-made waypoints");
        assertTrue(text.contains("INK_SHEET"), "ink grants given and received");
        assertFalse(text.contains("Bravo Ink"), "the sheet B shared stays on B's record");
    }

    @Test
    void erasureConformanceCoversInkAndMeasured() {
        MapPlayerState s = seeded();
        assertTrue(hasInk(s, A) && hasMeasured(s, A) && grantedInkTo(s, A));
        NeroMapsData.init();
        PlayerStore.init();
        PlayerStore.detachedForTest(s);
        try {
            ErasureConformance.create()
                    .probe("neromaps:players", s::retains)
                    .probe("neromaps:players/ink", who -> hasInk(s, who))
                    .probe("neromaps:players/measured", who -> hasMeasured(s, who))
                    .probe("neromaps:players/ink_grants", who -> grantedInkTo(s, who))
                    .verify(null, A);
            assertFalse(hasInk(s, A) || hasMeasured(s, A) || grantedInkTo(s, A));
            assertTrue(hasInk(s, B), "B keeps B's own sheet");
            assertTrue(s.find(B).orElseThrow().grants().isEmpty(), "B's share to the erased player is gone");
        } finally {
            PlayerStore.detachedForTest(null);
        }
    }

    @Test
    void retentionErasesInkAndMeasuredThroughTheSameEraser() {
        MapPlayerState s = seeded();
        NeroMapsData.init();
        PlayerStore.init();
        PlayerStore.detachedForTest(s);
        try {
            PlayerDataErasure.erase(null, A); // what Core's retention sweep calls per inactive player
            assertFalse(hasInk(s, A) || hasMeasured(s, A));
            assertEquals(0, s.find(A).map(r -> r.waypoints().size()).orElse(0));
        } finally {
            PlayerStore.detachedForTest(null);
        }
    }
}

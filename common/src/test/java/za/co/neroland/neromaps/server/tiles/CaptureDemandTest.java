package za.co.neroland.neromaps.server.tiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.server.tiles.CaptureDemand.Reason;

/** Why capture runs: time-lapse alone is a reason while someone is online, and serverCapture off stops everything. */
class CaptureDemandTest {

    @Test
    void timelapseCapturesWhileSomeoneIsOnline() {
        assertEquals(Reason.TIMELAPSE, CaptureDemand.reason(true, true, true, 1, 0, false),
                "singleplayer, no app, no wall map: time-lapse is enough");
        assertTrue(Reason.TIMELAPSE.capturing());
        assertEquals(Reason.NOBODY_ONLINE, CaptureDemand.reason(true, true, true, 0, 0, false));
        assertFalse(Reason.NOBODY_ONLINE.capturing());
    }

    @Test
    void timelapseOffOrItsCaptureSwitchOffLeavesOnlyTheOldReasons() {
        assertEquals(Reason.NO_DEMAND, CaptureDemand.reason(true, false, true, 5, 0, false));
        assertEquals(Reason.NO_DEMAND, CaptureDemand.reason(true, true, false, 5, 0, false));
        assertFalse(Reason.NO_DEMAND.capturing());
        assertEquals(Reason.REQUEST, CaptureDemand.reason(true, true, false, 5, 0, true));
        assertEquals(Reason.WALL_MAP, CaptureDemand.reason(true, false, false, 0, 2, false),
                "a loaded wall map captures even with nobody online");
        assertEquals(Reason.WALL_MAP, CaptureDemand.reason(true, true, true, 3, 1, true), "decided in order");
    }

    @Test
    void serverCaptureOffStopsEveryReason() {
        assertEquals(Reason.OFF, CaptureDemand.reason(false, true, true, 9, 4, true));
        assertFalse(Reason.OFF.capturing());
        assertFalse(CaptureDemand.baseline(false, true, true));
    }

    @Test
    void baselineMarksOnlyForTimelapse() {
        assertTrue(CaptureDemand.baseline(true, true, true));
        assertFalse(CaptureDemand.baseline(true, false, true));
        assertFalse(CaptureDemand.baseline(true, true, false));
    }

    @Test
    void everyReasonHasADistinctKey() {
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (Reason r : Reason.values()) {
            assertTrue(keys.add(r.key()), r.key());
        }
    }
}

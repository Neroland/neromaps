package za.co.neroland.neromaps.server.layers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.network.Payloads;

/** When a viewer's travel ranges go out: at once on appear/disappear, at most once a second on a value change. */
class RangeCadenceTest {

    private static Payloads.RangeInfo range(String id, String dim, int reach, int... safe) {
        return new Payloads.RangeInfo(id, dim, reach, 10, "", Payloads.Label.NONE, 0, safe);
    }

    @Test
    void nothingChangedSendsNothing() {
        List<Payloads.RangeInfo> a = List.of(range("fuel", "minecraft:overworld", 100, 1, 2));
        List<Payloads.RangeInfo> b = List.of(range("fuel", "minecraft:overworld", 100, 1, 2));
        assertEquals(RangeCadence.Decision.NONE, RangeCadence.decide(a, b, 1));
        assertEquals(RangeCadence.Decision.NONE, RangeCadence.decide(null, List.of(), 1), "no ranges, never any");
    }

    @Test
    void aRangeAppearingOrEndingGoesAtOnce() {
        List<Payloads.RangeInfo> one = List.of(range("fuel", "minecraft:overworld", 100));
        assertEquals(RangeCadence.Decision.SEND, RangeCadence.decide(null, one, 0));
        assertEquals(RangeCadence.Decision.SEND, RangeCadence.decide(one, List.of(), 0));
        List<Payloads.RangeInfo> moved = List.of(range("fuel", "minecraft:the_nether", 100));
        assertEquals(RangeCadence.Decision.SEND, RangeCadence.decide(one, moved, 0), "another dimension");
    }

    @Test
    void aValueChangeWaitsForTheSecond() {
        List<Payloads.RangeInfo> before = List.of(range("fuel", "minecraft:overworld", 100));
        List<Payloads.RangeInfo> after = List.of(range("fuel", "minecraft:overworld", 99));
        assertEquals(RangeCadence.Decision.HOLD, RangeCadence.decide(before, after, RangeCadence.MIN_SEND_TICKS - 1));
        assertEquals(RangeCadence.Decision.SEND, RangeCadence.decide(before, after, RangeCadence.MIN_SEND_TICKS));
        List<Payloads.RangeInfo> safe = List.of(range("fuel", "minecraft:overworld", 100, 5, 5));
        assertEquals(RangeCadence.Decision.HOLD, RangeCadence.decide(before, safe, 5), "a safe point added");
    }

    @Test
    void sameSetIgnoresOrderAndValues() {
        List<Payloads.RangeInfo> a = List.of(range("a", "d", 1), range("b", "d", 2));
        List<Payloads.RangeInfo> b = List.of(range("b", "d", 20), range("a", "d", 10));
        assertTrue(RangeCadence.sameSet(a, b));
        assertFalse(RangeCadence.sameSet(a, List.of(range("a", "d", 1))));
        assertFalse(RangeCadence.sameSet(a, List.of(range("a", "d", 1), range("c", "d", 2))));
    }
}

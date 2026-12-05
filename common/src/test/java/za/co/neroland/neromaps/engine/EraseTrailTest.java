package za.co.neroland.neromaps.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.store.InkItem;

/** The eraser's dragged path: every item it crosses is removed, one at a time, and an empty trail stops. */
class EraseTrailTest {

    @Test
    void aDragRemovesEveryItemItCrossesOneAtATime() {
        List<InkItem> items = new ArrayList<>();
        items.add(InkItem.stroke(0xFFFFFF, 1, 0, 0, 0, 10));
        items.add(InkItem.stroke(0xFFFFFF, 1, 20, 0, 20, 10));
        items.add(InkItem.stroke(0xFFFFFF, 1, 100, 0, 100, 10));
        EraseTrail trail = new EraseTrail();
        for (int x = -2; x <= 22; x++) {
            trail.add(x, 5, 1);
        }
        int first = trail.next(items);
        assertEquals(0, first, "the oldest point's hit comes first");
        items.remove(first);
        int second = trail.next(items);
        assertEquals(0, second, "the second line, now first in the list");
        items.remove(second);
        assertEquals(-1, trail.next(items), "the far line was never crossed");
        assertEquals(0, trail.size(), "a trail that touches nothing is emptied");
        assertEquals(1, items.size());
    }

    @Test
    void closePointsAreSkippedAndTheOldestGoFirst() {
        EraseTrail trail = new EraseTrail();
        trail.add(0, 0, 4);
        trail.add(1, 1, 4);
        assertEquals(1, trail.size(), "within half a reach of the last point");
        for (int i = 1; i <= EraseTrail.CAPACITY + 10; i++) {
            trail.add(i * 10, 0, 4);
        }
        assertEquals(EraseTrail.CAPACITY, trail.size(), "capped");
        trail.clear();
        assertEquals(0, trail.size());
        assertEquals(-1, trail.next(List.of()));
    }
}

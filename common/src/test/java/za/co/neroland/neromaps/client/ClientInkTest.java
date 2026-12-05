package za.co.neroland.neromaps.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.InkSheet;

/** The client's memory-only copy of the ink it may see. */
class ClientInkTest {

    static final String OW = "minecraft:overworld";

    static InkSheet sheet(int id, String dim, boolean visible, InkItem... items) {
        return new InkSheet(id, "S" + id, dim, 0, visible, List.of(items));
    }

    @Test
    void theIndexDropsWhatIsNoLongerThere() {
        ClientInk ink = new ClientInk();
        ink.index(new Payloads.InkIndex(List.of(1, 2), List.of("k/1")));
        ink.sheet(new Payloads.InkSheetData("", "", sheet(1, OW, true)));
        ink.sheet(new Payloads.InkSheetData("", "", sheet(2, OW, true)));
        ink.sheet(new Payloads.InkSheetData("k/1", "Alex", sheet(1, OW, true)));
        assertEquals(2, ink.ownSheets().size());
        assertEquals(1, ink.sharedSheets().size());
        ink.selected = 2;
        ink.index(new Payloads.InkIndex(List.of(1), List.of()));
        assertEquals(1, ink.ownSheets().size());
        assertTrue(ink.sharedSheets().isEmpty(), "an ended share is forgotten at once");
        assertNull(ink.sheet(2));
        assertEquals(0, ink.selected, "a deleted sheet is no longer selected");
        ink.tool = ClientInk.Tool.PEN;
        ink.index(new Payloads.InkIndex(List.of(), List.of()));
        assertTrue(ink.isEmpty());
        assertEquals(ClientInk.Tool.NONE, ink.tool, "an empty index (ink off) puts the pen down");
    }

    @Test
    void aCreatedSheetBecomesSelected() {
        ClientInk ink = new ClientInk();
        ink.index(new Payloads.InkIndex(List.of(1), List.of()));
        ink.sheet(new Payloads.InkSheetData("", "", sheet(1, OW, true)));
        ink.expectCreate();
        ink.index(new Payloads.InkIndex(List.of(1, 4), List.of()));
        assertEquals(4, ink.selected);
        ink.selected = 1;
        ink.index(new Payloads.InkIndex(List.of(1, 4, 5), List.of()));
        assertEquals(1, ink.selected, "only an expected create moves the selection");
    }

    @Test
    void visibleIsCachedAndFiltered() {
        ClientInk ink = new ClientInk();
        ink.index(new Payloads.InkIndex(List.of(1, 2, 3), List.of("k/9")));
        ink.sheet(new Payloads.InkSheetData("", "", sheet(1, OW, true)));
        ink.sheet(new Payloads.InkSheetData("", "", sheet(2, OW, false)));
        ink.sheet(new Payloads.InkSheetData("", "", sheet(3, "minecraft:the_nether", true)));
        ink.sheet(new Payloads.InkSheetData("k/9", "Alex", sheet(9, OW, true)));
        List<InkSheet> v = ink.visible(OW);
        assertEquals(2, v.size(), "own visible sheet + the shared one");
        assertSame(v, ink.visible(OW), "no new list per frame");
        int before = ink.version();
        ink.toggleSharedHidden("k/9");
        assertNotEquals(before, ink.version());
        assertEquals(1, ink.visible(OW).size(), "a hidden shared sheet is not drawn");
        assertEquals(1, ink.visible("minecraft:the_nether").size());
        ink.clear();
        assertTrue(ink.visible(OW).isEmpty());
    }

    @Test
    void minimapSegmentsCoverStrokesAndZoneOutlinesOnly() {
        ClientInk ink = new ClientInk();
        ink.index(new Payloads.InkIndex(List.of(1), List.of()));
        ink.sheet(new Payloads.InkSheetData("", "", sheet(1, OW, true,
                InkItem.stroke(0x112233, 3, 0, 0, 10, 0, 10, 10),
                InkItem.zone(0x445566, 0, 0, 4, 0, 4, 4),
                InkItem.note(0x778899, 1, 1, "Here"))));
        ink.refreshSegments(OW);
        assertEquals(2 + 3, ink.segments, "two stroke segments, a closed three-sided zone, no note");
        assertEquals(0.5, ink.segX0[0], 1e-9, "block centres");
        assertEquals(10.5, ink.segX1[0], 1e-9);
        assertEquals(0xFF112233, ink.segColour[0]);
        assertEquals(3f, ink.segWidth[0]);
        assertEquals(1f, ink.segWidth[2], "zone outlines are thin");
        assertEquals(0.5, ink.segX1[4], 1e-9, "the zone closes back to its first point");
        ink.refreshSegments("minecraft:the_nether");
        assertEquals(0, ink.segments);
    }
}

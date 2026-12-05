package za.co.neroland.neromaps.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.server.InkRules.Verdict;
import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.InkLimits;

/** The pure rules the map-ink handlers apply before touching the store. */
class InkRulesTest {

    static final Set<String> DIMS = Set.of("minecraft:overworld", "minecraft:the_nether");

    @Test
    void policyOffRefusesEverything() {
        assertEquals(Verdict.DISABLED, InkRules.edit(false, Payloads.InkEdit.DELETE, "", DIMS));
        assertEquals(Verdict.DISABLED, InkRules.add(false, InkItem.stroke(0, 1, 0, 0, 5, 5)));
        assertEquals(Verdict.DISABLED, InkRules.print(false, 0, "minecraft:overworld", ""));
    }

    @Test
    void editsNeedAKnownOpAndANewSheetAKnownDimension() {
        assertEquals(Verdict.BAD_OP, InkRules.edit(true, -1, "", DIMS));
        assertEquals(Verdict.BAD_OP, InkRules.edit(true, Payloads.InkEdit.OPS, "", DIMS));
        assertEquals(Verdict.OK, InkRules.edit(true, Payloads.InkEdit.CREATE, "minecraft:overworld", DIMS));
        assertEquals(Verdict.BAD_DIMENSION, InkRules.edit(true, Payloads.InkEdit.CREATE, "mod:nowhere", DIMS));
        assertEquals(Verdict.BAD_DIMENSION, InkRules.edit(true, Payloads.InkEdit.CREATE, "", DIMS));
        // other ops name a sheet, not a dimension
        assertEquals(Verdict.OK, InkRules.edit(true, Payloads.InkEdit.RENAME, "", DIMS));
        assertEquals(Verdict.OK, InkRules.edit(true, Payloads.InkEdit.CLEAR, "", DIMS));
    }

    @Test
    void itemsMustBeValidNearAndSmall() {
        assertEquals(Verdict.OK, InkRules.add(true, InkItem.stroke(0, 2, 0, 0, 100, 100)));
        assertEquals(Verdict.OK, InkRules.add(true, InkItem.note(0, 3, 4, "Camp")));
        assertEquals(Verdict.BAD_ITEM, InkRules.add(true, InkItem.stroke(0, 1, 5, 5)), "one point is no line");
        assertEquals(Verdict.BAD_ITEM, InkRules.add(true, InkItem.zone(0, 0, 0, 5, 5)), "two points are no zone");
        assertEquals(Verdict.BAD_ITEM, InkRules.add(true, InkItem.note(0, 3, 4, "")), "a note needs text");
        assertEquals(Verdict.BAD_ITEM, InkRules.add(true, null));
        assertFalse(InkRules.itemOk(InkItem.stroke(0, 1, 0, 0, InkRules.MAX_SPAN + 1, 0)), "wider than a map view");
        assertTrue(InkRules.itemOk(InkItem.stroke(0, 1, 0, 0, InkRules.MAX_SPAN, 0)));
        assertFalse(InkRules.itemOk(InkItem.stroke(0, 1, Integer.MAX_VALUE, 0, Integer.MAX_VALUE, 1)),
                "a point on the clamp was clamped from garbage");
        assertFalse(InkRules.itemOk(InkItem.stroke(0, 1, -InkLimits.MAX_COORD, 0, -InkLimits.MAX_COORD + 3, 0)));
    }

    @Test
    void printsStayInTheWallsDimension() {
        assertEquals(Verdict.OK, InkRules.print(true, 0, "", ""), "clearing is always allowed");
        assertEquals(Verdict.OK, InkRules.print(true, 2, "minecraft:overworld", "minecraft:overworld"));
        assertEquals(Verdict.BAD_DIMENSION, InkRules.print(true, 2, "minecraft:overworld", "minecraft:the_nether"));
        assertEquals(Verdict.BAD_DIMENSION, InkRules.print(true, 2, "", "minecraft:overworld"), "a blank wall");
        assertEquals(Verdict.BAD_DIMENSION, InkRules.print(true, 2, null, "minecraft:overworld"));
    }
}

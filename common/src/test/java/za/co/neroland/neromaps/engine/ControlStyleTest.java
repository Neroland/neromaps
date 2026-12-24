package za.co.neroland.neromaps.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class ControlStyleTest {

    private static int[] style(ControlStyle.Kind kind, boolean enabled, boolean hovered, boolean focused) {
        int[] out = new int[ControlStyle.SIZE];
        ControlStyle.colours(kind, enabled, hovered, focused, out);
        return out;
    }

    @Test
    void everyStateLooksDifferent() {
        Set<String> seen = new HashSet<>();
        for (ControlStyle.Kind kind : ControlStyle.Kind.values()) {
            for (boolean hovered : new boolean[] {false, true}) {
                assertTrue(seen.add(Arrays.toString(style(kind, true, hovered, false))), kind + " " + hovered);
            }
        }
        assertTrue(seen.add(Arrays.toString(style(ControlStyle.Kind.OFF, false, false, false))));
    }

    @Test
    void onDoesNotRelyOnHueAlone() {
        int[] off = style(ControlStyle.Kind.OFF, true, false, false);
        int[] on = style(ControlStyle.Kind.ON, true, false, false);
        assertEquals(0, off[ControlStyle.BAR]);
        assertNotEquals(0, on[ControlStyle.BAR]);
        assertNotEquals(off[ControlStyle.PLATE], on[ControlStyle.PLATE]);
        assertEquals(NeroPalette.CORE, on[ControlStyle.EDGE]);
    }

    @Test
    void hoverLightsTheEdgeOnlyWhenEnabled() {
        assertEquals(NeroPalette.STARSTEEL, style(ControlStyle.Kind.OFF, true, false, false)[ControlStyle.EDGE]);
        assertEquals(NeroPalette.CORE, style(ControlStyle.Kind.OFF, true, true, false)[ControlStyle.EDGE]);
        assertEquals(NeroPalette.CORE_WHITE, style(ControlStyle.Kind.OFF, true, true, false)[ControlStyle.TEXT]);
        for (ControlStyle.Kind kind : ControlStyle.Kind.values()) {
            assertTrue(Arrays.equals(style(kind, false, false, false), style(kind, false, true, false)),
                    "disabled " + kind + " ignores hover");
            int[] d = style(kind, false, true, false);
            assertEquals(NeroPalette.TEXT_DIM, d[ControlStyle.TEXT]);
            assertEquals(NeroPalette.CONTROL_DISABLED, d[ControlStyle.PLATE]);
        }
    }

    @Test
    void focusAddsAnOutlineAndNothingElse() {
        for (ControlStyle.Kind kind : ControlStyle.Kind.values()) {
            for (boolean enabled : new boolean[] {false, true}) {
                int[] plain = style(kind, enabled, false, false);
                int[] focused = style(kind, enabled, false, true);
                assertEquals(0, plain[ControlStyle.OUTLINE]);
                assertEquals(NeroPalette.CORE_WHITE, focused[ControlStyle.OUTLINE]);
                for (int i = 0; i < ControlStyle.OUTLINE; i++) {
                    assertEquals(plain[i], focused[i]);
                }
            }
        }
    }

    @Test
    void warnIsAmberAndBarred() {
        int[] warn = style(ControlStyle.Kind.WARN, true, false, false);
        assertEquals(NeroPalette.AMBER, warn[ControlStyle.TEXT]);
        assertEquals(NeroPalette.AMBER, warn[ControlStyle.BAR]);
        assertFalse(warn[ControlStyle.PLATE] == style(ControlStyle.Kind.ON, true, false, false)[ControlStyle.PLATE]);
    }

    @Test
    void everyColourIsOpaqueOrAbsent() {
        for (ControlStyle.Kind kind : ControlStyle.Kind.values()) {
            for (int bits = 0; bits < 8; bits++) {
                int[] s = style(kind, (bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0);
                for (int c : s) {
                    assertTrue(c == 0 || (c >>> 24) == 0xFF, Integer.toHexString(c));
                }
            }
        }
    }

    @Test
    void tabsShareTheRowByTheirLabels() {
        int[] text = {23, 28, 27, 25, 28, 20};
        int[] w = ControlStyle.tabWidths(text, 161);
        int sum = 0;
        for (int i = 0; i < w.length; i++) {
            sum += w[i];
            int room = w[i] - ControlStyle.LABEL_MARGIN;
            assertTrue(text[i] * ControlStyle.textScale(text[i], room) <= room, "tab " + i + " cuts its label");
        }
        assertEquals(161, sum);
        // a longer translation shrinks every tab evenly, and the row keeps its width
        int[] tight = ControlStyle.tabWidths(new int[] {60, 60, 60, 60, 60, 61}, 161);
        assertEquals(161, java.util.Arrays.stream(tight).sum());
    }

    @Test
    void twoStepArmsThenConfirmsInsideTheWindow() {
        TwoStep t = new TwoStep();
        assertFalse(t.armed(0));
        assertFalse(t.press(1000));
        assertTrue(t.armed(1000 + TwoStep.WINDOW_MS - 1));
        assertTrue(t.press(2000));
        assertFalse(t.armed(2000));
    }

    @Test
    void twoStepExpiresAndCanBeReset() {
        TwoStep t = new TwoStep();
        assertFalse(t.press(0));
        assertFalse(t.armed(TwoStep.WINDOW_MS));
        // a late second press only arms again
        assertFalse(t.press(TwoStep.WINDOW_MS + 5));
        assertTrue(t.armed(TwoStep.WINDOW_MS + 6));
        t.reset();
        assertFalse(t.armed(TwoStep.WINDOW_MS + 6));
        assertFalse(t.press(TwoStep.WINDOW_MS + 7));
    }
}

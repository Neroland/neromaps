package za.co.neroland.neromaps.colour;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The heat-map ramps. */
class FieldRampTest {

    @Test
    void positionIsClampedAndRejectsBadInput() {
        assertEquals(0f, FieldRamp.position(-5f, 0f, 10f));
        assertEquals(1f, FieldRamp.position(50f, 0f, 10f));
        assertEquals(0.5f, FieldRamp.position(5f, 0f, 10f), 1e-6f);
        assertTrue(Float.isNaN(FieldRamp.position(Float.NaN, 0f, 10f)));
        assertTrue(Float.isNaN(FieldRamp.position(1f, 10f, 0f)), "an empty or inverted range has no position");
        assertTrue(Float.isNaN(FieldRamp.position(1f, 3f, 3f)));
    }

    @Test
    void everyRampHasTwoEndsAndTheRampsDiffer() {
        for (int r = 0; r < FieldRamp.count(); r++) {
            assertNotEquals(FieldRamp.rgb(r, 0f), FieldRamp.rgb(r, 1f), "ramp " + r + " has two ends");
            for (int o = r + 1; o < FieldRamp.count(); o++) {
                assertNotEquals(FieldRamp.rgb(r, 1f), FieldRamp.rgb(o, 1f), "ramps " + r + " and " + o);
            }
        }
    }

    @Test
    void stopsAreHitExactlyAndBlendBetween() {
        assertEquals(0x1B2A6B, FieldRamp.rgb(FieldRamp.HEAT, 0f));
        assertEquals(0xC9302C, FieldRamp.rgb(FieldRamp.HEAT, 1f));
        int mid = FieldRamp.rgb(FieldRamp.HEAT, 0.1f);
        assertNotEquals(0x1B2A6B, mid);
        assertEquals(FieldRamp.rgb(FieldRamp.HEAT, 0f), FieldRamp.rgb(99, 0f), "an unknown ramp reads as heat");
        assertEquals(FieldRamp.rgb(FieldRamp.HEAT, 1f), FieldRamp.rgb(FieldRamp.HEAT, 7f), "t is clamped");
    }

    @Test
    void argbCarriesTheOpacityAndNoReadingIsTransparent() {
        int c = FieldRamp.argb(FieldRamp.RADIATION, 5f, 0f, 10f, 0.6f);
        assertEquals(153, c >>> 24);
        assertEquals(FieldRamp.rgb(FieldRamp.RADIATION, 0.5f), c & 0xFFFFFF);
        assertEquals(0, FieldRamp.argb(FieldRamp.RADIATION, Float.NaN, 0f, 10f, 0.6f));
        assertEquals(255, FieldRamp.alpha(2f));
        assertEquals(0, FieldRamp.alpha(-1f));
    }
}

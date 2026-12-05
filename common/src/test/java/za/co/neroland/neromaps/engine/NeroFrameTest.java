package za.co.neroland.neromaps.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The Neroland frame's timing, colours and state rules ({@link NeroFrame}): pure maths, no drawing. */
class NeroFrameTest {

    private static final double FPS = 60.0;

    @Test
    void thePulseRunsClockwiseOnceEverySixSeconds() {
        NeroFrame n = new NeroFrame();
        n.update(0.0, 400, NeroFrame.NORMAL, true, true);
        double start = n.pulseHead();
        n.update(1.0, 400, NeroFrame.NORMAL, true, true);
        double step = FlowGeometry.wrap(n.pulseHead() - start, 1.0);
        assertEquals(1.0 / NeroFrame.PULSE_PERIOD, step, 1e-9, "a sixth of the way round per second, clockwise");
        for (int i = 1; i < 50; i++) {
            n.update(1.0 + i * 0.1, 400, NeroFrame.NORMAL, true, true);
        }
        n.update(6.0, 400, NeroFrame.NORMAL, true, true);
        double drift = FlowGeometry.wrap(n.pulseHead() - start + 0.5, 1.0) - 0.5;
        assertEquals(0.0, drift, 1e-9, "back where it started after one period");
        assertTrue(n.pulseHead() >= 0 && n.pulseHead() < 1);
    }

    @Test
    void theAlarmPulseIsFourTimesFaster() {
        assertEquals(1.5, NeroFrame.pulsePeriod(NeroFrame.NO_RETURN), 1e-12);
        assertEquals(6.0, NeroFrame.pulsePeriod(NeroFrame.WARN), 1e-12);
        assertEquals(6.0, NeroFrame.pulsePeriod(NeroFrame.INDOOR), 1e-12);
        NeroFrame n = new NeroFrame();
        n.update(10.0, 400, NeroFrame.NO_RETURN, true, true);
        double start = n.pulseHead();
        n.update(10.5, 400, NeroFrame.NO_RETURN, true, true);
        assertEquals(1.0 / 3.0, FlowGeometry.wrap(n.pulseHead() - start, 1.0), 1e-9);
    }

    @Test
    void thePulseBrightensTheSegmentsJustBehindItsHead() {
        NeroFrame n = new NeroFrame();
        n.update(100.0, 400, NeroFrame.NORMAL, true, true);
        int head = (int) (n.pulseHead() * NeroFrame.SEGMENTS);
        int base = FlowGeometry.alpha(NeroPalette.PLASMA, NeroFrame.CONDUIT_ALPHA);
        int far = (head + NeroFrame.SEGMENTS / 2) % NeroFrame.SEGMENTS;
        assertEquals(base, n.segment[far], "the far side of the ring is the plain conduit");
        assertNotEquals(base, n.segment[head], "the head is lit");
        assertTrue((n.segment[head] >>> 24) > (base >>> 24));
        assertEquals(1.0, NeroFrame.pulseAt(0.5, 50, 100), 1e-9);
        assertEquals(0.0, NeroFrame.pulseAt(0.5, 60, 100), 1e-9, "ahead of the head is dark");
        assertEquals(0.5, NeroFrame.pulseAt(0.5, 38, 100), 1e-9, "halfway down the 24 px tail");
    }

    @Test
    void theClampLightsBreatheAQuarterPeriodApart() {
        NeroFrame n = new NeroFrame();
        n.update(30.0, 400, NeroFrame.NORMAL, true, true);
        assertEquals(0xFF, n.led[0] >>> 24, "clamp 0 at its peak when now / 3 is whole");
        assertEquals(Math.round(0.6 * 255), n.led[2] >>> 24, 1, "the opposite clamp at its floor");
        assertEquals(n.led[1] >>> 24, n.led[3] >>> 24, "the two between are level");
        for (int k = 0; k < NeroFrame.CLAMPS; k++) {
            assertEquals(NeroPalette.CORE & 0xFFFFFF, n.led[k] & 0xFFFFFF);
        }
        for (int f = 0; f < 600; f++) {
            n.update(30.0 + f / FPS, 400, NeroFrame.NORMAL, true, true);
            for (int k = 0; k < NeroFrame.CLAMPS; k++) {
                int a = n.led[k] >>> 24;
                assertTrue(a >= 152 && a <= 255, "between 60 % and 100 %: " + a);
            }
        }
    }

    @Test
    void theBootSweepDrawsInWithinFourHundredAndFiftyMillisecondsThenTheLightsBlink() {
        NeroFrame n = new NeroFrame();
        n.reset();
        n.boot(50.0);
        float last = -1f;
        for (int f = 0; f <= 30; f++) {
            double now = 50.0 + f / FPS;
            n.update(now, 400, NeroFrame.NORMAL, true, true);
            assertTrue(n.sweep >= last, "the sweep never goes back");
            last = n.sweep;
            if (now - 50.0 < NeroFrame.BOOT_SECONDS) {
                for (int k = 0; k < NeroFrame.CLAMPS; k++) {
                    assertEquals(0, n.led[k], "lights out while the frame draws in");
                }
            }
        }
        n.update(50.0 + NeroFrame.BOOT_SECONDS, 400, NeroFrame.NORMAL, true, true);
        assertEquals(1f, n.sweep, 0f);
        for (int i = 0; i < NeroFrame.SEGMENTS; i++) {
            assertNotEquals(0, n.segment[i], "the whole conduit once drawn in");
        }
        n.update(50.0 + NeroFrame.BOOT_SECONDS + 0.05, 400, NeroFrame.NORMAL, true, true);
        assertEquals(NeroPalette.CORE_WHITE, n.led[0], "the blink");
        n.update(50.0 + NeroFrame.BOOT_SECONDS + NeroFrame.BLINK_SECONDS + 0.01, 400, NeroFrame.NORMAL, true, true);
        assertNotEquals(NeroPalette.CORE_WHITE, n.led[0], "then the breathing");

        NeroFrame half = new NeroFrame();
        half.boot(0.0);
        half.update(NeroFrame.BOOT_SECONDS / 2, 400, NeroFrame.NORMAL, true, true);
        assertEquals(0.5f, half.sweep, 1e-6f);
        assertNotEquals(0, half.segment[0], "north is drawn first");
        assertEquals(0, half.segment[NeroFrame.SEGMENTS - 1], "the segment just west of north is drawn last");
    }

    @Test
    void theStatePriorityIsNoReturnThenWarnThenIndoor() {
        assertEquals(NeroFrame.NO_RETURN, NeroFrame.state(RangeGeometry.NO_RETURN, true));
        assertEquals(NeroFrame.WARN, NeroFrame.state(RangeGeometry.WARN, true));
        assertEquals(NeroFrame.INDOOR, NeroFrame.state(RangeGeometry.NORMAL, true));
        assertEquals(NeroFrame.NORMAL, NeroFrame.state(RangeGeometry.NORMAL, false));
        assertEquals(NeroPalette.PLASMA, NeroFrame.conduitColour(NeroFrame.NORMAL));
        assertEquals(NeroPalette.VOID_PURPLE, NeroFrame.conduitColour(NeroFrame.INDOOR));
        assertEquals(NeroPalette.AMBER, NeroFrame.conduitColour(NeroFrame.WARN));
        assertEquals(NeroPalette.DANGER, NeroFrame.conduitColour(NeroFrame.NO_RETURN));
        assertEquals(NeroPalette.PERIWINKLE, NeroFrame.glowColour(NeroFrame.INDOOR));
        assertEquals(NeroPalette.AMBER, NeroFrame.glowColour(NeroFrame.WARN));
        assertEquals(NeroPalette.DANGER, NeroFrame.glowColour(NeroFrame.NO_RETURN));
    }

    @Test
    void aStateChangeCrossFadesOverThreeHundredMilliseconds() {
        NeroFrame n = new NeroFrame();
        n.update(5.0, 400, NeroFrame.NORMAL, true, true);
        assertEquals(NeroPalette.PLASMA, n.conduit);
        n.update(5.0, 400, NeroFrame.WARN, true, true);
        assertEquals(NeroPalette.PLASMA, n.conduit, "the fade starts from what was shown");
        n.update(5.15, 400, NeroFrame.WARN, true, true);
        assertEquals(NeroFrame.mix(NeroPalette.PLASMA, NeroPalette.AMBER, (5.15 - 5.0) / NeroFrame.FADE_SECONDS), n.conduit);
        n.update(5.3, 400, NeroFrame.WARN, true, true);
        assertEquals(NeroPalette.AMBER, n.conduit);
        // a change in the middle of a fade fades on from the colour on screen
        n.update(6.0, 400, NeroFrame.NO_RETURN, true, true);
        n.update(6.1, 400, NeroFrame.NO_RETURN, true, true);
        int shown = n.conduit;
        assertEquals(NeroFrame.mix(NeroPalette.AMBER, NeroPalette.DANGER, (6.1 - 6.0) / NeroFrame.FADE_SECONDS), shown);
        n.update(6.1, 400, NeroFrame.NORMAL, true, true);
        assertEquals(shown, n.conduit, "a change in the middle of a fade fades on from the colour on screen");
        n.update(6.4, 400, NeroFrame.NORMAL, true, true);
        assertEquals(NeroPalette.PLASMA, n.conduit);
        assertEquals(NeroFrame.NORMAL, n.state());
    }

    @Test
    void theRippleFadesOverSixHundredMillisecondsAndCannotBeRestartedWhileItShows() {
        NeroFrame n = new NeroFrame();
        assertTrue(n.ripple(20.0));
        assertFalse(n.ripple(20.3), "a second alert while the ripple fades does not restart it");
        n.update(20.0, 400, NeroFrame.NORMAL, true, true);
        for (int i = 0; i < NeroFrame.SEGMENTS; i++) {
            assertEquals(NeroPalette.CORE_WHITE, n.segment[i], "the whole conduit flashes core white");
        }
        assertEquals(0.5, NeroFrame.rippleLevel(20.3, 20.0), 1e-9);
        assertEquals(0.0, NeroFrame.rippleLevel(20.6, 20.0), 1e-9);
        assertTrue(n.ripple(20.6));
    }

    @Test
    void withAnimationsOffTheFrameStandsStill() {
        NeroFrame n = new NeroFrame();
        n.boot(0.0);
        n.ripple(0.0);
        n.update(0.0, 400, NeroFrame.NORMAL, false, true);
        int[] seg = n.segment.clone();
        int[] led = n.led.clone();
        int glow = n.glow;
        assertEquals(1f, n.sweep, 0f, "no boot sweep");
        for (int f = 1; f < 900; f++) {
            n.update(f / FPS, 400, NeroFrame.NORMAL, false, true);
            assertEquals(1f, n.sweep, 0f);
            assertEquals(glow, n.glow);
            for (int i = 0; i < NeroFrame.SEGMENTS; i++) {
                assertEquals(seg[i], n.segment[i], "no pulse, no ripple");
            }
            for (int k = 0; k < NeroFrame.CLAMPS; k++) {
                assertEquals(led[k], n.led[k], "steady lights");
            }
        }
        n.update(20.0, 400, NeroFrame.WARN, false, true);
        assertEquals(NeroPalette.AMBER, n.conduit, "a state change is a cut, not a fade");
    }

    @Test
    void theGlowFollowsTheSetting() {
        NeroFrame n = new NeroFrame();
        n.update(9.0, 400, NeroFrame.NORMAL, true, false);
        assertEquals(0, n.glow);
        n.update(9.1, 400, NeroFrame.NORMAL, true, true);
        assertEquals(NeroPalette.PERIWINKLE, n.glow);
    }

    @Test
    void nothingFlashesFasterThanThreeTimesASecond() {
        for (int state = NeroFrame.NORMAL; state <= NeroFrame.NO_RETURN; state++) {
            for (boolean rippling : new boolean[] {false, true}) {
                NeroFrame n = new NeroFrame();
                n.boot(0.0);
                int frames = (int) (10 * FPS);
                int[] lastSeg = new int[NeroFrame.SEGMENTS];
                int[] dirSeg = new int[NeroFrame.SEGMENTS];
                int[] turnsSeg = new int[NeroFrame.SEGMENTS];
                int[] lastLed = new int[NeroFrame.CLAMPS];
                int[] dirLed = new int[NeroFrame.CLAMPS];
                int[] turnsLed = new int[NeroFrame.CLAMPS];
                for (int f = 0; f < frames; f++) {
                    double now = 1.0 + f / FPS;
                    if (rippling) {
                        n.ripple(now);
                    }
                    n.update(now, 400, state, true, true);
                    for (int i = 0; i < NeroFrame.SEGMENTS; i++) {
                        int a = n.segment[i] >>> 24;
                        int d = Integer.signum(a - lastSeg[i]);
                        if (f > 0 && d != 0 && d != dirSeg[i]) {
                            turnsSeg[i]++;
                        }
                        if (d != 0) {
                            dirSeg[i] = d;
                        }
                        lastSeg[i] = a;
                    }
                    for (int k = 0; k < NeroFrame.CLAMPS; k++) {
                        int a = n.led[k] >>> 24;
                        int d = Integer.signum(a - lastLed[k]);
                        if (f > 0 && d != 0 && d != dirLed[k]) {
                            turnsLed[k]++;
                        }
                        if (d != 0) {
                            dirLed[k] = d;
                        }
                        lastLed[k] = a;
                    }
                }
                // 3 Hz = 6 changes of direction a second
                for (int i = 0; i < NeroFrame.SEGMENTS; i++) {
                    assertTrue(turnsSeg[i] < 6 * 10, "segment " + i + " in state " + state + ": " + turnsSeg[i]);
                }
                for (int k = 0; k < NeroFrame.CLAMPS; k++) {
                    assertTrue(turnsLed[k] < 6 * 10, "clamp " + k + " in state " + state + ": " + turnsLed[k]);
                }
            }
        }
    }

    @Test
    void theNearestClampFollowsARotatingMap() {
        assertEquals(NeroFrame.CLAMP_NE, NeroFrame.nearestClamp(5f, -5f));
        assertEquals(NeroFrame.CLAMP_SE, NeroFrame.nearestClamp(5f, 5f));
        assertEquals(NeroFrame.CLAMP_SW, NeroFrame.nearestClamp(-5f, 5f));
        assertEquals(NeroFrame.CLAMP_NW, NeroFrame.nearestClamp(-5f, -5f));
        // north-locked: an alert to the north-east (x +, z -) is up and right
        assertEquals(NeroFrame.CLAMP_NE, NeroFrame.nearestClamp(10.0, -10.0, 0f, 1f));
        // turned half way round: the same alert is now down and left
        assertEquals(NeroFrame.CLAMP_SW, NeroFrame.nearestClamp(10.0, -10.0, 0f, -1f));
        // a quarter turn (sin 1, cos 0): x' = dz, y' = -dx
        assertEquals(NeroFrame.CLAMP_NW, NeroFrame.nearestClamp(10.0, -10.0, 1f, 0f));
    }

    @Test
    void geometryHelpers() {
        assertEquals(0f, NeroFrame.angleT(0f, -1f), 1e-6f, "north");
        assertEquals(0.25f, NeroFrame.angleT(1f, 0f), 1e-6f, "east is a quarter clockwise");
        assertEquals(0.5f, NeroFrame.angleT(0f, 1f), 1e-6f);
        assertEquals(0.75f, NeroFrame.angleT(-1f, 0f), 1e-6f);
        float[] p = new float[2];
        NeroFrame.squarePoint(10f, 0f, p, 0);
        assertEquals(0f, p[0], 1e-6f);
        assertEquals(-10f, p[1], 1e-6f);
        NeroFrame.squarePoint(10f, 0.125f, p, 0);
        assertEquals(10f, p[0], 1e-6f, "the north-east corner at an eighth");
        assertEquals(-10f, p[1], 1e-6f);
        NeroFrame.squarePoint(10f, 0.5f, p, 0);
        assertEquals(0f, p[0], 1e-5f);
        assertEquals(10f, p[1], 1e-6f);
        assertEquals(2 * Math.PI * 64.5, NeroFrame.perimeter(true, 64f), 1e-9);
        assertEquals(8 * 64.5, NeroFrame.perimeter(false, 64f), 1e-9);
        assertEquals(0x80808080, NeroFrame.mix(0x00000000, 0xFFFFFFFF, 0.5), "every channel, alpha included");
        assertEquals(0xFF000000, NeroFrame.mix(0xFF000000, 0xFFFFFFFF, 0.0));
        assertEquals(0xFFFFFFFF, NeroFrame.mix(0xFF000000, 0xFFFFFFFF, 1.0));
    }
}

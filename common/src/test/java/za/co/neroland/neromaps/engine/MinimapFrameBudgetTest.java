package za.co.neroland.neromaps.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.settings.MinimapSettings.Border;

/** The minimap frame's quad budget: the frame never eats into the content's room, whatever border draws it. */
class MinimapFrameBudgetTest {

    @Test
    void theOverlayIsTheContentPlusTheFramesReserve() {
        assertEquals(208, MinimapFrame.FRAME_RESERVE);
        assertEquals(2048 + MinimapFrame.FRAME_RESERVE, MinimapFrame.OVERLAY_CAPACITY);
        assertEquals(MinimapFrame.OVERLAY_CAPACITY, new MinimapFrame().overlay.capacity);
    }

    @Test
    void noFrameUsesMoreThanItsReserveAndTheWorstCaseUsesAllOfIt() {
        int worst = 0;
        for (Border border : Border.values()) {
            for (boolean round : new boolean[] {true, false}) {
                for (boolean hc : new boolean[] {false, true}) {
                    for (int artFlags = 0; artFlags < 64; artFlags++) {
                        for (float sweepAt : new float[] {0.1f, 0.25f, 0.5f, 1f}) {
                            int q = frameQuads(border, round, hc, artFlags, sweepAt);
                            assertTrue(q <= MinimapFrame.FRAME_RESERVE, border + " round=" + round + " hc=" + hc
                                    + " art=" + artFlags + " sweep=" + sweepAt + ": " + q + " quads");
                            worst = Math.max(worst, q);
                        }
                    }
                }
            }
        }
        assertEquals(MinimapFrame.FRAME_RESERVE, worst, "the reserve is exact: no slack, no shortfall");
    }

    /** Frame quads only: an otherwise empty map draws the frame and the player arrow. */
    private static int frameQuads(Border border, boolean round, boolean hc, int artFlags, float sweepAt) {
        MinimapFrame f = new MinimapFrame();
        MinimapFrame.FrameArt a = f.art;
        a.neroland = MinimapFrame.neroland(border, hc);
        a.round = (artFlags & 1) != 0;
        a.roundSide = 136;
        a.square = (artFlags & 2) != 0;
        a.squareSide = 24;
        a.squareBorder = MinimapFrame.neroland(border, hc) ? NeroFrame.BEZEL : 6;
        a.glowRound = (artFlags & 4) != 0;
        a.glowRoundSide = 142;
        a.glowSquare = (artFlags & 8) != 0;
        a.glowSquareSide = 16;
        a.clamp = (artFlags & 16) != 0;
        a.prism = (artFlags & 32) != 0;
        a.ticks = (artFlags & 4) != 0;
        a.north = (artFlags & 8) != 0;
        MinimapLayout l = new MinimapLayout();
        l.size = 128;
        l.frame = MinimapFrame.frameWidth(border, hc);
        f.nero.reset();
        f.nero.boot(0.0);
        f.nero.update(sweepAt * NeroFrame.BOOT_SECONDS, NeroFrame.perimeter(round, 64f), NeroFrame.NORMAL, true, true);
        f.update(l, round, round, 30f, 0, 0, 1f, 256, border, hc);
        assertEquals(Sprites.ARROW_U0, f.overlay.uv[(f.overlay.quads - 1) * 8], 1e-6, "the player arrow last");
        return f.overlay.quads - 1;
    }

    @Test
    void aFullLoadUnderTheNerolandFrameKeepsEveryMarkerAndTheArrow() {
        for (boolean round : new boolean[] {true, false}) {
            MinimapFrame f = new MinimapFrame();
            for (int i = 0; i < FlowGeometry.MINIMAP_CAP; i++) {
                f.lines.add(-10, i % 20, 10, i % 20, 0xFF00FF00);
            }
            for (int i = 0; i < MinimapFrame.INK_CAPACITY; i++) {
                f.addInk(0, 0, 1, 1, 0xFFFFFFFF, 1f);
            }
            for (int i = 0; i < 200; i++) {
                f.addMarker(0.5, 0.5, 0xFFFFFFFF);
            }
            f.ringBlocks = 20;
            f.ringColour = 0xFF123457;
            MinimapLayout l = new MinimapLayout();
            l.size = 128;
            l.frame = NeroFrame.BEZEL;
            f.nero.update(10.0, NeroFrame.perimeter(round, 64f), NeroFrame.NO_RETURN, true, true);
            f.update(l, round, false, 0f, 0, 0, 1f, 256, Border.NEROLAND, false);
            QuadBatch b = f.overlay;
            assertTrue(b.quads <= b.capacity);
            int ring = 0;
            int dots = 0;
            for (int q = 0; q < b.quads; q++) {
                if (b.colour[q] == 0xFF123457) {
                    ring++;
                }
                if (b.uv[q * 8] == Sprites.DOT_U0) {
                    dots++;
                }
            }
            assertEquals(RangeGeometry.RING_SEGMENTS, ring, "the whole Lifeline ring");
            assertEquals(200, dots, "every marker");
            assertEquals(Sprites.ARROW_U0, b.uv[(b.quads - 1) * 8], 1e-6, "the player arrow last");
        }
    }

    @Test
    void anAlertOffTheMapHoldsTheNearestClampInItsColour() {
        MinimapFrame f = new MinimapFrame();
        MinimapLayout l = new MinimapLayout();
        l.size = 128;
        l.frame = NeroFrame.BEZEL;
        f.addAlert(500, -500, 0x80FF5A4D, 0f);
        f.update(l, true, false, 0f, 0, 0, 1f, 256, Border.NEROLAND, false);
        assertEquals(0xFFFF5A4D, f.clampHold(NeroFrame.CLAMP_NE), "north-east, at full strength");
        assertEquals(0, f.clampHold(NeroFrame.CLAMP_SW));
        assertEquals(0, f.clampHold(NeroFrame.CLAMP_SE));
        assertEquals(0, f.clampHold(NeroFrame.CLAMP_NW));

        f.clearAlerts();
        f.addAlert(5, 5, 0xFFFFB347, 0f);
        f.update(l, true, false, 0f, 0, 0, 1f, 256, Border.NEROLAND, false);
        for (int k = 0; k < NeroFrame.CLAMPS; k++) {
            assertEquals(0, f.clampHold(k), "an alert on the map holds nothing");
        }

        f.clearAlerts();
        f.addAlert(-500, 500, 0xFFFFB347, 0f);
        f.reactions = false;
        f.update(l, true, false, 0f, 0, 0, 1f, 256, Border.NEROLAND, false);
        for (int k = 0; k < NeroFrame.CLAMPS; k++) {
            assertEquals(0, f.clampHold(k), "reactions off: no holds");
        }
        f.reactions = true;
        f.update(l, true, false, 0f, 0, 0, 1f, 256, Border.NEROLAND, false);
        assertEquals(0xFFFFB347, f.clampHold(NeroFrame.CLAMP_SW));
    }

    @Test
    void theNerolandFrameWidensTheLayoutByItsGlow() {
        assertEquals(NeroFrame.BEZEL, MinimapFrame.frameWidth(Border.NEROLAND, false));
        assertEquals(2, MinimapFrame.frameWidth(Border.NEROLAND, true), "high contrast overrides the border");
        assertEquals(NeroFrame.GLOW, MinimapFrame.frameOutset(Border.NEROLAND, false));
        assertEquals(0, MinimapFrame.frameOutset(Border.NEROLAND, true));
        assertEquals(0, MinimapFrame.frameOutset(Border.NERO, false));
        assertEquals(0, MinimapFrame.frameWidth(Border.NONE, false));

        za.co.neroland.neromaps.settings.MinimapSettings s = new za.co.neroland.neromaps.settings.MinimapSettings();
        MinimapLayout l = new MinimapLayout();
        l.compute(s, 480, 270, 0, 0, NeroFrame.BEZEL, NeroFrame.GLOW);
        assertEquals(NeroFrame.GLOW, l.outset);
        assertEquals(4 + NeroFrame.GLOW + NeroFrame.BEZEL, l.top, "the glow stays inside the safe margin");
        assertEquals(480 - 4 - NeroFrame.GLOW - NeroFrame.BEZEL - s.size, l.left);
        s.anchor = za.co.neroland.neromaps.settings.MinimapSettings.Anchor.FREE;
        s.freeX = 1f;
        s.freeY = 1f;
        l.compute(s, 480, 270, 0, 0, NeroFrame.BEZEL, NeroFrame.GLOW);
        assertTrue(l.right() + NeroFrame.BEZEL + NeroFrame.GLOW <= 480 - 4, "the outer edge inside the margin");
        assertTrue(l.bottom() + NeroFrame.BEZEL + NeroFrame.GLOW <= 270 - 4);
        // the readouts start under the whole outer extent (glow and docking clamps), and still fit the safe area
        s.anchor = za.co.neroland.neromaps.settings.MinimapSettings.Anchor.BOTTOM_LEFT;
        l.compute(s, 480, 270, 0, 4, NeroFrame.BEZEL, NeroFrame.GLOW);
        assertEquals(l.bottom() + NeroFrame.BEZEL + NeroFrame.GLOW + MinimapLayout.READOUT_GAP, l.readoutY);
        assertTrue(l.readoutY - MinimapLayout.READOUT_GAP + MinimapLayout.readoutHeight(4) <= 270 - 4);
    }
}

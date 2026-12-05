package za.co.neroland.neromaps.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import za.co.neroland.neromaps.engine.FlowGeometry;
import za.co.neroland.neromaps.engine.NeroFrame;
import za.co.neroland.neromaps.engine.NeroPalette;

/**
 * The Neroland frame's screen pieces, drawn with plain fills so they stay crisp at every GUI scale: the hull bezel
 * round a rectangle (the world map's viewport, the Star Chart), its docking clamps, the conduit along its top edge,
 * and the dark plate with chamfered lower corners and a teal underline (the minimap's readouts, title plates and panel
 * headers). A skin only: nothing here takes input or moves a control. Client only.
 */
public final class NeroChrome {

    /** Plate background: the surface colour, nearly opaque. */
    public static final int PLATE = (NeroPalette.SURFACE & 0xFFFFFF) | 0xE6000000;
    /** Height of a one-line title plate. */
    public static final int TITLE_H = 13;

    private NeroChrome() {
    }

    /**
     * The hull bezel just inside {@code x0..x1, y0..y1}: a 1 px starsteel highlight on the outside, a 2 px surface body
     * and a 1 px void groove on the inside.
     */
    public static void bezel(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
        band(g, x0, y0, x1, y1, 0, 1, NeroPalette.STARSTEEL);
        band(g, x0, y0, x1, y1, 1, 2, NeroPalette.SURFACE);
        band(g, x0, y0, x1, y1, 3, 1, NeroPalette.VOID);
    }

    /** An outline {@code w} wide, {@code inset} inside the rectangle. */
    private static void band(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int inset, int w, int argb) {
        int ax = x0 + inset;
        int ay = y0 + inset;
        int bx = x1 - inset;
        int by = y1 - inset;
        g.fill(ax, ay, bx, ay + w, argb);
        g.fill(ax, by - w, bx, by, argb);
        g.fill(ax, ay + w, ax + w, by - w, argb);
        g.fill(bx - w, ay + w, bx, by - w, argb);
    }

    /** The four docking clamps hugging the bezel's corners (7 px nero-alloy brackets), each with its core light. */
    public static void clamps(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int light) {
        clamp(g, x0, y0, 1, 1, light);
        clamp(g, x1, y0, -1, 1, light);
        clamp(g, x1, y1, -1, -1, light);
        clamp(g, x0, y1, 1, -1, light);
    }

    /** One clamp with its outer corner at (x, y), arms running along +sx and +sy. */
    private static void clamp(GuiGraphicsExtractor g, int x, int y, int sx, int sy, int light) {
        int ax0 = Math.min(x, x + sx * 7);
        int ax1 = Math.max(x, x + sx * 7);
        int ay0 = Math.min(y, y + sy * 7);
        int ay1 = Math.max(y, y + sy * 7);
        int hy0 = sy > 0 ? y : y - 2;
        int vx0 = sx > 0 ? x : x - 2;
        g.fill(ax0, hy0, ax1, hy0 + 2, NeroPalette.NERO_ALLOY);
        g.fill(vx0, ay0, vx0 + 2, ay1, NeroPalette.NERO_ALLOY);
        int lx = sx > 0 ? x + 1 : x - 2;
        int ly = sy > 0 ? y + 1 : y - 2;
        if ((light >>> 24) != 0) {
            g.fill(lx, ly, lx + 1, ly + 1, light);
        }
    }

    /**
     * The conduit along the bezel's top edge, in its groove ({@code y} = the groove row), from {@code x0} to
     * {@code x1}: plasma at rest, a pulse travelling left to right once every {@link NeroFrame#PULSE_PERIOD} seconds,
     * and the alert ripple ({@code ripple} 0 to 1) over it. Still with animations off.
     */
    public static void conduitTop(GuiGraphicsExtractor g, int x0, int x1, int y, double seconds, boolean animate,
            double ripple) {
        int length = x1 - x0;
        if (length <= 0) {
            return;
        }
        int base = FlowGeometry.alpha(NeroPalette.PLASMA, NeroFrame.CONDUIT_ALPHA);
        if (ripple > 0) {
            base = NeroFrame.mix(base, NeroPalette.CORE_WHITE, ripple);
        }
        g.fill(x0, y, x1, y + 1, base);
        if (!animate) {
            return;
        }
        double head = FlowGeometry.wrap(seconds / NeroFrame.PULSE_PERIOD, 1.0);
        int hx = x0 + (int) Math.floor(head * length);
        // the pulse: brightest at the head, fading over its tail behind it (wrapping round the start)
        for (int k = 0; k < (int) NeroFrame.PULSE_PX; k++) {
            int px = hx - k;
            if (px < x0) {
                px += length;
            }
            double level = 1.0 - k / NeroFrame.PULSE_PX;
            g.fill(px, y, px + 1, y + 1, NeroFrame.mix(base, NeroPalette.CORE, level));
        }
    }

    /**
     * A plate: the dark surface with its lower corners clipped (2 px chamfers) and a 1 px teal underline that follows
     * them. {@code sides} draws a starsteel edge down both sides, so a plate joined under a bezel reads as one piece.
     */
    public static void plate(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean sides) {
        if (w < 6 || h < 4) {
            g.fill(x, y, x + w, y + h, PLATE);
            return;
        }
        g.fill(x, y, x + w, y + h - 2, PLATE);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, PLATE);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, NeroPalette.NERO_ALLOY);
        g.fill(x + 1, y + h - 2, x + 2, y + h - 1, NeroPalette.NERO_ALLOY);
        g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, NeroPalette.NERO_ALLOY);
        g.fill(x, y + h - 3, x + 1, y + h - 2, NeroPalette.NERO_ALLOY);
        g.fill(x + w - 1, y + h - 3, x + w, y + h - 2, NeroPalette.NERO_ALLOY);
        if (sides) {
            g.fill(x, y, x + 1, y + h - 3, NeroPalette.STARSTEEL);
            g.fill(x + w - 1, y, x + w, y + h - 3, NeroPalette.STARSTEEL);
        }
    }

    /**
     * A title plate at (x, y): {@code title} in the core colour then {@code subtitle} in the text colour, on a plate as
     * wide as they need. Returns the plate's width.
     */
    public static int titlePlate(GuiGraphicsExtractor g, Font font, int x, int y, String title, String subtitle) {
        int gap = subtitle.isEmpty() ? 0 : 6;
        int w = font.width(title) + gap + font.width(subtitle) + 10;
        plate(g, x, y, w, TITLE_H, false);
        g.text(font, title, x + 5, y + 2, NeroPalette.CORE);
        if (!subtitle.isEmpty()) {
            g.text(font, subtitle, x + 5 + font.width(title) + gap, y + 2, 0xFFE8ECF4);
        }
        return w;
    }

    /** A thin header plate behind a panel heading at (x, y), {@code w} wide: one text line tall, teal underline. */
    public static void header(GuiGraphicsExtractor g, int x, int y, int w) {
        plate(g, x, y, w, TITLE_H, false);
    }
}

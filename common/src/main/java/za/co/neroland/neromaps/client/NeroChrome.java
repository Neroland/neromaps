package za.co.neroland.neromaps.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.engine.ControlStyle;
import za.co.neroland.neromaps.engine.FlowGeometry;
import za.co.neroland.neromaps.engine.NeroFrame;
import za.co.neroland.neromaps.engine.NeroPalette;

/**
 * The Neroland frame's screen pieces, drawn with plain fills so they stay crisp at every GUI scale: the hull bezel
 * round a rectangle (the world map's viewport, the Star Chart), its docking clamps, the conduit along its top edge,
 * and the dark plate with chamfered lower corners and a teal underline (the minimap's readouts, title plates and panel
 * headers), and the one look every clickable NeroMaps control is drawn with ({@link #button}, {@link Controls}). A
 * skin only: nothing here takes input or moves a control. Client only.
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

    // --- controls ---------------------------------------------------------------------------------------------------

    /** Scratch for {@link ControlStyle#colours}: render thread only, so one array serves every control. */
    private static final int[] STYLE = new int[ControlStyle.SIZE];

    /**
     * Draws one clickable control in the Neroland look: its plate, 1 px edge, the 2 px state bar on the left edge, the
     * focus outline just outside it and its label centred (smaller when it does not fit, then cut with an ellipsis). A disabled
     * control ({@code !w.active}) never lights on hover. Nothing is drawn for a hidden widget.
     */
    public static void button(GuiGraphicsExtractor g, Font font, AbstractWidget w, String label, ControlStyle.Kind kind,
            boolean hovered) {
        //? if >=26.4 {
        if (!w.isVisible()) {
        //?} else {
        /*if (!w.visible) {
        *///?}
            return;
        }
        int x0 = w.getX();
        int y0 = w.getY();
        int x1 = x0 + w.getWidth();
        int y1 = y0 + w.getHeight();
        ControlStyle.colours(kind, w.active, hovered, w.isFocused(), STYLE);
        int outline = STYLE[ControlStyle.OUTLINE];
        if (outline != 0) {
            g.fill(x0 - 1, y0 - 1, x1 + 1, y0, outline);
            g.fill(x0 - 1, y1, x1 + 1, y1 + 1, outline);
            g.fill(x0 - 1, y0, x0, y1, outline);
            g.fill(x1, y0, x1 + 1, y1, outline);
        }
        int edge = STYLE[ControlStyle.EDGE];
        g.fill(x0, y0, x1, y1, edge);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, STYLE[ControlStyle.PLATE]);
        int bar = STYLE[ControlStyle.BAR];
        int textLeft = x0 + 3;
        if (bar != 0) {
            g.fill(x0 + 1, y0 + 1, x0 + 1 + ControlStyle.BAR_W, y1 - 1, bar);
            textLeft = x0 + 2 + ControlStyle.BAR_W;
        }
        if (label.isEmpty()) {
            return;
        }
        int room = x1 - 3 - textLeft;
        String shown = label;
        float scale = ControlStyle.textScale(font.width(label), room);
        int space = (int) (room / scale);
        if (font.width(shown) > space) {
            String dots = "...";
            shown = font.plainSubstrByWidth(label, Math.max(0, space - font.width(dots))).stripTrailing() + dots;
        }
        if (scale < 1f) {
            small(g, font, shown, textLeft + (room - font.width(shown) * scale) / 2f,
                    y0 + (w.getHeight() - 8 * scale) / 2f, scale, STYLE[ControlStyle.TEXT]);
            return;
        }
        int tx = textLeft + (room - font.width(shown)) / 2;
        int ty = y0 + (w.getHeight() - 8) / 2;
        g.text(font, shown, tx, ty, STYLE[ControlStyle.TEXT]);
    }

    /** Text at a smaller scale, its top left corner at a fractional position. */
    private static void small(GuiGraphicsExtractor g, Font font, String text, float x, float y, float scale, int colour) {
        //? if >=1.21.6 {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        //?} else {
        /*g.pose().pushPose();
        g.pose().translate(x, y, 0f);
        g.pose().scale(scale, scale, 1f);
        *///?}
        g.text(font, text, 0, 0, colour);
        //? if >=1.21.6 {
        g.pose().popMatrix();
        //?} else {
        /*g.pose().popPose();
        *///?}
    }

    /** True when the pointer is over a shown control (enabled or not). */
    public static boolean over(AbstractWidget w, int mouseX, int mouseY) {
        //? if >=26.4 {
        return w.isVisible() && mouseX >= w.getX() && mouseX < w.getX() + w.getWidth() && mouseY >= w.getY()
        //?} else {
        /*return w.visible && mouseX >= w.getX() && mouseX < w.getX() + w.getWidth() && mouseY >= w.getY()
        *///?}
                && mouseY < w.getY() + w.getHeight();
    }

    /**
     * A hint box near the pointer, inside the screen: {@code text} word-wrapped on a plate with a teal edge top and
     * bottom. The NeroMaps screens' replacement for vanilla tooltips (the controls are drawn by {@link Controls}).
     */
    public static void hint(GuiGraphicsExtractor g, Font font, String text, int mouseX, int mouseY, int screenW,
            int screenH) {
        int maxW = Math.min(200, Math.max(60, screenW - 16));
        List<String> lines = new ArrayList<>(6);
        String rest = text.trim();
        while (!rest.isEmpty() && lines.size() < 6) {
            String part = font.plainSubstrByWidth(rest, maxW);
            if (part.isEmpty()) {
                part = rest.substring(0, 1);
            }
            int space = part.lastIndexOf(' ');
            if (part.length() < rest.length() && space > 0) {
                part = part.substring(0, space);
            }
            lines.add(part);
            rest = rest.substring(part.length()).trim();
        }
        if (lines.isEmpty()) {
            return;
        }
        int w = 0;
        for (String l : lines) {
            w = Math.max(w, font.width(l));
        }
        w += 8;
        int h = lines.size() * 10 + 6;
        int x = Math.max(2, Math.min(mouseX + 10, screenW - w - 2));
        int y = mouseY + 14;
        if (y + h > screenH - 2) {
            y = Math.max(2, mouseY - h - 4);
        }
        g.fill(x, y, x + w, y + h, (NeroPalette.SURFACE & 0xFFFFFF) | 0xF8000000);
        g.fill(x, y, x + w, y + 1, NeroPalette.NERO_ALLOY);
        g.fill(x, y + h - 1, x + w, y + h, NeroPalette.NERO_ALLOY);
        int ty = y + 4;
        for (String l : lines) {
            g.text(font, l, x + 4, ty, NeroPalette.TEXT);
            ty += 10;
        }
    }

    /**
     * The controls of one screen, drawn in the Neroland look. A screen adds its buttons with {@code addWidget} (so
     * vanilla handles their clicks, keys and focus but draws nothing) and registers each here with its state; it calls
     * {@link #draw} where its controls belong (after its panel plates, before hints) and {@link #drawHint} last.
     * Text fields and sliders stay drawn by vanilla: {@link #field} mounts them on a plate ({@link #drawFieldPlates}).
     * {@link #plain} shows a widget's label as plain text (a page number, a read-out), with no plate and no edge, so
     * it never looks clickable. Render thread only; {@link #clear} on every
     * layout.
     */
    public static final class Controls {

        private static final int BUTTON = 0;
        private static final int PLAIN = 1;
        private static final int FIELD = 2;

        private static final class Entry {
            final AbstractWidget widget;
            final int mode;
            ControlStyle.Kind kind = ControlStyle.Kind.OFF;
            @Nullable Supplier<ControlStyle.Kind> live;
            @Nullable Component hint;

            Entry(AbstractWidget widget, int mode) {
                this.widget = widget;
                this.mode = mode;
            }
        }

        private final List<Entry> entries = new ArrayList<>();

        /** Forgets every control (call at the start of each layout). */
        public void clear() {
            entries.clear();
        }

        private Entry entry(AbstractWidget w, int mode) {
            for (Entry e : entries) {
                if (e.widget == w) {
                    return e;
                }
            }
            Entry e = new Entry(w, mode);
            entries.add(e);
            return e;
        }

        /** A plain action button (state OFF). */
        public <T extends AbstractWidget> T add(T w) {
            entry(w, BUTTON);
            return w;
        }

        /** A button with a fixed state. */
        public <T extends AbstractWidget> T add(T w, ControlStyle.Kind kind) {
            entry(w, BUTTON).kind = kind;
            return w;
        }

        /** A toggle or a choice: ON while {@code on}, else OFF. */
        public <T extends AbstractWidget> T toggle(T w, boolean on) {
            return add(w, on ? ControlStyle.Kind.ON : ControlStyle.Kind.OFF);
        }

        /** A button whose state is read each frame (a toggle flipped without a new layout, a two-step confirm). */
        public <T extends AbstractWidget> T live(T w, Supplier<ControlStyle.Kind> kind) {
            entry(w, BUTTON).live = kind;
            return w;
        }

        /** A widget whose label reads as plain text: no plate, no edge, never lit. */
        public <T extends AbstractWidget> T plain(T w) {
            entry(w, PLAIN);
            return w;
        }

        /** A text field or slider vanilla draws: it gets a plate under it. */
        public <T extends AbstractWidget> T field(T w) {
            entry(w, FIELD);
            return w;
        }

        /** Shows {@code text} by the pointer while it is over {@code w} (in place of a vanilla tooltip). */
        public <T extends AbstractWidget> T hint(T w, Component text) {
            Entry e = null;
            for (Entry x : entries) {
                if (x.widget == w) {
                    e = x;
                }
            }
            if (e == null) {
                e = entry(w, w instanceof net.minecraft.client.gui.components.EditBox ? FIELD : BUTTON);
            }
            e.hint = text;
            return w;
        }

        /**
         * The plate the vanilla-drawn fields and sliders sit on: a 2 px mount round each (a surface band inside a
         * starsteel edge), drawn outside the widget only, so it may be drawn before or after the widgets.
         */
        public void drawFieldPlates(GuiGraphicsExtractor g) {
            for (Entry e : entries) {
                AbstractWidget w = e.widget;
                //? if >=26.4 {
                if (e.mode == FIELD && w.isVisible()) {
                //?} else {
                /*if (e.mode == FIELD && w.visible) {
                *///?}
                    int x0 = w.getX();
                    int y0 = w.getY();
                    int x1 = x0 + w.getWidth();
                    int y1 = y0 + w.getHeight();
                    ring(g, x0 - 2, y0 - 2, x1 + 2, y1 + 2, NeroPalette.STARSTEEL);
                    ring(g, x0 - 1, y0 - 1, x1 + 1, y1 + 1, NeroPalette.SURFACE);
                }
            }
        }

        private static void ring(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int argb) {
            g.fill(x0, y0, x1, y0 + 1, argb);
            g.fill(x0, y1 - 1, x1, y1, argb);
            g.fill(x0, y0 + 1, x0 + 1, y1 - 1, argb);
            g.fill(x1 - 1, y0 + 1, x1, y1 - 1, argb);
        }

        /** Draws every registered button and plain label. */
        public void draw(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
            for (Entry e : entries) {
                AbstractWidget w = e.widget;
                //? if >=26.4 {
                if (!w.isVisible()) {
                //?} else {
                /*if (!w.visible) {
                *///?}
                    continue;
                }
                if (e.mode == PLAIN) {
                    String label = w.getMessage().getString();
                    g.text(font, label, w.getX() + (w.getWidth() - font.width(label)) / 2,
                            w.getY() + (w.getHeight() - 8) / 2, NeroPalette.TEXT_DIM);
                } else if (e.mode == BUTTON) {
                    Supplier<ControlStyle.Kind> live = e.live;
                    ControlStyle.Kind kind = live != null ? live.get() : e.kind;
                    button(g, font, w, w.getMessage().getString(), kind, over(w, mouseX, mouseY));
                }
            }
        }

        /** The hint of the control under the pointer, or null. */
        public @Nullable Component hovered(int mouseX, int mouseY) {
            for (Entry e : entries) {
                if (e.hint != null && over(e.widget, mouseX, mouseY)) {
                    return e.hint;
                }
            }
            return null;
        }

        /** Draws the hint of the control under the pointer by the pointer, if it has one. */
        public void drawHint(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, int screenW, int screenH) {
            Component h = hovered(mouseX, mouseY);
            if (h != null) {
                NeroChrome.hint(g, font, h.getString(), mouseX, mouseY, screenW, screenH);
            }
        }
    }
}

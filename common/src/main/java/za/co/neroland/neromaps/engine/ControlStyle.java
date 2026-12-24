package za.co.neroland.neromaps.engine;

/**
 * How a Neroland control looks in each of its states: the plate, its 1 px edge, the label, the 2 px state bar on the
 * left edge and the 1 px focus outline outside it. Pure (no game types): the screens draw what this answers, and the
 * tests pin it. State is never carried by hue alone: "on" also fills the plate and lights the bar, "confirm" fills and
 * bars it in amber, "disabled" drops the edge and dims the label.
 */
public final class ControlStyle {

    /** What a control is set to (hover, focus and availability are separate). */
    public enum Kind {
        /** Idle: a plain action, or a toggle that is off. */
        OFF,
        /** A toggle that is on, or the selected choice of a set. */
        ON,
        /** Armed: the next press does something that cannot be undone (a two-step confirm). */
        WARN
    }

    /** Index of the plate colour in {@link #colours}' output. */
    public static final int PLATE = 0;
    /** Index of the 1 px edge colour. */
    public static final int EDGE = 1;
    /** Index of the label colour. */
    public static final int TEXT = 2;
    /** Index of the 2 px state bar on the left edge (0 = no bar). */
    public static final int BAR = 3;
    /** Index of the 1 px focus outline just outside the control (0 = none). */
    public static final int OUTLINE = 4;
    /** Length of the output array. */
    public static final int SIZE = 5;

    /** Width of the state bar, GUI pixels. */
    public static final int BAR_W = 2;

    private ControlStyle() {
    }

    /**
     * Fills {@code out} ({@link #SIZE} long) with the colours of a control.
     *
     * @param enabled false when the control cannot be used: no hover response, no edge highlight, dim label
     * @param hovered the pointer is over it (ignored when not enabled)
     * @param focused it has keyboard focus (drawn as an outline, also when not enabled)
     */
    public static void colours(Kind kind, boolean enabled, boolean hovered, boolean focused, int[] out) {
        boolean lit = enabled && hovered;
        int plate;
        int edge;
        int text;
        int bar;
        if (!enabled) {
            plate = NeroPalette.CONTROL_DISABLED;
            edge = NeroPalette.CONTROL_EDGE_DISABLED;
            text = NeroPalette.TEXT_DIM;
            // a disabled toggle still says which way it is set, quietly
            bar = kind == Kind.OFF ? 0 : NeroPalette.TEXT_DIM;
        } else if (kind == Kind.ON) {
            plate = lit ? NeroPalette.CONTROL_ON_LIT : NeroPalette.CONTROL_ON;
            edge = lit ? NeroPalette.CORE_WHITE : NeroPalette.CORE;
            text = NeroPalette.CORE_WHITE;
            bar = NeroPalette.CORE;
        } else if (kind == Kind.WARN) {
            plate = lit ? NeroPalette.CONTROL_WARN_LIT : NeroPalette.CONTROL_WARN;
            edge = lit ? NeroPalette.CORE_WHITE : NeroPalette.AMBER;
            text = NeroPalette.AMBER;
            bar = NeroPalette.AMBER;
        } else {
            plate = lit ? NeroPalette.CONTROL_LIT : NeroPalette.SURFACE;
            edge = lit ? NeroPalette.CORE : NeroPalette.STARSTEEL;
            text = lit ? NeroPalette.CORE_WHITE : NeroPalette.TEXT;
            bar = 0;
        }
        out[PLATE] = plate;
        out[EDGE] = edge;
        out[TEXT] = text;
        out[BAR] = bar;
        out[OUTLINE] = focused ? NeroPalette.CORE_WHITE : 0;
    }

    /** The pixels a button keeps around its label: the edges, the state bar and a gap. */
    public static final int LABEL_MARGIN = 7;

    /** How large a label is drawn that does not fit its control at full size; it is cut only when this is too wide. */
    public static final float SMALL_TEXT = 0.75f;

    /** The scale that fits a label {@code textWidth} wide into {@code room} pixels: 1, or {@link #SMALL_TEXT}. */
    public static float textScale(int textWidth, int room) {
        return textWidth <= room ? 1f : SMALL_TEXT;
    }

    /**
     * The widths of a row of tabs that share {@code total} pixels: each as wide as its label at {@link #SMALL_TEXT}
     * needs, the pixels over (or missing) spread evenly from the left.
     */
    public static int[] tabWidths(int[] textWidths, int total) {
        int n = textWidths.length;
        int[] out = new int[n];
        int sum = 0;
        for (int i = 0; i < n; i++) {
            out[i] = (int) Math.ceil(textWidths[i] * SMALL_TEXT) + LABEL_MARGIN;
            sum += out[i];
        }
        int over = total - sum;
        for (int i = 0; i < n; i++) {
            out[i] += Math.floorDiv(over, n) + (i < Math.floorMod(over, n) ? 1 : 0);
        }
        return out;
    }
}

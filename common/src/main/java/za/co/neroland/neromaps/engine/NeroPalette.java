package za.co.neroland.neromaps.engine;

/**
 * The Neroland brand palette (ARGB, fully opaque), the one source for the Neroland frame on the minimap, the world map
 * and the Star Chart. The art tool mirrors these values as {@code NL_*} in {@code tools/art/palette.py}.
 */
public final class NeroPalette {

    /** Void: the deepest background. */
    public static final int VOID = 0xFF060C12;
    /** Surface: hull plating and plates. */
    public static final int SURFACE = 0xFF0F1A27;
    /** Starsteel: highlights and the E, S, W ticks. */
    public static final int STARSTEEL = 0xFF8CB2D0;
    /** Nero-alloy teal: the docking clamps and plate underlines. */
    public static final int NERO_ALLOY = 0xFF26A69A;
    /** Plasma cyan: the conduit at rest. */
    public static final int PLASMA = 0xFF60D4E8;
    /** Core: the conduit pulse and the clamp lights. */
    public static final int CORE = 0xFF78EBDC;
    /** Core white: the alert ripple and the boot blink. */
    public static final int CORE_WHITE = 0xFFE8FFFB;
    /** Gold: the north prism. */
    public static final int GOLD = 0xFFFFC35A;
    /** Void purple: the conduit indoors (floor plans). */
    public static final int VOID_PURPLE = 0xFF9E5CCE;
    /** NeroMaps periwinkle: the outer glow. */
    public static final int PERIWINKLE = 0xFF7C8CFF;
    /** Warning amber: the Lifeline's warning. */
    public static final int AMBER = 0xFFFFB347;
    /** Danger red: past the point of no return. */
    public static final int DANGER = 0xFFFF5A4D;
    /** Primary text on a plate or control. */
    public static final int TEXT = 0xFFE8ECF4;
    /** Dim text: a control that cannot be used. */
    public static final int TEXT_DIM = 0xFF5E6B7A;
    /** A control under the pointer: the surface, lifted. */
    public static final int CONTROL_LIT = 0xFF1A2B3D;
    /** A control that is on: the surface tinted toward the core. */
    public static final int CONTROL_ON = 0xFF2E595D;
    /** A control that is on, under the pointer. */
    public static final int CONTROL_ON_LIT = 0xFF3A6E72;
    /** A control that cannot be used: below the surface. */
    public static final int CONTROL_DISABLED = 0xFF0A1119;
    /** The flat edge of a control that cannot be used. */
    public static final int CONTROL_EDGE_DISABLED = 0xFF223242;
    /** A control asking to be confirmed: the surface tinted toward amber. */
    public static final int CONTROL_WARN = 0xFF4A2E14;
    /** A control asking to be confirmed, under the pointer. */
    public static final int CONTROL_WARN_LIT = 0xFF5E3A18;

    private NeroPalette() {
    }
}

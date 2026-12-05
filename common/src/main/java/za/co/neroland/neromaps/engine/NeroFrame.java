package za.co.neroland.neromaps.engine;

/**
 * The Neroland frame's animation, as plain maths: the plasma conduit's per-segment colours (the resting line, the
 * travelling pulse, the alert ripple and the boot sweep), the four docking-clamp lights, the outer glow's tint and how
 * far the boot sweep has drawn the bezel. {@link MinimapFrame} draws from these arrays; this class draws nothing.
 *
 * <p>The conduit is {@link #SEGMENTS} equal pieces of the map's rim, numbered clockwise from north (segment 0 starts
 * at north). Time is the client clock the flow lines use ({@link FlowGeometry#seconds}). {@link #update} allocates
 * nothing. With animations off the output is a clean static frame: a steady conduit, steady lights, no sweep and no
 * ripple; the state still shows as a colour. Nothing here changes direction faster than 3 times a second.
 */
public final class NeroFrame {

    /** Conduit pieces around the rim (both shapes). */
    public static final int SEGMENTS = 64;
    /** Docking clamps: north-east, south-east, south-west and north-west, clockwise. */
    public static final int CLAMPS = 4;
    public static final int CLAMP_NE = 0;
    public static final int CLAMP_SE = 1;
    public static final int CLAMP_SW = 2;
    public static final int CLAMP_NW = 3;
    /** Bezel thickness in GUI pixels: 1 px highlight, 2 px body, 1 px groove. */
    public static final int BEZEL = 4;
    /** Glow width outside the bezel, in GUI pixels; the frame's decoration never reaches further out. */
    public static final int GLOW = 3;
    /** Quads the cardinal fittings and the clamps take at most: prism, three ticks, and per clamp two arms and a light. */
    public static final int FITTING_QUADS = 4 + CLAMPS * 3;

    /** The pulse goes round once in this many seconds; past the point of no return, once in {@link #PULSE_ALARM}. */
    public static final double PULSE_PERIOD = 6.0;
    public static final double PULSE_ALARM = 1.5;
    /** The pulse's length, head to tail, in GUI pixels. */
    public static final double PULSE_PX = 24.0;
    /** The resting conduit's opacity. */
    public static final double CONDUIT_ALPHA = 0.55;
    /** The clamp lights breathe between this opacity and full over {@link #LED_PERIOD} seconds. */
    public static final double LED_FLOOR = 0.6;
    public static final double LED_PERIOD = 3.0;
    /** The boot sweep draws the frame in over this long, then the lights blink once for {@link #BLINK_SECONDS}. */
    public static final double BOOT_SECONDS = 0.45;
    public static final double BLINK_SECONDS = 0.2;
    /** A new alert's ripple fades over this long; a ripple never restarts before the last one has faded. */
    public static final double RIPPLE_SECONDS = 0.6;
    /** A change of state cross-fades over this long. */
    public static final double FADE_SECONDS = 0.3;

    /** Frame states, in rising priority. */
    public static final int NORMAL = 0;
    public static final int INDOOR = 1;
    public static final int WARN = 2;
    public static final int NO_RETURN = 3;

    /** Unit rim directions from north, clockwise (screen y grows down), {@link #SEGMENTS} + 1 entries. */
    static final float[] UX = new float[SEGMENTS + 1];
    static final float[] UY = new float[SEGMENTS + 1];

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            double a = Math.PI * 2 * i / SEGMENTS;
            UX[i] = (float) Math.sin(a);
            UY[i] = (float) -Math.cos(a);
        }
    }

    /** Each conduit segment's colour this frame (ARGB; alpha 0 = not drawn yet by the boot sweep). */
    public final int[] segment = new int[SEGMENTS];
    /** Each clamp light's colour this frame (ARGB; alpha 0 = dark). */
    public final int[] led = new int[CLAMPS];
    /** The glow's tint (ARGB; alpha 0 = no glow). */
    public int glow;
    /** The conduit's resting colour this frame (after any cross-fade), opaque. */
    public int conduit = NeroPalette.PLASMA;
    /** How much of the rim the boot sweep has drawn, clockwise from north: 0 to 1. */
    public float sweep = 1f;

    private static final double LONG_AGO = -1e9;

    private int state = NORMAL;
    private int fromConduit = NeroPalette.PLASMA;
    private int fromGlow = NeroPalette.PERIWINKLE;
    private int fromPulse = NeroPalette.CORE;
    private int shownConduit = NeroPalette.PLASMA;
    private int shownGlow = NeroPalette.PERIWINKLE;
    private int shownPulse = NeroPalette.CORE;
    private double fadeStart = LONG_AGO;
    private double bootStart = LONG_AGO;
    private double rippleStart = LONG_AGO;
    private double phase;
    private double lastNow = Double.NaN;

    /** The frame state for a Lifeline colour state ({@link RangeGeometry}) and whether the floor plan is showing. */
    public static int state(int lifelineState, boolean indoor) {
        if (lifelineState == RangeGeometry.NO_RETURN) {
            return NO_RETURN;
        }
        if (lifelineState == RangeGeometry.WARN) {
            return WARN;
        }
        return indoor ? INDOOR : NORMAL;
    }

    /** The conduit's colour in a state. */
    public static int conduitColour(int state) {
        return switch (state) {
            case INDOOR -> NeroPalette.VOID_PURPLE;
            case WARN -> NeroPalette.AMBER;
            case NO_RETURN -> NeroPalette.DANGER;
            default -> NeroPalette.PLASMA;
        };
    }

    /** The glow's colour in a state (indoors keeps the calm glow; only the Lifeline changes it). */
    public static int glowColour(int state) {
        return switch (state) {
            case WARN -> NeroPalette.AMBER;
            case NO_RETURN -> NeroPalette.DANGER;
            default -> NeroPalette.PERIWINKLE;
        };
    }

    /** The pulse's colour in a state: the core colour at rest, else the state's colour lifted towards white. */
    public static int pulseColour(int state) {
        return state == NORMAL ? NeroPalette.CORE : mix(conduitColour(state), 0xFFFFFFFF, 0.45);
    }

    /** The pulse's period in a state, in seconds. */
    public static double pulsePeriod(int state) {
        return state == NO_RETURN ? PULSE_ALARM : PULSE_PERIOD;
    }

    /** Starts the boot sweep now (the minimap appeared). */
    public void boot(double now) {
        bootStart = now;
    }

    /** Starts the alert ripple now; false (and nothing changes) while the last ripple is still fading. */
    public boolean ripple(double now) {
        double since = now - rippleStart;
        if (since >= 0 && since < RIPPLE_SECONDS) {
            return false;
        }
        rippleStart = now;
        return true;
    }

    /** Forgets the state, the sweep, the ripple and the pulse's position (a new world). */
    public void reset() {
        state = NORMAL;
        fromConduit = shownConduit = NeroPalette.PLASMA;
        fromGlow = shownGlow = NeroPalette.PERIWINKLE;
        fromPulse = shownPulse = NeroPalette.CORE;
        fadeStart = LONG_AGO;
        bootStart = LONG_AGO;
        rippleStart = LONG_AGO;
        lastNow = Double.NaN;
    }

    /** The pulse head's position this frame, 0 to 1 clockwise from north. */
    public double pulseHead() {
        return phase;
    }

    /** The state shown this frame. */
    public int state() {
        return state;
    }

    /**
     * Works out this frame's colours.
     *
     * @param now         client clock, seconds
     * @param perimeterPx the conduit's length in GUI pixels ({@link #perimeter})
     * @param target      the state to show ({@link #state(int, boolean)}, or {@link #NORMAL} with reactions off)
     * @param animations  map animations on
     * @param glowOn      the glow setting
     */
    public void update(double now, double perimeterPx, int target, boolean animations, boolean glowOn) {
        if (target != state) {
            fromConduit = shownConduit;
            fromGlow = shownGlow;
            fromPulse = shownPulse;
            fadeStart = now;
            state = target;
        }
        double f = animations ? clamp01((now - fadeStart) / FADE_SECONDS) : 1.0;
        shownConduit = mix(fromConduit, conduitColour(target), f);
        shownGlow = mix(fromGlow, glowColour(target), f);
        shownPulse = mix(fromPulse, pulseColour(target), f);
        conduit = shownConduit;

        double period = pulsePeriod(target);
        if (Double.isNaN(lastNow)) {
            phase = FlowGeometry.wrap(now / period, 1.0);
        } else {
            double dt = Math.max(0.0, Math.min(10.0, now - lastNow));
            phase = FlowGeometry.wrap(phase + dt / period, 1.0);
        }
        lastNow = now;

        double boot = now - bootStart;
        double s = animations ? clamp01(boot / BOOT_SECONDS) : 1.0;
        sweep = (float) s;
        double rip = animations ? rippleLevel(now, rippleStart) : 0.0;
        int base = FlowGeometry.alpha(shownConduit, CONDUIT_ALPHA);
        double length = Math.max(1.0, perimeterPx);
        for (int i = 0; i < SEGMENTS; i++) {
            double c = (i + 0.5) / SEGMENTS;
            if (c > s) {
                segment[i] = 0;
                continue;
            }
            int colour = base;
            if (animations) {
                double behind = FlowGeometry.wrap(phase - c, 1.0) * length;
                if (behind < PULSE_PX) {
                    colour = mix(base, shownPulse, 1.0 - behind / PULSE_PX);
                }
            }
            if (rip > 0) {
                colour = mix(colour, NeroPalette.CORE_WHITE, rip);
            }
            segment[i] = colour;
        }
        for (int k = 0; k < CLAMPS; k++) {
            int c;
            if (!animations) {
                c = NeroPalette.CORE;
            } else if (boot < BOOT_SECONDS) {
                c = 0;
            } else if (boot < BOOT_SECONDS + BLINK_SECONDS) {
                c = NeroPalette.CORE_WHITE;
            } else {
                double wave = 0.5 + 0.5 * Math.cos(2 * Math.PI * (now / LED_PERIOD - k / (double) CLAMPS));
                c = FlowGeometry.alpha(NeroPalette.CORE, LED_FLOOR + (1 - LED_FLOOR) * wave);
            }
            led[k] = c;
        }
        glow = glowOn ? FlowGeometry.alpha(shownGlow, s) : 0;
    }

    /** The ripple's strength {@code now} for a ripple started at {@code start}: 1 at the start, fading to 0. */
    public static double rippleLevel(double now, double start) {
        double d = now - start;
        return d < 0 || d >= RIPPLE_SECONDS ? 0.0 : 1.0 - d / RIPPLE_SECONDS;
    }

    /** The pulse's intensity {@code positionPx} along a straight conduit {@code lengthPx} long (the world map's top edge). */
    public static double pulseAt(double head, double positionPx, double lengthPx) {
        double behind = FlowGeometry.wrap(head - positionPx / Math.max(1.0, lengthPx), 1.0) * lengthPx;
        return behind < PULSE_PX ? 1.0 - behind / PULSE_PX : 0.0;
    }

    /** The conduit's length for a map of half-size {@code half}: the groove runs half a pixel outside the map. */
    public static double perimeter(boolean round, float half) {
        double h = half + 0.5;
        return round ? 2 * Math.PI * h : 8 * h;
    }

    /** A screen offset's position round the rim, 0 to 1 clockwise from north. */
    public static float angleT(float x, float y) {
        double t = Math.atan2(x, -y) / (2 * Math.PI);
        return (float) (t < 0 ? t + 1 : t);
    }

    /** The clamp nearest a screen offset from the map's centre (x right, y down). */
    public static int nearestClamp(float sx, float sy) {
        if (sx >= 0) {
            return sy < 0 ? CLAMP_NE : CLAMP_SE;
        }
        return sy >= 0 ? CLAMP_SW : CLAMP_NW;
    }

    /**
     * The clamp nearest a world offset ({@code dx}, {@code dz} blocks from the player) on a map turned by
     * {@code (sin, cos)} (north-locked: 0, 1), using the minimap's own projection.
     */
    public static int nearestClamp(double dx, double dz, float sin, float cos) {
        float sx = (float) (dx * cos + dz * sin);
        float sy = (float) (-dx * sin + dz * cos);
        return nearestClamp(sx, sy);
    }

    /**
     * A point on a square rim of half-side {@code h} at {@code t} (0 to 1 clockwise from north, starting at the middle
     * of the top edge), as offsets from the centre into {@code out[o]}, {@code out[o + 1]}.
     */
    public static void squarePoint(float h, float t, float[] out, int o) {
        float s = t * 8f;
        float x;
        float y;
        if (s < 1f) {
            x = s * h;
            y = -h;
        } else if (s < 3f) {
            x = h;
            y = -h + (s - 1f) * h;
        } else if (s < 5f) {
            x = h - (s - 3f) * h;
            y = h;
        } else if (s < 7f) {
            x = -h;
            y = h - (s - 5f) * h;
        } else {
            x = -h + (s - 7f) * h;
            y = -h;
        }
        out[o] = x;
        out[o + 1] = y;
    }

    /** Mixes two ARGB colours channel by channel, alpha included ({@code t} 0 = a, 1 = b). */
    public static int mix(int a, int b, double t) {
        double k = clamp01(t);
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int ca = (a >>> shift) & 0xFF;
            int cb = (b >>> shift) & 0xFF;
            out |= ((int) Math.round(ca + (cb - ca) * k) & 0xFF) << shift;
        }
        return out;
    }

    static double clamp01(double v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }
}

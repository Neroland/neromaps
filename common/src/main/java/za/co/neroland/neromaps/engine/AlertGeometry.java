package za.co.neroland.neromaps.engine;

import za.co.neroland.neromaps.colour.MapPalette;

/**
 * Pure drawing rules for located alerts and pings: the colour per severity, the pulse, the expanding ring on the world
 * map, and where to put the mark when the alert is outside the view (the Lifeline's rim rule for the minimap,
 * {@link RangeGeometry#safeMark}; a pin on the screen's edge for the world map). No game classes, no allocation.
 *
 * <p>Severity is Core's {@code LinkAlert.Severity} ordinal: {@link #INFO}, {@link #WARN}, {@link #CRITICAL}.
 */
public final class AlertGeometry {

    public static final int INFO = 0;
    public static final int WARN = 1;
    public static final int CRITICAL = 2;

    /** Pulse periods per severity, in seconds: the more urgent, the quicker. */
    public static final double INFO_PULSE_SECONDS = 2.0;
    public static final double WARN_PULSE_SECONDS = 1.4;
    public static final double CRITICAL_PULSE_SECONDS = 0.8;
    /** Lowest alpha of a pulse. */
    public static final double PULSE_FLOOR = 0.35;
    /** The world map's ring grows from this radius to {@link #RING_MAX_PX}, in GUI pixels. */
    public static final float RING_MIN_PX = 5f;
    public static final float RING_MAX_PX = 16f;

    public static final int MARK_INSIDE = RangeGeometry.MARK_INSIDE;
    public static final int MARK_EDGE = RangeGeometry.MARK_EDGE;

    private AlertGeometry() {
    }

    /** The colour of an alert: sky blue for info, amber for a warning, red when critical, the map accent for a ping. */
    public static int colour(int severity, boolean ping) {
        if (ping) {
            return MapPalette.MAP_ACCENT_BRIGHT;
        }
        return switch (severity) {
            case WARN -> RangeGeometry.AMBER;
            case CRITICAL -> RangeGeometry.RED;
            default -> MapPalette.M_SKY;
        };
    }

    /** The pulse period of a severity (a ping pulses like a warning). */
    public static double period(int severity, boolean ping) {
        if (ping) {
            return WARN_PULSE_SECONDS;
        }
        return switch (severity) {
            case WARN -> WARN_PULSE_SECONDS;
            case CRITICAL -> CRITICAL_PULSE_SECONDS;
            default -> INFO_PULSE_SECONDS;
        };
    }

    /** The pulse's alpha factor now, between {@link #PULSE_FLOOR} and 1; a steady 1 with {@code animate} off. */
    public static double pulse(int severity, boolean ping, double seconds, boolean animate) {
        return animate ? FlowGeometry.pulse(seconds, period(severity, ping), PULSE_FLOOR) : 1.0;
    }

    /** The drawn colour now: {@link #colour} with its alpha pulsed. */
    public static int pulsed(int severity, boolean ping, double seconds, boolean animate) {
        return FlowGeometry.alpha(colour(severity, ping), pulse(severity, ping, seconds, animate));
    }

    /**
     * How far the world map's expanding ring has grown, 0 to 1, over one period; a fixed 0.5 with {@code animate} off.
     */
    public static double ringPhase(int severity, boolean ping, double seconds, boolean animate) {
        if (!animate) {
            return 0.5;
        }
        double p = period(severity, ping);
        return FlowGeometry.wrap(seconds, p) / p;
    }

    /** The ring's radius in GUI pixels for a phase. */
    public static float ringRadius(double phase) {
        double k = Math.max(0, Math.min(1, phase));
        return (float) (RING_MIN_PX + (RING_MAX_PX - RING_MIN_PX) * k);
    }

    /** The ring's colour for a phase: fading out as it grows. */
    public static int ringColour(int severity, boolean ping, double phase) {
        return FlowGeometry.alpha(colour(severity, ping), 1.0 - 0.8 * Math.max(0, Math.min(1, phase)));
    }

    /**
     * Minimap placement, the Lifeline's rule: {@link #MARK_INSIDE} at the alert when it lies within {@code limit},
     * else {@link #MARK_EDGE} on the rim in its direction. {@code out[0..1]} is the mark's offset from the centre,
     * {@code out[2..3]} the unit direction.
     */
    public static int minimapMark(float sx, float sy, float limit, boolean round, float[] out) {
        return RangeGeometry.safeMark(sx, sy, limit, round, out);
    }

    /**
     * World-map placement: {@link #MARK_INSIDE} when screen point (x, y) lies inside the rectangle shrunk by
     * {@code margin}, else {@link #MARK_EDGE} where the line from the rectangle's centre towards it meets the shrunk
     * edge. {@code out[0..1]} is the pin's screen position, {@code out[2..3]} the unit direction from the centre.
     */
    public static int screenPin(float x, float y, float left, float top, float right, float bottom, float margin,
            float[] out) {
        float l = left + margin;
        float t = top + margin;
        float r = Math.max(l, right - margin);
        float b = Math.max(t, bottom - margin);
        float cx = (l + r) * 0.5f;
        float cy = (t + b) * 0.5f;
        float dx = x - cx;
        float dy = y - cy;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        out[2] = len < 1e-4f ? 0f : dx / len;
        out[3] = len < 1e-4f ? -1f : dy / len;
        if (x >= l && x <= r && y >= t && y <= b) {
            out[0] = x;
            out[1] = y;
            return MARK_INSIDE;
        }
        float hx = (r - l) * 0.5f;
        float hy = (b - t) * 0.5f;
        float k = Float.MAX_VALUE;
        if (Math.abs(dx) > 1e-4f) {
            k = Math.min(k, hx / Math.abs(dx));
        }
        if (Math.abs(dy) > 1e-4f) {
            k = Math.min(k, hy / Math.abs(dy));
        }
        if (k == Float.MAX_VALUE) {
            k = 0f;
        }
        out[0] = cx + dx * k;
        out[1] = cy + dy * k;
        return MARK_EDGE;
    }

    /** The lang key naming a severity. */
    public static String severityKey(int severity) {
        return switch (severity) {
            case WARN -> "gui.neromaps.alert.severity.warn";
            case CRITICAL -> "gui.neromaps.alert.severity.critical";
            default -> "gui.neromaps.alert.severity.info";
        };
    }
}

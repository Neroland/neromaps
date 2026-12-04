package za.co.neroland.neromaps.colour;

/**
 * The colours of a field (heat map) cell (pure, tested): Core's {@code MapFieldInfo.Ramp} names the ramp and NeroMaps
 * owns the colours. A value is placed in the field's {@code [min, max]} range ({@link #position}), then the ramp's
 * stops are blended in straight sRGB ({@link #rgb}) and the cell gets the player's field opacity ({@link #argb}).
 * Values outside the range are clamped to its ends, and a non-finite value has no colour (transparent, as an unmeasured
 * chunk). Each ramp runs from a calm, dark low end to a
 * vivid high end, and the legend always shows the ramp bar beside the range, so a reading never depends on colour
 * alone (the value under the cursor is written out).
 */
public final class FieldRamp {

    /** {@code MapFieldInfo.Ramp} ordinals. */
    public static final int HEAT = 0;
    public static final int TOXIC = 1;
    public static final int RADIATION = 2;
    public static final int RESOURCE = 3;
    public static final int GROWTH = 4;

    /** Stops of each ramp, low to high, RGB. */
    private static final int[][] STOPS = {
            {0x1B2A6B, 0x2A7FC0, 0x3EC6C9, 0xF2D94E, 0xF08A24, 0xC9302C}, // heat: cool to hot
            {0x1F6B4F, 0x5FB85A, 0xC6D43A, 0xA38A1E, 0x7A2E8C}, // toxic: clean to poisoned
            {0x1E3A2A, 0x3F8F2E, 0xA4DE02, 0xFFE600, 0xE8178A}, // radiation: safe to irradiated
            {0x3A3F46, 0x7A6A55, 0xB0793A, 0xF2C94C, 0x9FEFF5}, // resource: poor to rich
            {0x5A4128, 0x8C7A3A, 0x9DBB3E, 0x4FAE47, 0x1E7A3A}, // growth: barren to lush
    };

    private FieldRamp() {
    }

    /** Number of ramps. */
    public static int count() {
        return STOPS.length;
    }

    /** Where {@code value} sits in {@code [min, max]}, 0..1 (NaN for a non-finite value or a bad range). */
    public static float position(float value, float min, float max) {
        if (!Float.isFinite(value) || !Float.isFinite(min) || !Float.isFinite(max) || !(min < max)) {
            return Float.NaN;
        }
        float t = (value - min) / (max - min);
        return Math.max(0f, Math.min(1f, t));
    }

    /** The ramp's opaque RGB at position {@code t} (0..1, clamped); an unknown ramp reads as heat. */
    public static int rgb(int ramp, float t) {
        int[] stops = STOPS[ramp >= 0 && ramp < STOPS.length ? ramp : HEAT];
        float c = Float.isFinite(t) ? Math.max(0f, Math.min(1f, t)) : 0f;
        float x = c * (stops.length - 1);
        int i = Math.min(stops.length - 2, (int) Math.floor(x));
        float f = x - i;
        return lerp(stops[i], stops[i + 1], f);
    }

    /**
     * The cell colour for {@code value}: the ramp colour with alpha {@code opacity} (0..1, clamped), or 0
     * (transparent) for a non-finite value.
     */
    public static int argb(int ramp, float value, float min, float max, float opacity) {
        float t = position(value, min, max);
        if (Float.isNaN(t)) {
            return 0;
        }
        return alpha(opacity) << 24 | rgb(ramp, t);
    }

    /** Opacity 0..1 as an alpha byte. */
    public static int alpha(float opacity) {
        float o = Float.isFinite(opacity) ? Math.max(0f, Math.min(1f, opacity)) : 0f;
        return Math.round(o * 255f);
    }

    private static int lerp(int a, int b, float f) {
        int r = Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * f);
        int g = Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * f);
        int bl = Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * f);
        return r << 16 | g << 8 | bl;
    }
}

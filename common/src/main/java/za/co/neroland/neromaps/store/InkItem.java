package za.co.neroland.neromaps.store;

import java.util.Arrays;
import java.util.stream.IntStream;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import za.co.neroland.neromaps.text.NameFilter;

/**
 * One mark on an ink sheet: a {@code STROKE} (an open polyline with a width of 1 to 3), a {@code ZONE} (a closed
 * polygon filled at {@link InkLimits#ZONE_FILL_ALPHA}) or a {@code NOTE} (one point with a short text). Points are
 * block x/z pairs, interleaved in {@code points} ({@code x0, z0, x1, z1, ...}); there is no height, no time and no
 * author. Immutable: the compact constructor copies and caps the array, so a decoded or received item is always
 * within {@link InkLimits}; {@link #valid()} says whether it has enough points to keep.
 */
public record InkItem(Kind kind, int colour, int width, int[] points, String text) {

    public enum Kind {
        STROKE, ZONE, NOTE;

        public static Kind byOrdinal(int o) {
            Kind[] v = values();
            return o >= 0 && o < v.length ? v[o] : null;
        }
    }

    public static final Codec<InkItem> CODEC = RecordCodecBuilder.create(i -> i.group(
            // the kind travels as its name; an unknown name becomes an invalid item (dropped by the sheet), never
            // a failed read
            Codec.STRING.fieldOf("kind").forGetter(it -> it.kind().name()),
            Codec.INT.optionalFieldOf("colour", 0xE69F00).forGetter(InkItem::colour),
            Codec.INT.optionalFieldOf("width", 1).forGetter(InkItem::width),
            Codec.INT_STREAM.xmap(IntStream::toArray, Arrays::stream).optionalFieldOf("points", new int[0])
                    .forGetter(InkItem::points),
            Codec.STRING.optionalFieldOf("text", "").forGetter(InkItem::text)
    ).apply(i, (kind, colour, width, points, text) -> new InkItem(kindOf(kind), colour, width, points, text)));

    public InkItem {
        if (kind == null) {
            // an unknown kind (a newer file, a bad packet): keep nothing, so valid() is false
            kind = Kind.STROKE;
            points = new int[0];
        }
        colour &= 0xFFFFFF;
        width = InkLimits.clampWidth(width);
        int[] src = points == null ? new int[0] : points;
        int n = Math.min(src.length / 2, InkLimits.maxPoints(kind));
        int[] copy = new int[n * 2];
        for (int j = 0; j < copy.length; j++) {
            copy[j] = InkLimits.clampCoord(src[j]);
        }
        points = copy;
        text = kind == Kind.NOTE ? NameFilter.clean(text) : "";
        if (kind != Kind.STROKE) {
            width = InkLimits.MIN_WIDTH;
        }
    }

    private static Kind kindOf(String s) {
        try {
            return Kind.valueOf(s);
        } catch (IllegalArgumentException | NullPointerException e) {
            return null;
        }
    }

    public static InkItem stroke(int colour, int width, int... xz) {
        return new InkItem(Kind.STROKE, colour, width, xz, "");
    }

    public static InkItem zone(int colour, int... xz) {
        return new InkItem(Kind.ZONE, colour, 1, xz, "");
    }

    public static InkItem note(int colour, int x, int z, String text) {
        return new InkItem(Kind.NOTE, colour, 1, new int[] {x, z}, text);
    }

    /** True when the item has the points its kind needs (and a note has text). */
    public boolean valid() {
        int n = pointCount();
        if (n < InkLimits.minPoints(kind) || n > InkLimits.maxPoints(kind)) {
            return false;
        }
        return kind != Kind.NOTE || !text.isEmpty();
    }

    public int pointCount() {
        return points.length / 2;
    }

    public int x(int i) {
        return points[i * 2];
    }

    public int z(int i) {
        return points[i * 2 + 1];
    }

    public int minX() {
        int m = Integer.MAX_VALUE;
        for (int i = 0; i < points.length; i += 2) {
            m = Math.min(m, points[i]);
        }
        return m;
    }

    public int maxX() {
        int m = Integer.MIN_VALUE;
        for (int i = 0; i < points.length; i += 2) {
            m = Math.max(m, points[i]);
        }
        return m;
    }

    public int minZ() {
        int m = Integer.MAX_VALUE;
        for (int i = 1; i < points.length; i += 2) {
            m = Math.min(m, points[i]);
        }
        return m;
    }

    public int maxZ() {
        int m = Integer.MIN_VALUE;
        for (int i = 1; i < points.length; i += 2) {
            m = Math.max(m, points[i]);
        }
        return m;
    }

    /** True when the item's bounding box meets the block rectangle {@code [x0, x1) x [z0, z1)}. */
    public boolean touches(int x0, int z0, int x1, int z1) {
        return points.length > 0 && maxX() >= x0 && minX() < x1 && maxZ() >= z0 && minZ() < z1;
    }

    /** A stable content hash, used to check that a remove request names the item the client saw. */
    public int contentHash() {
        int h = kind.ordinal();
        h = h * 31 + colour;
        h = h * 31 + width;
        h = h * 31 + Arrays.hashCode(points);
        return h * 31 + text.hashCode();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof InkItem other && kind == other.kind && colour == other.colour && width == other.width
                && Arrays.equals(points, other.points) && text.equals(other.text);
    }

    @Override
    public int hashCode() {
        return contentHash();
    }

    @Override
    public String toString() {
        // no coordinates or text: a record's default toString would print them into any log that formats an item
        return "InkItem[" + kind + ", " + pointCount() + " points]";
    }
}

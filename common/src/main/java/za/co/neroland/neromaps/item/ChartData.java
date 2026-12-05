package za.co.neroland.neromaps.item;

import java.util.Arrays;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;
import java.util.stream.LongStream;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.RecordBuilder;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.text.NameFilter;

/**
 * What a Chart carries (the {@code neromaps:chart} item component, and the {@code chart} field of a fragment): one
 * dimension, a 32 x 32-chunk square of coverage and at most one mark. A chart has <b>no owner and no author</b>: no
 * UUID, no player name, no timestamp. The format is a public contract (wiki {@code Adding-a-Layer.md}, "Chart
 * fragments"), so the parser here is strict and hand-written:
 *
 * <ul>
 *   <li>{@code dim} (string, required): a dimension id {@code namespace:path}, lowercase, at most 64 characters;</li>
 *   <li>{@code ox}, {@code oz} (integers, required): the square's north-west chunk, each within
 *       +-{@value #MAX_CHUNK};</li>
 *   <li>{@code cover} (long array, optional): the covered chunks, bit {@code dz * 32 + dx} of the square, at most
 *       {@value #WORDS} longs (more are cut off, fewer mean the rest is empty);</li>
 *   <li>{@code mark} (compound, optional): {@code x}, {@code z} (block integers inside the square), {@code y}
 *       (optional integer, -2048..4096), and exactly one of {@code label_key} (a translation key, {@code [a-z0-9_.-]},
 *       at most 128 characters, with at least one dot) or {@code label_text} (player text, cleaned by
 *       {@link NameFilter} to 32 characters and never empty).</li>
 * </ul>
 *
 * Anything else that does not match makes the chart <b>unreadable</b>: it still loads (decoding never fails, so a
 * hostile or broken stack never costs anyone their inventory), shows "Unreadable chart" and does nothing. An
 * unreadable chart writes back as an empty compound.
 */
public record ChartData(boolean readable, String dimension, int originX, int originZ, long[] cover,
        @Nullable Mark mark) {

    /** Chunks along one side of the square. */
    public static final int SIDE = 32;
    /** Longs of coverage bits ({@value #SIDE} x {@value #SIDE} chunks). */
    public static final int WORDS = SIDE * SIDE / 64;
    /** Furthest chunk coordinate (the 30 million block world border). */
    public static final int MAX_CHUNK = 1_875_000;
    /** Furthest block coordinate of a mark. */
    public static final int MAX_BLOCK = 30_000_000;
    public static final int MIN_Y = -2048;
    public static final int MAX_Y = 4096;
    public static final int MAX_DIMENSION = 64;
    public static final int MAX_KEY = 128;

    private static final Pattern DIMENSION = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Pattern KEY = Pattern.compile("[a-z0-9_.-]+");

    /** A chart that failed to parse. */
    public static final ChartData UNREADABLE = new ChartData(false, "", 0, 0, new long[WORDS], null);

    /**
     * The one mark: a block position (height optional) and a label that is either a translation key from a mod
     * ({@code translated}) or a player's text, always shown as a literal.
     */
    public record Mark(int x, OptionalInt y, int z, String label, boolean translated) {
        public Mark {
            y = y == null ? OptionalInt.empty() : y;
            label = label == null ? "" : label;
        }
    }

    public ChartData {
        long[] fixed = new long[WORDS];
        if (cover != null) {
            System.arraycopy(cover, 0, fixed, 0, Math.min(WORDS, cover.length));
        }
        cover = fixed;
        dimension = dimension == null ? "" : dimension;
    }

    /** A readable chart (the desk and tests build these; the values must already be valid). */
    public static ChartData of(String dimension, int originX, int originZ, long[] cover, @Nullable Mark mark) {
        return new ChartData(true, dimension, originX, originZ, cover, mark);
    }

    // --- coverage -------------------------------------------------------------------------------------------------

    /** Bit index of chunk {@code (cx, cz)} in the square, or -1 outside it. */
    public int bit(int chunkX, int chunkZ) {
        long dx = (long) chunkX - originX;
        long dz = (long) chunkZ - originZ;
        return dx < 0 || dz < 0 || dx >= SIDE || dz >= SIDE ? -1 : (int) (dz * SIDE + dx);
    }

    public boolean covers(int chunkX, int chunkZ) {
        int b = bit(chunkX, chunkZ);
        return b >= 0 && (cover[b >>> 6] & (1L << (b & 63))) != 0;
    }

    /** Covered chunks. */
    public int chunkCount() {
        int n = 0;
        for (long w : cover) {
            n += Long.bitCount(w);
        }
        return n;
    }

    /** True when the block position lies inside the square. */
    public boolean inSquare(int blockX, int blockZ) {
        return bit(blockX >> 4, blockZ >> 4) >= 0;
    }

    /** Visits every covered chunk, west to east, north to south. */
    public void forEachChunk(ChunkVisitor visitor) {
        for (int b = 0; b < SIDE * SIDE; b++) {
            if ((cover[b >>> 6] & (1L << (b & 63))) != 0) {
                visitor.visit(originX + b % SIDE, originZ + b / SIDE);
            }
        }
    }

    @FunctionalInterface
    public interface ChunkVisitor {
        void visit(int chunkX, int chunkZ);
    }

    // --- codec ----------------------------------------------------------------------------------------------------

    /** The lenient-to-load, strict-to-read codec: decoding never fails, it yields {@link #UNREADABLE} instead. */
    public static final Codec<ChartData> CODEC = new Codec<>() {
        @Override
        public <T> DataResult<Pair<ChartData, T>> decode(DynamicOps<T> ops, T input) {
            ChartData d;
            try {
                d = ChartData.parse(new Dynamic<>(ops, input));
            } catch (RuntimeException e) {
                d = UNREADABLE; // hostile data never crashes a load
            }
            return DataResult.success(Pair.of(d, input));
        }

        @Override
        public <T> DataResult<T> encode(ChartData input, DynamicOps<T> ops, T prefix) {
            return write(input, ops).build(prefix);
        }
    };

    /** Writes a chart's fields into a map builder (an unreadable chart writes nothing). */
    static <T> RecordBuilder<T> write(ChartData c, DynamicOps<T> ops) {
        RecordBuilder<T> b = ops.mapBuilder();
        if (!c.readable) {
            return b;
        }
        b.add("dim", ops.createString(c.dimension));
        b.add("ox", ops.createInt(c.originX));
        b.add("oz", ops.createInt(c.originZ));
        b.add("cover", ops.createLongList(LongStream.of(c.cover)));
        Mark m = c.mark;
        if (m != null) {
            RecordBuilder<T> mb = ops.mapBuilder();
            mb.add("x", ops.createInt(m.x()));
            if (m.y().isPresent()) {
                mb.add("y", ops.createInt(m.y().getAsInt()));
            }
            mb.add("z", ops.createInt(m.z()));
            mb.add(m.translated() ? "label_key" : "label_text", ops.createString(m.label()));
            b.add("mark", mb.build(ops.empty()));
        }
        return b;
    }

    /** Parses one chart compound; {@link #UNREADABLE} when anything is off contract. */
    public static <T> ChartData parse(Dynamic<T> d) {
        Optional<String> dim = d.get("dim").asString().result();
        if (dim.isEmpty() || dim.get().length() > MAX_DIMENSION || !DIMENSION.matcher(dim.get()).matches()) {
            return UNREADABLE;
        }
        OptionalInt ox = integer(d, "ox", -MAX_CHUNK, MAX_CHUNK);
        OptionalInt oz = integer(d, "oz", -MAX_CHUNK, MAX_CHUNK);
        if (ox.isEmpty() || oz.isEmpty()) {
            return UNREADABLE;
        }
        long[] cover = new long[WORDS];
        Optional<Dynamic<T>> rawCover = d.get("cover").get().result();
        if (rawCover.isPresent()) {
            Optional<LongStream> stream = rawCover.get().asLongStreamOpt().result();
            if (stream.isEmpty()) {
                return UNREADABLE;
            }
            long[] all = stream.get().limit(WORDS).toArray();
            System.arraycopy(all, 0, cover, 0, all.length);
        }
        Mark mark = null;
        Optional<Dynamic<T>> rawMark = d.get("mark").get().result();
        if (rawMark.isPresent()) {
            mark = parseMark(rawMark.get());
            if (mark == null) {
                return UNREADABLE;
            }
        }
        ChartData out = of(dim.get(), ox.getAsInt(), oz.getAsInt(), cover, mark);
        if (mark != null && !out.inSquare(mark.x(), mark.z())) {
            return UNREADABLE;
        }
        return out;
    }

    private static <T> @Nullable Mark parseMark(Dynamic<T> m) {
        OptionalInt x = integer(m, "x", -MAX_BLOCK, MAX_BLOCK);
        OptionalInt z = integer(m, "z", -MAX_BLOCK, MAX_BLOCK);
        if (x.isEmpty() || z.isEmpty()) {
            return null;
        }
        OptionalInt y = OptionalInt.empty();
        if (m.get("y").get().result().isPresent()) {
            y = integer(m, "y", MIN_Y, MAX_Y);
            if (y.isEmpty()) {
                return null;
            }
        }
        boolean hasKey = m.get("label_key").get().result().isPresent();
        boolean hasText = m.get("label_text").get().result().isPresent();
        if (hasKey == hasText) {
            return null; // exactly one label
        }
        if (hasKey) {
            Optional<String> key = m.get("label_key").asString().result();
            if (key.isEmpty() || !validKey(key.get())) {
                return null;
            }
            return new Mark(x.getAsInt(), y, z.getAsInt(), key.get(), true);
        }
        Optional<String> text = m.get("label_text").asString().result();
        if (text.isEmpty()) {
            return null;
        }
        String clean = NameFilter.clean(text.get(), NameFilter.MAX_NAME);
        return clean.isEmpty() ? null : new Mark(x.getAsInt(), y, z.getAsInt(), clean, false);
    }

    /** True for a translation key as the contract allows it. */
    public static boolean validKey(String key) {
        return key.length() <= MAX_KEY && key.indexOf('.') > 0 && KEY.matcher(key).matches();
    }

    /** True for a dimension id as the contract allows it. */
    public static boolean validDimension(String dim) {
        return dim.length() <= MAX_DIMENSION && DIMENSION.matcher(dim).matches();
    }

    /** A whole number within {@code min..max}; empty when missing, fractional, not a number or out of range. */
    static <T> OptionalInt integer(Dynamic<T> d, String key, long min, long max) {
        Optional<Number> n = d.get(key).asNumber().result();
        if (n.isEmpty()) {
            return OptionalInt.empty();
        }
        Number v = n.get();
        long l = v.longValue();
        if ((v instanceof Double || v instanceof Float) && v.doubleValue() != (double) l) {
            return OptionalInt.empty();
        }
        double dv = v.doubleValue();
        if (Double.isNaN(dv) || Math.abs(dv - l) > 1e-9 || l < min || l > max) {
            return OptionalInt.empty();
        }
        return OptionalInt.of((int) l);
    }

    // --- equality (arrays compare by content) ---------------------------------------------------------------------

    @Override
    public boolean equals(Object o) {
        return o instanceof ChartData c && c.readable == readable && c.dimension.equals(dimension)
                && c.originX == originX && c.originZ == originZ && Arrays.equals(c.cover, cover)
                && java.util.Objects.equals(c.mark, mark);
    }

    @Override
    public int hashCode() {
        return ((dimension.hashCode() * 31 + originX) * 31 + originZ) * 31 + Arrays.hashCode(cover);
    }

    @Override
    public String toString() {
        return readable ? "Chart[" + dimension + " " + originX + "," + originZ + " " + chunkCount() + " chunks"
                + (mark != null ? " marked" : "") + "]" : "Chart[unreadable]";
    }
}

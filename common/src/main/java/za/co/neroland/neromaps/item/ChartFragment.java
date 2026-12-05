package za.co.neroland.neromaps.item;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.RecordBuilder;

/**
 * One piece of a chart that another mod hands out (the {@code neromaps:chart_fragment} item component). The format is
 * the public contract in the wiki ({@code Adding-a-Layer.md}, "Chart fragments"):
 *
 * <ul>
 *   <li>{@code set} (string, required): a namespaced set id {@code namespace:path}, {@code [a-z0-9_.-]} and
 *       {@code /} in the path, at most 64 characters;</li>
 *   <li>{@code index} (integer, required): this piece, 1..{@code count};</li>
 *   <li>{@code count} (integer, required): pieces in the set, 2..9;</li>
 *   <li>{@code chart} (compound, required): the whole target chart in the {@link ChartData} format; its mark, if
 *       any, must use {@code label_key} (a translation key), never {@code label_text}.</li>
 * </ul>
 *
 * Anything off contract makes the fragment unreadable: it still loads, says "Unreadable fragment" and joins nothing.
 */
public record ChartFragment(boolean readable, String set, int index, int count, ChartData chart) {

    public static final int MIN_COUNT = 2;
    public static final int MAX_COUNT = 9;
    public static final int MAX_SET = 64;

    private static final Pattern SET = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    public static final ChartFragment UNREADABLE = new ChartFragment(false, "", 0, 0, ChartData.UNREADABLE);

    public ChartFragment {
        set = set == null ? "" : set;
        chart = chart == null ? ChartData.UNREADABLE : chart;
    }

    /** A readable fragment (tests and callers that already checked the values). */
    public static ChartFragment of(String set, int index, int count, ChartData chart) {
        return new ChartFragment(true, set, index, count, chart);
    }

    public static final Codec<ChartFragment> CODEC = new Codec<>() {
        @Override
        public <T> DataResult<Pair<ChartFragment, T>> decode(DynamicOps<T> ops, T input) {
            ChartFragment f;
            try {
                f = ChartFragment.parse(new Dynamic<>(ops, input));
            } catch (RuntimeException e) {
                f = UNREADABLE;
            }
            return DataResult.success(Pair.of(f, input));
        }

        @Override
        public <T> DataResult<T> encode(ChartFragment input, DynamicOps<T> ops, T prefix) {
            RecordBuilder<T> b = ops.mapBuilder();
            if (input.readable) {
                b.add("set", ops.createString(input.set));
                b.add("index", ops.createInt(input.index));
                b.add("count", ops.createInt(input.count));
                b.add("chart", ChartData.write(input.chart, ops).build(ops.empty()));
            }
            return b.build(prefix);
        }
    };

    /** Parses one fragment compound; {@link #UNREADABLE} when anything is off contract. */
    public static <T> ChartFragment parse(Dynamic<T> d) {
        Optional<String> set = d.get("set").asString().result();
        if (set.isEmpty() || !validSet(set.get())) {
            return UNREADABLE;
        }
        OptionalInt count = ChartData.integer(d, "count", MIN_COUNT, MAX_COUNT);
        if (count.isEmpty()) {
            return UNREADABLE;
        }
        OptionalInt index = ChartData.integer(d, "index", 1, count.getAsInt());
        if (index.isEmpty()) {
            return UNREADABLE;
        }
        Optional<Dynamic<T>> rawChart = d.get("chart").get().result();
        if (rawChart.isEmpty()) {
            return UNREADABLE;
        }
        ChartData chart = ChartData.parse(rawChart.get());
        if (!chart.readable() || (chart.mark() != null && !chart.mark().translated())) {
            return UNREADABLE;
        }
        return of(set.get(), index.getAsInt(), count.getAsInt(), chart);
    }

    public static boolean validSet(String set) {
        return set.length() <= MAX_SET && SET.matcher(set).matches();
    }
}

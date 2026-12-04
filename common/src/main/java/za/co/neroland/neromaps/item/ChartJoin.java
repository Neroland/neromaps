package za.co.neroland.neromaps.item;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

/**
 * Joining chart fragments at the Cartography Desk (pure, tested). The fragments in the desk's join slots make one
 * Chart when every one of them is readable, they all name the same set, the same count and the same target chart,
 * and together they hold every index 1..count. A duplicate index is allowed (it just is not needed) but every
 * fragment in the slots is used up on a join. Anything else shows what is wrong: the missing indexes, or that the
 * pieces belong to different sets.
 */
public final class ChartJoin {

    /** Why the slots do not make a chart yet. */
    public enum State {
        /** No fragment in the slots. */
        EMPTY,
        /** A fragment does not parse. */
        UNREADABLE,
        /** The pieces belong to different sets (or disagree on the count or the chart). */
        MIXED,
        /** Some indexes are missing ({@link Result#missing()}). */
        INCOMPLETE,
        /** Every index is there: {@link Result#chart()} is the joined chart. */
        COMPLETE
    }

    /** The outcome: the state, the missing indexes (1-based, ascending) and, when complete, the chart. */
    public record Result(State state, List<Integer> missing, @Nullable ChartData chart, String set, int count) {
        public Result {
            missing = List.copyOf(missing);
            set = set == null ? "" : set;
        }
    }

    private ChartJoin() {
    }

    /** Checks the fragments in the slots ({@code null} entries are empty slots). */
    public static Result join(List<@Nullable ChartFragment> slots) {
        ChartFragment first = null;
        int pieces = 0;
        for (ChartFragment f : slots) {
            if (f == null) {
                continue;
            }
            pieces++;
            if (!f.readable()) {
                return new Result(State.UNREADABLE, List.of(), null, "", 0);
            }
            if (first == null) {
                first = f;
            } else if (!f.set().equals(first.set()) || f.count() != first.count()
                    || !f.chart().equals(first.chart())) {
                return new Result(State.MIXED, List.of(), null, "", 0);
            }
        }
        if (pieces == 0 || first == null) {
            return new Result(State.EMPTY, List.of(), null, "", 0);
        }
        boolean[] have = new boolean[first.count() + 1];
        for (ChartFragment f : slots) {
            if (f != null) {
                have[f.index()] = true;
            }
        }
        List<Integer> missing = new ArrayList<>();
        for (int i = 1; i <= first.count(); i++) {
            if (!have[i]) {
                missing.add(i);
            }
        }
        if (!missing.isEmpty()) {
            return new Result(State.INCOMPLETE, missing, null, first.set(), first.count());
        }
        return new Result(State.COMPLETE, List.of(), first.chart(), first.set(), first.count());
    }
}

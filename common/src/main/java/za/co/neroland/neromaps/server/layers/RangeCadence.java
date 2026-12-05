package za.co.neroland.neromaps.server.layers;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.network.Payloads;

/**
 * When a viewer's travel ranges go out (pure, no server). The server asks the providers every {@link #POLL_TICKS}
 * ticks; a range that appears or disappears (or moves to another dimension) is sent at once, a change of value (the
 * reach shrinking, a safe point added) at most once every {@link #MIN_SEND_TICKS} ticks, and nothing is sent while
 * nothing changed. So the client's ring follows within about a second and a new or ended range shows within a quarter
 * of a second, without a packet every poll.
 */
public final class RangeCadence {

    /** Ticks between provider polls (a quarter of a second). */
    public static final int POLL_TICKS = 5;
    /** Fewest ticks between two sends of a changed value (one second). */
    public static final int MIN_SEND_TICKS = 20;

    /** What to do with this poll's ranges. */
    public enum Decision {
        /** Same as last sent: nothing to do. */
        NONE,
        /** Send now. */
        SEND,
        /** Changed, but sent too recently: wait for a later poll. */
        HOLD
    }

    private RangeCadence() {
    }

    /**
     * {@code last} is what the viewer was last sent (null: nothing yet, read as an empty list), {@code ticksSinceSend}
     * how long ago that was.
     */
    public static Decision decide(@Nullable List<Payloads.RangeInfo> last, List<Payloads.RangeInfo> now,
            long ticksSinceSend) {
        List<Payloads.RangeInfo> before = last == null ? List.of() : last;
        if (before.equals(now)) {
            return Decision.NONE;
        }
        if (!sameSet(before, now)) {
            return Decision.SEND;
        }
        return ticksSinceSend >= MIN_SEND_TICKS ? Decision.SEND : Decision.HOLD;
    }

    /** True when both lists hold the same ranges by id and dimension (values aside), in any order. */
    public static boolean sameSet(List<Payloads.RangeInfo> a, List<Payloads.RangeInfo> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (Payloads.RangeInfo x : a) {
            boolean found = false;
            for (Payloads.RangeInfo y : b) {
                if (x.id().equals(y.id()) && x.dimension().equals(y.dimension())) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }
}

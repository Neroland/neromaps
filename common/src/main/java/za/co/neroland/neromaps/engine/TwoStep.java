package za.co.neroland.neromaps.engine;

/**
 * An in-place two-step confirm: the first press arms the control for {@link #WINDOW_MS}, a second press inside that
 * window fires it, and the latch disarms on its own when the window runs out. Pure (the caller passes the clock), so
 * one instance per control can sit in a screen field. Arming one latch does not touch any other.
 */
public final class TwoStep {

    /** How long an armed control waits for its second press, milliseconds. */
    public static final long WINDOW_MS = 3000L;

    private long armedAt = Long.MIN_VALUE;

    /**
     * A press at {@code now}. Returns true when this press confirms (the control was armed and the window still open);
     * the latch is then disarmed. Otherwise it arms the latch and returns false.
     */
    public boolean press(long now) {
        if (armed(now)) {
            armedAt = Long.MIN_VALUE;
            return true;
        }
        armedAt = now;
        return false;
    }

    /** Whether the control is waiting for its confirming press at {@code now}. */
    public boolean armed(long now) {
        return armedAt != Long.MIN_VALUE && now >= armedAt && now - armedAt < WINDOW_MS;
    }

    /** Disarms the latch (another control was used, or the target changed). */
    public void reset() {
        armedAt = Long.MIN_VALUE;
    }
}

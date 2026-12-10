package za.co.neroland.neromaps.telemetry;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The telemetry filter walks a throwable's cause and suppressed graph. Such graphs can be cyclic (an
 * exception suppressed by its own cause); the walk must end instead of overflowing the stack.
 */
class TouchesNeroMapsTest {

    private static RuntimeException foreign(String message) {
        RuntimeException e = new RuntimeException(message);
        e.setStackTrace(new StackTraceElement[] {
                new StackTraceElement("com.example.Other", "run", "Other.java", 1) });
        return e;
    }

    @Test
    void cyclicSuppressedGraphEnds() {
        RuntimeException outer = foreign("outer");
        RuntimeException cause = foreign("cause");
        outer.initCause(cause);
        cause.addSuppressed(outer);
        assertFalse(NeroMapsTelemetry.touchesNeroMaps(outer));
    }

    @Test
    void findsOwnFrameBehindACycle() {
        RuntimeException outer = foreign("outer");
        RuntimeException cause = foreign("cause");
        RuntimeException ours = new RuntimeException("ours");
        ours.setStackTrace(new StackTraceElement[] {
                new StackTraceElement("za.co.neroland.neromaps.Example", "run", "Example.java", 1) });
        outer.initCause(cause);
        cause.addSuppressed(outer);
        cause.addSuppressed(ours);
        assertTrue(NeroMapsTelemetry.touchesNeroMaps(outer));
    }

    @Test
    void wideGraphIsBounded() {
        RuntimeException root = foreign("root");
        for (int i = 0; i < NeroMapsTelemetry.MAX_THROWABLES * 4; i++) {
            RuntimeException child = foreign("child");
            child.addSuppressed(root);
            root.addSuppressed(child);
        }
        assertFalse(NeroMapsTelemetry.touchesNeroMaps(root));
    }
}

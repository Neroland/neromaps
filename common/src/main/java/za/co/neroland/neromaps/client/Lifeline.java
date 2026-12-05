package za.co.neroland.neromaps.client;

import java.util.List;

import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.engine.RangeGeometry;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.settings.MinimapSettings;

/**
 * The Lifeline's client state, worked out once a client tick from the travel ranges the server sent this player (they
 * are this player's own and nobody else's): the range shown (the smallest reach in the current dimension), its nearest
 * safe point and the colour state. The minimap, the world map and the readout all read these fields. Memory only:
 * nothing here is written anywhere, and the player's position is only read, never kept beyond this tick's distances.
 * Client thread only.
 */
public final class Lifeline {

    /** The range shown, or null (none in this dimension, policy off, or both Lifeline settings off). */
    public static Payloads.@Nullable RangeInfo active;
    public static int reach;
    public static int warn;
    /** The nearest safe point of {@link #active} (block coordinates), when {@link #hasSafe}. */
    public static boolean hasSafe;
    public static int safeX;
    public static int safeZ;
    /** Distance to that safe point in blocks; NaN without one. */
    public static double safeDistance = Double.NaN;
    /** {@link RangeGeometry#NORMAL}, {@link RangeGeometry#WARN} or {@link RangeGeometry#NO_RETURN}. */
    public static int state;

    private static final int[] REACH = new int[Payloads.MAX_RANGES];
    private static final String[] DIMS = new String[Payloads.MAX_RANGES];

    private Lifeline() {
    }

    /** True when the server allows ranges and this player wants any part of the Lifeline. */
    public static boolean wanted(MinimapSettings s) {
        ClientState st = ClientState.INSTANCE;
        return st.serverHasMod() && st.allows(PolicySnapshot.Feature.RANGES) && (s.showRangeRing || s.showSafeArrow);
    }

    /** Once a client tick, with the player's current position (read, not kept). */
    public static void update(MinimapSettings s, String dimension, double px, double pz) {
        active = null;
        hasSafe = false;
        safeDistance = Double.NaN;
        state = RangeGeometry.NORMAL;
        if (!wanted(s)) {
            return;
        }
        List<Payloads.RangeInfo> ranges = ClientState.INSTANCE.extras().ranges();
        int n = Math.min(ranges.size(), REACH.length);
        for (int i = 0; i < n; i++) {
            REACH[i] = ranges.get(i).reach();
            DIMS[i] = ranges.get(i).dimension();
        }
        int pick = RangeGeometry.pick(REACH, DIMS, n, dimension);
        for (int i = 0; i < n; i++) {
            DIMS[i] = null;
        }
        if (pick < 0) {
            return;
        }
        Payloads.RangeInfo r = ranges.get(pick);
        active = r;
        reach = r.reach();
        warn = r.warn();
        int safe = RangeGeometry.nearestSafe(r.safe(), px, pz);
        if (safe >= 0) {
            hasSafe = true;
            safeX = r.safe()[safe * 2];
            safeZ = r.safe()[safe * 2 + 1];
            safeDistance = RangeGeometry.distance(safeX, safeZ, px, pz);
        }
        state = RangeGeometry.state(reach, warn, safeDistance);
    }

    /** A range's label for display: its own, or "Range" when it has none. */
    public static String label(Payloads.RangeInfo r) {
        Payloads.Label l = r.label();
        if (l.text().isEmpty()) {
            return Component.translatable("gui.neromaps.lifeline.range").getString();
        }
        return l.literal() ? l.text() : Component.translatable(l.text(), l.args().toArray()).getString();
    }

    /** The lang key of a readout line for a colour state (so the state is never told by colour alone). */
    public static String readoutKey(int state) {
        return switch (state) {
            case RangeGeometry.WARN -> "gui.neromaps.lifeline.readout.low";
            case RangeGeometry.NO_RETURN -> "gui.neromaps.lifeline.readout.no_return";
            default -> "gui.neromaps.lifeline.readout";
        };
    }
}

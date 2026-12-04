package za.co.neroland.neromaps.server;

import java.util.Collection;

import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.InkLimits;

/**
 * The pure checks behind the map-ink handlers, kept free of game classes so the tests run them as the server does.
 * Names and note texts are checked by {@link za.co.neroland.neromaps.store.MapPlayerState} (the one name filter);
 * the caps by {@link InkLimits}.
 */
public final class InkRules {

    /** Widest an item may be, in blocks, along x or z: a real drawing spans a map view, not the world. */
    public static final int MAX_SPAN = 16_384;

    /** Why an ink request is refused, or {@code OK}. */
    public enum Verdict { OK, DISABLED, BAD_OP, BAD_DIMENSION, BAD_ITEM }

    private InkRules() {
    }

    /** An edit: the policy allows ink, the op is known, and a new sheet names a dimension the server has. */
    public static Verdict edit(boolean policyAllows, int op, String dimension, Collection<String> knownDimensions) {
        if (!policyAllows) {
            return Verdict.DISABLED;
        }
        if (op < 0 || op >= Payloads.InkEdit.OPS) {
            return Verdict.BAD_OP;
        }
        if (op == Payloads.InkEdit.CREATE && !dimensionOk(dimension, knownDimensions)) {
            return Verdict.BAD_DIMENSION;
        }
        return Verdict.OK;
    }

    /** An add: the policy allows ink and the item is sane (see {@link #itemOk}). */
    public static Verdict add(boolean policyAllows, InkItem item) {
        if (!policyAllows) {
            return Verdict.DISABLED;
        }
        return itemOk(item) ? Verdict.OK : Verdict.BAD_ITEM;
    }

    public static boolean dimensionOk(String dimension, Collection<String> knownDimensions) {
        return dimension != null && !dimension.isEmpty() && knownDimensions.contains(dimension);
    }

    /**
     * True when the item has the points its kind needs, no point sits on the coordinate clamp (a point that far out
     * was clamped from garbage) and it spans at most {@link #MAX_SPAN} blocks each way.
     */
    public static boolean itemOk(InkItem item) {
        if (item == null || !item.valid()) {
            return false;
        }
        for (int i = 0; i < item.points().length; i++) {
            int v = item.points()[i];
            if (v <= -InkLimits.MAX_COORD || v >= InkLimits.MAX_COORD) {
                return false;
            }
        }
        return (long) item.maxX() - item.minX() <= MAX_SPAN && (long) item.maxZ() - item.minZ() <= MAX_SPAN;
    }

    /**
     * A print onto a wall map: the policy allows ink, the wall shows a print, and the sheet is in the dimension the
     * wall's print shows ({@code sheet} 0 = clear, always allowed when ink is on).
     */
    public static Verdict print(boolean policyAllows, int sheet, String wallDimension, String sheetDimension) {
        if (!policyAllows) {
            return Verdict.DISABLED;
        }
        if (sheet == 0) {
            return Verdict.OK;
        }
        if (wallDimension == null || wallDimension.isEmpty() || !wallDimension.equals(sheetDimension)) {
            return Verdict.BAD_DIMENSION;
        }
        return Verdict.OK;
    }
}

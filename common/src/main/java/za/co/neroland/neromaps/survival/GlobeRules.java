package za.co.neroland.neromaps.survival;

import java.util.List;
import java.util.function.Predicate;

/**
 * The Planet Globe's dimension cycle (pure; unit-tested). A use moves the globe to the next dimension, in the server's
 * own level order, that the user has explored at least one chunk of, wrapping round; with no other such dimension it
 * stays where it is. The check is made on the server against the user's own explored map only.
 */
public final class GlobeRules {

    private GlobeRules() {
    }

    /**
     * The dimension the globe shows after a use.
     *
     * @param dimensions the server's dimensions, in its level order
     * @param current    what the globe shows now (it may be missing from {@code dimensions}, e.g. a removed mod)
     * @param explored   whether the user has explored at least one chunk of a dimension
     */
    public static String next(List<String> dimensions, String current, Predicate<String> explored) {
        int n = dimensions.size();
        if (n == 0) {
            return current;
        }
        int at = dimensions.indexOf(current);
        for (int step = 1; step <= n; step++) {
            String d = dimensions.get(Math.floorMod(at + step, n));
            if (d.equals(current)) {
                continue;
            }
            if (explored.test(d)) {
                return d;
            }
        }
        return current;
    }

    /**
     * What a globe stores for a shown dimension: nothing (the empty string) for the dimension it stands in, so a globe
     * moved by a piston or a structure into another dimension still shows where it is.
     */
    public static String stored(String shown, String standsIn) {
        return shown.equals(standsIn) ? "" : shown;
    }
}

package za.co.neroland.neromaps.survival;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class GlobeRulesTest {

    static final String OW = "minecraft:overworld";
    static final String NE = "minecraft:the_nether";
    static final String END = "minecraft:the_end";
    static final String LUNA = "nerospace:luna";
    static final List<String> DIMS = List.of(OW, NE, END, LUNA);

    @Test
    void movesToTheNextExploredDimensionInServerOrder() {
        Set<String> explored = Set.of(OW, END, LUNA);
        assertEquals(END, GlobeRules.next(DIMS, OW, explored::contains), "skips the unexplored nether");
        assertEquals(LUNA, GlobeRules.next(DIMS, END, explored::contains));
    }

    @Test
    void wrapsRound() {
        Set<String> explored = Set.of(OW, LUNA);
        assertEquals(OW, GlobeRules.next(DIMS, LUNA, explored::contains));
    }

    @Test
    void staysPutWhenNothingElseIsExplored() {
        assertEquals(OW, GlobeRules.next(DIMS, OW, Set.of(OW)::contains));
        assertEquals(OW, GlobeRules.next(DIMS, OW, Set.<String>of()::contains),
                "not even the current one explored: still stays");
        assertEquals(OW, GlobeRules.next(List.of(), OW, d -> true));
    }

    @Test
    void aDimensionTheServerNoLongerHasStartsFromTheTop() {
        assertEquals(OW, GlobeRules.next(DIMS, "removed:mod", Set.of(OW, NE)::contains));
    }

    @Test
    void theDimensionItStandsInIsStoredAsEmpty() {
        assertEquals("", GlobeRules.stored(OW, OW));
        assertEquals(NE, GlobeRules.stored(NE, OW));
    }
}

package za.co.neroland.neromaps.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class CardModelTest {

    @Test
    void primitivesNestedObjectsAndArraysBecomeRows() {
        List<CardModel.Row> rows = CardModel.rows("{\"name\":\"Main controller\",\"fuel_level\":42,\"online\":true,"
                + "\"owner\":null,\"stock\":{\"iron\":12,\"copperIngots\":3},\"slots\":[1,2,3,4,5,6,7]}");
        assertEquals(new CardModel.Row("Name", "Main controller"), rows.get(0));
        assertEquals(new CardModel.Row("Fuel level", "42"), rows.get(1));
        assertEquals(new CardModel.Row("Online", "yes"), rows.get(2));
        assertEquals(new CardModel.Row("Owner", "-"), rows.get(3));
        assertEquals(new CardModel.Row("Stock.iron", "12"), rows.get(4));
        assertEquals(new CardModel.Row("Stock.copper ingots", "3"), rows.get(5));
        assertEquals(new CardModel.Row("Slots", "7 [1, 2, 3, 4, 5, ...]"), rows.get(6));
        assertEquals(7, rows.size());
    }

    @Test
    void humanisesKeys() {
        assertEquals("Fuel level", CardModel.humanise("fuel_level"));
        assertEquals("Fuel level", CardModel.humanise("fuelLevel"));
        assertEquals("Fuel level", CardModel.humanise("fuel-level"));
        assertEquals("-", CardModel.humanise(""));
        assertEquals("-", CardModel.humanise("___"));
    }

    @Test
    void deepNestingShowsOneLevelThenACount() {
        List<CardModel.Row> rows = CardModel.rows("{\"a\":{\"b\":{\"c\":{\"d\":1}},\"e\":[{\"x\":1},2]}}");
        assertEquals(new CardModel.Row("A.b", "{1}"), rows.get(0));
        assertEquals(new CardModel.Row("A.e", "2 [2, ...]"), rows.get(1));
    }

    @Test
    void hostileInputIsContained() {
        // nesting far past any sane card is refused before parsing (no stack overflow)
        String deep = "[".repeat(100_000) + "]".repeat(100_000);
        assertTrue(CardModel.rows(deep).isEmpty());
        String deepObject = "{\"a\":".repeat(5_000) + "1" + "}".repeat(5_000);
        assertTrue(CardModel.rows(deepObject).isEmpty());
        // brackets inside strings do not count as nesting
        assertEquals(1, CardModel.rows("{\"x\":\"" + "[".repeat(500) + "\"}").size());
        // not JSON at all
        assertTrue(CardModel.rows("not json {").isEmpty());
        assertTrue(CardModel.rows("").isEmpty());
        assertTrue(CardModel.rows((String) null).isEmpty());
        // huge strings are clipped
        List<CardModel.Row> big = CardModel.rows("{\"" + "k".repeat(500) + "\":\"" + "v".repeat(15_000) + "\"}");
        assertEquals(CardModel.MAX_VALUE, big.get(0).value().length());
        assertTrue(big.get(0).value().endsWith("..."));
        assertTrue(big.get(0).label().length() <= CardModel.MAX_LABEL);
        // formatting codes, control characters and bidi controls go; nothing is left to format
        List<CardModel.Row> fmt = CardModel.rows("{\"\\u00a7ctitle\":\"\\u00a7k\\u00a7lBold\\u202eevil\\u0000\\n"
                + "line\"}");
        assertEquals("Title", fmt.get(0).label());
        assertEquals("Boldevil line", fmt.get(0).value());
        assertFalse(fmt.get(0).value().contains("\u00a7"));
        // a value that looks like a translation key or a format stays plain text
        assertEquals("%s neromaps.card.unavailable", CardModel.rows("{\"v\":\"%s neromaps.card.unavailable\"}")
                .get(0).value());
    }

    @Test
    void nonObjectRootsAndRowCap() {
        assertEquals(List.of(new CardModel.Row("Value", "12")), CardModel.rows("12"));
        assertEquals(List.of(new CardModel.Row("Value", "3 [a, b, c]")), CardModel.rows("[\"a\",\"b\",\"c\"]"));
        assertEquals(List.of(new CardModel.Row("Value", "hi")), CardModel.rows("\"hi\""));
        assertTrue(CardModel.rows("null").isEmpty());
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < 100; i++) {
            sb.append(i == 0 ? "" : ",").append("\"k").append(i).append("\":").append(i);
        }
        assertEquals(CardModel.MAX_ROWS, CardModel.rows(sb.append('}').toString()).size());
        StringBuilder nested = new StringBuilder("{\"n\":{");
        for (int i = 0; i < 100; i++) {
            nested.append(i == 0 ? "" : ",").append("\"k").append(i).append("\":").append(i);
        }
        assertEquals(CardModel.MAX_ROWS, CardModel.rows(nested.append("}}").toString()).size());
    }

    @Test
    void clipNeverSplitsASurrogatePair() {
        String emoji = "\uD83D\uDE00";
        String s = "a".repeat(60) + emoji + "bbbbbbbbb";
        String c = CardModel.clip(s, 64);
        assertTrue(c.length() <= 64);
        assertFalse(Character.isHighSurrogate(c.charAt(c.length() - 4)));
    }
}

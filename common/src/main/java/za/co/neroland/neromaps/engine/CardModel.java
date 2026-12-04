package za.co.neroland.neromaps.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

/**
 * Turns a marker card's answer (a link module section's JSON, as the viewer) into label and value rows. Pure, tested,
 * and defensive: the JSON comes from another mod and may be anything.
 *
 * <ul>
 * <li>top-level primitives are rows; {@code null} shows as a dash;</li>
 * <li>a nested object is flattened one level with dotted labels ({@code "fuel.level"}); anything deeper shows as a
 * count of its entries;</li>
 * <li>an array shows its size and up to {@link #ARRAY_SHOWN} primitive entries;</li>
 * <li>a root that is not an object is shown as one row labelled {@code value};</li>
 * <li>at most {@link #MAX_ROWS} rows; labels clipped to {@link #MAX_LABEL} and values to {@link #MAX_VALUE}
 * characters; keys humanised ({@code fuel_level} reads "Fuel level");</li>
 * <li>every control character, formatting code ({@code §} and the character after it) and bidirectional control is
 * removed. The screen draws each row as a literal component: no value is ever a translation key or a format.</li>
 * </ul>
 */
public final class CardModel {

    public static final int MAX_ROWS = 24;
    public static final int MAX_VALUE = 64;
    public static final int MAX_LABEL = 48;
    public static final int ARRAY_SHOWN = 5;
    /** Nesting deeper than this is refused before parsing (a guard for parsers that recurse). */
    public static final int MAX_DEPTH = 64;
    /** Longest JSON text read, in characters (the wire already caps it at 16 KiB of UTF-8). */
    public static final int MAX_JSON_CHARS = 65_536;

    /** One row: a humanised label and a clean value, both plain text. */
    public record Row(String label, String value) {
    }

    private CardModel() {
    }

    /** The rows for a card answer's JSON text; empty for text that is not JSON or is nested too deep. */
    public static List<Row> rows(String json) {
        if (json == null || json.isEmpty() || json.length() > MAX_JSON_CHARS || depth(json) > MAX_DEPTH) {
            return List.of();
        }
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (RuntimeException | StackOverflowError e) {
            return List.of();
        }
        return rows(root);
    }

    /** The rows for parsed JSON. */
    public static List<Row> rows(JsonElement root) {
        List<Row> out = new ArrayList<>();
        if (root == null || root.isJsonNull()) {
            return out;
        }
        if (!root.isJsonObject()) {
            add(out, "Value", value(root));
            return Collections.unmodifiableList(out);
        }
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject().entrySet()) {
            if (out.size() >= MAX_ROWS) {
                break;
            }
            String label = humanise(clean(e.getKey()));
            JsonElement v = e.getValue();
            if (v != null && v.isJsonObject()) {
                JsonObject inner = v.getAsJsonObject();
                if (inner.size() == 0) {
                    add(out, label, "-");
                }
                for (Map.Entry<String, JsonElement> f : inner.entrySet()) {
                    if (out.size() >= MAX_ROWS) {
                        break;
                    }
                    add(out, label + "." + humanise(clean(f.getKey())).toLowerCase(Locale.ROOT), value(f.getValue()));
                }
            } else {
                add(out, label, value(v));
            }
        }
        return Collections.unmodifiableList(out);
    }

    private static void add(List<Row> out, String label, String value) {
        if (out.size() < MAX_ROWS) {
            out.add(new Row(clip(clean(label), MAX_LABEL), clip(clean(value), MAX_VALUE)));
        }
    }

    /** A value as one line: a primitive's text, an array's size and first entries, a nested object's entry count. */
    static String value(JsonElement v) {
        if (v == null || v.isJsonNull()) {
            return "-";
        }
        if (v.isJsonPrimitive()) {
            JsonPrimitive p = v.getAsJsonPrimitive();
            if (p.isBoolean()) {
                return p.getAsBoolean() ? "yes" : "no";
            }
            return clip(p.getAsString(), MAX_VALUE * 2);
        }
        if (v.isJsonArray()) {
            JsonArray a = v.getAsJsonArray();
            StringBuilder sb = new StringBuilder();
            sb.append(a.size());
            int shown = 0;
            for (JsonElement e : a) {
                if (shown >= ARRAY_SHOWN || sb.length() > MAX_VALUE * 2) {
                    break;
                }
                if (e == null || !e.isJsonPrimitive()) {
                    continue;
                }
                sb.append(shown == 0 ? " [" : ", ").append(clip(value(e), MAX_VALUE));
                shown++;
            }
            if (shown > 0) {
                if (a.size() > shown) {
                    sb.append(", ...");
                }
                sb.append(']');
            }
            return sb.toString();
        }
        return "{" + v.getAsJsonObject().size() + "}";
    }

    /** {@code fuel_level}, {@code fuelLevel} and {@code fuel-level} all read "Fuel level". */
    public static String humanise(String key) {
        if (key == null || key.isEmpty()) {
            return "-";
        }
        StringBuilder sb = new StringBuilder(key.length() + 4);
        char prev = 0;
        for (int i = 0; i < key.length() && sb.length() < MAX_LABEL * 2; i++) {
            char c = key.charAt(i);
            if (c == '_' || c == '-' || c == '.' || Character.isWhitespace(c)) {
                if (sb.length() > 0 && sb.charAt(sb.length() - 1) != ' ') {
                    sb.append(' ');
                }
            } else if (Character.isUpperCase(c) && Character.isLowerCase(prev)) {
                sb.append(' ').append(Character.toLowerCase(c));
            } else {
                sb.append(sb.length() == 0 ? c : Character.toLowerCase(c));
            }
            prev = c;
        }
        String s = sb.toString().trim();
        if (s.isEmpty()) {
            return "-";
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /**
     * Removes control characters, formatting codes ({@code §} and the character after it) and bidirectional controls,
     * and folds line breaks into spaces.
     */
    public static String clean(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(s.length(), MAX_VALUE * 4));
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '§') {
                i++; // the formatting code's own character goes too
                continue;
            }
            if (c == '\n' || c == '\r' || c == '\t') {
                sb.append(' ');
                continue;
            }
            if (Character.isISOControl(c) || bidi(c)) {
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    private static boolean bidi(char c) {
        return c == '؜' || c == '‎' || c == '‏' || (c >= '‪' && c <= '‮')
                || (c >= '⁦' && c <= '⁩');
    }

    /** At most {@code max} characters, with "..." when cut; never splits a surrogate pair. */
    public static String clip(String s, int max) {
        if (s == null) {
            return "";
        }
        if (s.length() <= max) {
            return s;
        }
        int end = Math.max(0, max - 3);
        if (end > 0 && Character.isHighSurrogate(s.charAt(end - 1))) {
            end--;
        }
        return s.substring(0, end) + "...";
    }

    /** The deepest bracket nesting in {@code json}, ignoring brackets inside strings. */
    static int depth(String json) {
        int depth = 0;
        int max = 0;
        boolean inString = false;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            switch (c) {
                case '"' -> inString = true;
                case '{', '[' -> {
                    depth++;
                    max = Math.max(max, depth);
                }
                case '}', ']' -> depth = Math.max(0, depth - 1);
                default -> {
                }
            }
        }
        return max;
    }
}

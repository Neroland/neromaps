package za.co.neroland.neromaps.item;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.OptionalInt;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import org.junit.jupiter.api.Test;

/** The Chart's item data: round trips, limits, hostile input, and translation-key vs player-text labels. */
class ChartDataTest {

    static final String OW = "minecraft:overworld";

    static long[] cover(int... bits) {
        long[] c = new long[ChartData.WORDS];
        for (int b : bits) {
            c[b >>> 6] |= 1L << (b & 63);
        }
        return c;
    }

    static ChartData decode(JsonElement json) {
        return ChartData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
    }

    static ChartData decode(String json) {
        return decode(JsonParser.parseString(json));
    }

    static ChartData nbtTrip(ChartData d) {
        Tag t = ChartData.CODEC.encodeStart(NbtOps.INSTANCE, d).getOrThrow();
        return ChartData.CODEC.parse(NbtOps.INSTANCE, t).getOrThrow();
    }

    @Test
    void roundTripsThroughNbtAndJson() {
        ChartData d = ChartData.of(OW, -40, 12, cover(0, 33, 1023),
                new ChartData.Mark(-620, OptionalInt.of(71), 200, "Old mine", false));
        assertTrue(d.readable());
        assertEquals(3, d.chunkCount());
        assertEquals(d, nbtTrip(d));
        JsonElement json = ChartData.CODEC.encodeStart(JsonOps.INSTANCE, d).getOrThrow();
        assertEquals(d, decode(json));
        ChartData noMark = ChartData.of("nerospace:cindara", 0, 0, cover(5), null);
        assertEquals(noMark, nbtTrip(noMark));
        ChartData noY = ChartData.of(OW, 0, 0, cover(), new ChartData.Mark(3, OptionalInt.empty(), 4,
                "nerospace.chart.landing", true));
        assertEquals(noY, nbtTrip(noY));
        assertTrue(nbtTrip(noY).mark().y().isEmpty());
    }

    @Test
    void coverageGeometry() {
        ChartData d = ChartData.of(OW, 10, -5, cover(0, 31, 32, 1023), null);
        assertTrue(d.covers(10, -5));
        assertTrue(d.covers(41, -5));
        assertTrue(d.covers(10, -4));
        assertTrue(d.covers(41, 26));
        assertFalse(d.covers(9, -5));
        assertFalse(d.covers(42, 26));
        assertTrue(d.inSquare(10 * 16, -5 * 16));
        assertFalse(d.inSquare(10 * 16 - 1, -5 * 16));
        int[] n = {0};
        d.forEachChunk((x, z) -> n[0]++);
        assertEquals(4, n[0]);
    }

    @Test
    void theExampleFromTheWikiParses() {
        ChartData d = decode("""
                {"dim": "minecraft:overworld", "ox": -16, "oz": -16, "cover": [15, 0, 0, 0],
                 "mark": {"x": -100, "y": 64, "z": -90, "label_key": "neroruins.chart.vault"}}""");
        assertTrue(d.readable());
        assertEquals(4, d.chunkCount());
        assertNotNull(d.mark());
        assertTrue(d.mark().translated());
        assertEquals("neroruins.chart.vault", d.mark().label());
        assertEquals(64, d.mark().y().getAsInt());
    }

    @Test
    void limitsAreEnforced() {
        // more than 16 words: the rest is cut off
        long[] many = new long[40];
        java.util.Arrays.fill(many, -1L);
        CompoundTag t = (CompoundTag) ChartData.CODEC.encodeStart(NbtOps.INSTANCE, ChartData.of(OW, 0, 0, cover(),
                null)).getOrThrow();
        t.put("cover", new LongArrayTag(many));
        ChartData d = ChartData.CODEC.parse(NbtOps.INSTANCE, t).getOrThrow();
        assertTrue(d.readable());
        assertEquals(1024, d.chunkCount());
        // player text is cleaned and cut to 32 characters
        ChartData longText = decode("""
                {"dim": "minecraft:overworld", "ox": 0, "oz": 0,
                 "mark": {"x": 1, "z": 1, "label_text": "§cA very long place name that keeps going and going"}}""");
        assertTrue(longText.readable());
        assertTrue(longText.mark().label().length() <= 32);
        assertFalse(longText.mark().label().contains("§"));
        assertFalse(longText.mark().translated());
    }

    @Test
    void offContractDataIsUnreadableNeverAnError() {
        String[] bad = {
            "{}",
            "{\"dim\": \"Overworld\", \"ox\": 0, \"oz\": 0}",
            "{\"dim\": \"minecraft:overworld\", \"ox\": 0}",
            "{\"dim\": \"minecraft:overworld\", \"ox\": 0.5, \"oz\": 0}",
            "{\"dim\": \"minecraft:overworld\", \"ox\": 99999999, \"oz\": 0}",
            "{\"dim\": \"minecraft:overworld\", \"ox\": 0, \"oz\": 0, \"cover\": \"lots\"}",
            // a mark outside the square
            "{\"dim\": \"minecraft:overworld\", \"ox\": 0, \"oz\": 0, \"mark\": {\"x\": 600, \"z\": 0, \"label_key\": \"a.b\"}}",
            // both labels, or none
            "{\"dim\": \"minecraft:overworld\", \"ox\": 0, \"oz\": 0, \"mark\": {\"x\": 1, \"z\": 1, \"label_key\": \"a.b\", \"label_text\": \"x\"}}",
            "{\"dim\": \"minecraft:overworld\", \"ox\": 0, \"oz\": 0, \"mark\": {\"x\": 1, \"z\": 1}}",
            // a key that is not a key, an empty text, a y out of range
            "{\"dim\": \"minecraft:overworld\", \"ox\": 0, \"oz\": 0, \"mark\": {\"x\": 1, \"z\": 1, \"label_key\": \"Hello there\"}}",
            "{\"dim\": \"minecraft:overworld\", \"ox\": 0, \"oz\": 0, \"mark\": {\"x\": 1, \"z\": 1, \"label_text\": \"§r\"}}",
            "{\"dim\": \"minecraft:overworld\", \"ox\": 0, \"oz\": 0, \"mark\": {\"x\": 1, \"y\": 99999, \"z\": 1, \"label_text\": \"x\"}}",
            "[1, 2, 3]",
            "\"a chart\"",
            "42",
        };
        for (String b : bad) {
            ChartData d = assertDoesNotThrow(() -> decode(b), b);
            assertFalse(d.readable(), b);
            assertEquals(0, d.chunkCount(), b);
        }
        // hostile NBT shapes
        CompoundTag t = new CompoundTag();
        t.put("dim", new ListTag());
        t.put("ox", StringTag.valueOf("0"));
        assertFalse(ChartData.CODEC.parse(NbtOps.INSTANCE, t).getOrThrow().readable());
        assertFalse(ChartData.CODEC.parse(NbtOps.INSTANCE, StringTag.valueOf("x")).getOrThrow().readable());
        // unreadable writes back as an empty compound and stays unreadable
        Tag empty = ChartData.CODEC.encodeStart(NbtOps.INSTANCE, ChartData.UNREADABLE).getOrThrow();
        assertTrue(empty instanceof CompoundTag c && c.isEmpty());
        assertFalse(nbtTrip(ChartData.UNREADABLE).readable());
    }

    @Test
    void keyLabelsAndTextLabelsStayApart() {
        ChartData key = decode("""
                {"dim": "minecraft:overworld", "ox": 0, "oz": 0, "mark": {"x": 1, "z": 1, "label_key": "a.b_c"}}""");
        ChartData text = decode("""
                {"dim": "minecraft:overworld", "ox": 0, "oz": 0, "mark": {"x": 1, "z": 1, "label_text": "a.b_c"}}""");
        assertTrue(key.mark().translated());
        assertFalse(text.mark().translated());
        assertFalse(key.equals(text), "the same string as a key and as text are different marks");
        assertTrue(nbtTrip(key).mark().translated());
        assertFalse(nbtTrip(text).mark().translated());
        assertTrue(ChartData.validKey("nerospace.chart.landing"));
        assertFalse(ChartData.validKey("nodot"));
        assertFalse(ChartData.validKey(".leading"));
        assertFalse(ChartData.validKey("a.b".repeat(60)));
    }

    @Test
    void chartsCarryNoIdentity() {
        ChartData d = ChartData.of(OW, 0, 0, cover(1, 2, 3), new ChartData.Mark(5, OptionalInt.of(70), 5,
                "Camp", false));
        String snbt = ChartData.CODEC.encodeStart(NbtOps.INSTANCE, d).getOrThrow().toString().toLowerCase(
                java.util.Locale.ROOT);
        assertFalse(snbt.contains("uuid") || snbt.contains("owner") || snbt.contains("player")
                || snbt.contains("author") || snbt.contains("time"), snbt);
        for (java.lang.reflect.RecordComponent rc : ChartData.class.getRecordComponents()) {
            assertFalse(rc.getType() == java.util.UUID.class, rc.getName());
        }
        assertNull(ChartData.UNREADABLE.mark());
    }

    @Test
    void parseWorksOnADynamicToo() {
        ChartData d = ChartData.parse(new Dynamic<>(JsonOps.INSTANCE,
                JsonParser.parseString("{\"dim\": \"a:b\", \"ox\": 1, \"oz\": 2}")));
        assertTrue(d.readable());
        assertEquals(1, d.originX());
        assertEquals(2, d.originZ());
    }
}

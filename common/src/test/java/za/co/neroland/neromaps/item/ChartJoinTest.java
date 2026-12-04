package za.co.neroland.neromaps.item;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.OptionalInt;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

import org.junit.jupiter.api.Test;

/** Chart fragments: the strict parser and joining a set at the desk. */
class ChartJoinTest {

    static final ChartData TARGET = ChartData.of("minecraft:overworld", -16, -16, ChartDataTest.cover(0, 1, 2),
            new ChartData.Mark(-100, OptionalInt.of(64), -90, "neroruins.chart.vault", true));

    static ChartFragment piece(int index, int count) {
        return ChartFragment.of("neroruins:sunken_vault", index, count, TARGET);
    }

    @Test
    void everyIndexJoinsIntoTheChart() {
        ChartJoin.Result r = ChartJoin.join(Arrays.asList(piece(2, 3), null, piece(1, 3), piece(3, 3)));
        assertEquals(ChartJoin.State.COMPLETE, r.state());
        assertEquals(TARGET, r.chart());
        assertTrue(r.missing().isEmpty());
        // a spare duplicate does not stop the join
        assertEquals(ChartJoin.State.COMPLETE,
                ChartJoin.join(List.of(piece(1, 2), piece(2, 2), piece(2, 2))).state());
    }

    @Test
    void missingPiecesAreListed() {
        ChartJoin.Result r = ChartJoin.join(Arrays.asList(piece(2, 5), piece(5, 5), null));
        assertEquals(ChartJoin.State.INCOMPLETE, r.state());
        assertEquals(List.of(1, 3, 4), r.missing());
        assertNull(r.chart());
        assertEquals(ChartJoin.State.EMPTY, ChartJoin.join(Arrays.asList(null, null)).state());
    }

    @Test
    void mixedSetsAndUnreadablePiecesNeverJoin() {
        ChartFragment other = ChartFragment.of("neroruins:other", 2, 2, TARGET);
        assertEquals(ChartJoin.State.MIXED, ChartJoin.join(List.of(piece(1, 2), other)).state());
        assertEquals(ChartJoin.State.MIXED, ChartJoin.join(List.of(piece(1, 2), piece(2, 3))).state(),
                "the same set with another count");
        ChartFragment otherChart = ChartFragment.of("neroruins:sunken_vault", 2, 2,
                ChartData.of("minecraft:overworld", 0, 0, null, null));
        assertEquals(ChartJoin.State.MIXED, ChartJoin.join(List.of(piece(1, 2), otherChart)).state());
        assertEquals(ChartJoin.State.UNREADABLE,
                ChartJoin.join(List.of(piece(1, 2), ChartFragment.UNREADABLE)).state());
    }

    @Test
    void fragmentsRoundTripAndTheParserIsStrict() {
        ChartFragment f = piece(2, 4);
        Tag t = ChartFragment.CODEC.encodeStart(NbtOps.INSTANCE, f).getOrThrow();
        assertEquals(f, ChartFragment.CODEC.parse(NbtOps.INSTANCE, t).getOrThrow());
        ChartFragment wiki = ChartFragment.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"set": "neroruins:sunken_vault", "index": 2, "count": 3,
                 "chart": {"dim": "minecraft:overworld", "ox": -16, "oz": -16, "cover": [7],
                           "mark": {"x": -100, "y": 64, "z": -90, "label_key": "neroruins.chart.vault"}}}""")).getOrThrow();
        assertTrue(wiki.readable());
        assertEquals(3, wiki.chart().chunkCount());
        String[] bad = {
            "{\"set\": \"NoNamespace\", \"index\": 1, \"count\": 2, \"chart\": {\"dim\": \"a:b\", \"ox\": 0, \"oz\": 0}}",
            "{\"set\": \"a:b\", \"index\": 3, \"count\": 2, \"chart\": {\"dim\": \"a:b\", \"ox\": 0, \"oz\": 0}}",
            "{\"set\": \"a:b\", \"index\": 0, \"count\": 2, \"chart\": {\"dim\": \"a:b\", \"ox\": 0, \"oz\": 0}}",
            "{\"set\": \"a:b\", \"index\": 1, \"count\": 1, \"chart\": {\"dim\": \"a:b\", \"ox\": 0, \"oz\": 0}}",
            "{\"set\": \"a:b\", \"index\": 1, \"count\": 10, \"chart\": {\"dim\": \"a:b\", \"ox\": 0, \"oz\": 0}}",
            "{\"set\": \"a:b\", \"index\": 1, \"count\": 2}",
            "{\"set\": \"a:b\", \"index\": 1, \"count\": 2, \"chart\": {\"ox\": 0, \"oz\": 0}}",
            // a fragment's mark must be a translation key, never player text
            "{\"set\": \"a:b\", \"index\": 1, \"count\": 2, \"chart\": {\"dim\": \"a:b\", \"ox\": 0, \"oz\": 0,"
                    + " \"mark\": {\"x\": 1, \"z\": 1, \"label_text\": \"Hi\"}}}",
            "[]",
        };
        for (String b : bad) {
            ChartFragment p = assertDoesNotThrow(() -> ChartFragment.CODEC.parse(JsonOps.INSTANCE,
                    JsonParser.parseString(b)).getOrThrow(), b);
            assertFalse(p.readable(), b);
        }
        assertFalse(ChartFragment.validSet("a:" + "x".repeat(70)));
    }
}

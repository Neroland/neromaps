package za.co.neroland.neromaps.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

import org.junit.jupiter.api.Test;

/** Map ink in the one player store: codecs, truncation, limits, the edit rules, erasure and export. */
class InkStoreTest {

    static final UUID A = MapPlayerStateTest.A;
    static final UUID B = MapPlayerStateTest.B;
    static final String OW = "minecraft:overworld";

    static InkItem line(int... xz) {
        return InkItem.stroke(0xE69F00, 2, xz);
    }

    static int sheet(MapPlayerState s, UUID who, String name) {
        int[] id = new int[1];
        assertEquals(MapPlayerState.Result.OK, s.inkCreate(who, name, OW, 0x56B4E9, "", id));
        return id[0];
    }

    @Test
    void itemsCleanThemselves() {
        InkItem wide = InkItem.stroke(0x12345678, 9, 0, 0, 1, 1);
        assertEquals(0x345678, wide.colour(), "colour is RGB only");
        assertEquals(InkLimits.MAX_WIDTH, wide.width(), "width clamped");
        assertEquals(1, InkItem.zone(0xFF, 0, 0, 4, 0, 4, 4).width(), "only strokes have a width");
        InkItem note = InkItem.note(0, 5, 6, "  Camp  §cfire  ");
        assertEquals("Camp fire", note.text(), "notes go through the name filter");
        assertTrue(note.valid());
        assertFalse(InkItem.note(0, 5, 6, "   ").valid(), "an empty note is not an item");
        assertFalse(line(1, 1).valid(), "a stroke needs two points");
        assertFalse(InkItem.zone(0, 0, 0, 1, 1).valid(), "a zone needs three points");
        assertEquals("", line(0, 0, 1, 1).text(), "only notes carry text");
        int[] many = new int[200];
        assertEquals(InkLimits.MAX_POINTS, line(many).pointCount(), "points capped");
        assertEquals(InkLimits.MAX_COORD, line(Integer.MAX_VALUE, 0, 0, 0).x(0), "coordinates clamped");
        String shown = InkItem.note(0, 1234, 5678, "Gate").toString();
        assertFalse(shown.contains("Gate") || shown.contains("1234"), "toString carries no text or coordinate");
    }

    @Test
    void limitsAreTheDocumentedNumbers() {
        assertEquals(16, InkLimits.MAX_SHEETS);
        assertEquals(256, InkLimits.MAX_ITEMS);
        assertEquals(64, InkLimits.MAX_POINTS);
        assertEquals(32, InkLimits.MAX_TEXT);
        assertTrue(InkLimits.sheetFits(15));
        assertFalse(InkLimits.sheetFits(16));
        assertTrue(InkLimits.itemFits(255, 0, 64));
        assertFalse(InkLimits.itemFits(256, 0, 2));
        assertFalse(InkLimits.itemFits(0, InkLimits.MAX_SHEET_POINTS - 1, 2), "the per-sheet point budget");
        assertEquals(1, InkLimits.maxPoints(InkItem.Kind.NOTE));
        assertEquals(3, InkLimits.minPoints(InkItem.Kind.ZONE));
        assertEquals(InkLimits.MIN_WIDTH, InkLimits.clampWidth(-4));
    }

    @Test
    void roundTripKeepsEveryItem() {
        MapPlayerState s = new MapPlayerState();
        int id = sheet(s, A, "Roads");
        assertEquals(MapPlayerState.Result.OK, s.inkAdd(A, id, line(0, 0, 10, -5, 20, 3), ""));
        assertEquals(MapPlayerState.Result.OK, s.inkAdd(A, id, InkItem.zone(0x009E73, 0, 0, 8, 0, 8, 8), ""));
        assertEquals(MapPlayerState.Result.OK, s.inkAdd(A, id, InkItem.note(0xF0E442, -3, 7, "Gate"), ""));
        assertEquals(MapPlayerState.Result.OK, s.inkSetVisible(A, id, false));
        Tag t = MapPlayerState.CODEC.encodeStart(NbtOps.INSTANCE, s).getOrThrow();
        MapPlayerState r = MapPlayerState.CODEC.parse(NbtOps.INSTANCE, t).getOrThrow();
        InkSheet back = r.find(A).orElseThrow().ink().sheet(id).orElseThrow();
        InkSheet before = s.find(A).orElseThrow().ink().sheet(id).orElseThrow();
        assertEquals(before, back);
        assertEquals("Roads", back.name());
        assertFalse(back.visible());
        assertEquals(3, back.items().size());
        assertEquals(InkItem.Kind.NOTE, back.items().get(2).kind());
        // the next id continues after the highest one loaded
        assertEquals(id + 1, sheet(r, A, "Two"));
    }

    @Test
    void aSchemaTwoRecordWithoutInkReadsAsNoInk() {
        JsonObject v2 = JsonParser.parseString("{\"version\":2,\"players\":{\"" + A + "\":{\"waypoints\":[],"
                + "\"deathWaypoints\":false}}}").getAsJsonObject();
        MapPlayerState s = MapPlayerState.CODEC.parse(JsonOps.INSTANCE, v2).getOrThrow();
        PlayerRecord rec = s.find(A).orElseThrow();
        assertTrue(rec.ink().isEmpty());
        // and ink on one record never appears on another read the same way
        sheet(s, A, "Mine");
        JsonObject saved = MapPlayerState.CODEC.encodeStart(JsonOps.INSTANCE, s).getOrThrow().getAsJsonObject();
        assertEquals(MapPlayerState.SAVE_VERSION, saved.get("version").getAsInt());
    }

    @Test
    void theCodecTruncatesInsteadOfRefusing() {
        JsonArray pts = new JsonArray();
        for (int i = 0; i < 300; i++) {
            pts.add(i);
        }
        JsonObject item = new JsonObject();
        item.addProperty("kind", "STROKE");
        item.addProperty("colour", 0xFFFFFF);
        item.addProperty("width", 2);
        item.add("points", pts);
        JsonArray items = new JsonArray();
        for (int i = 0; i < InkLimits.MAX_ITEMS + 20; i++) {
            items.add(item.deepCopy());
        }
        JsonObject unknown = item.deepCopy();
        unknown.addProperty("kind", "HOLOGRAM");
        items.add(unknown);
        JsonArray sheets = new JsonArray();
        for (int i = 1; i <= InkLimits.MAX_SHEETS + 4; i++) {
            JsonObject sh = new JsonObject();
            sh.addProperty("id", i);
            sh.addProperty("name", "S" + i);
            sh.addProperty("dim", OW);
            sh.addProperty("colour", 0);
            sh.addProperty("visible", true);
            sh.add("items", i == 1 ? items : new JsonArray());
            sheets.add(sh);
        }
        JsonObject book = new JsonObject();
        book.add("sheets", sheets);
        book.addProperty("next", 1);
        InkBook b = InkBook.CODEC.parse(JsonOps.INSTANCE, book).getOrThrow();
        assertEquals(InkLimits.MAX_SHEETS, b.sheets().size(), "sheets capped");
        InkSheet first = b.sheets().get(0);
        assertTrue(first.pointTotal() <= InkLimits.MAX_SHEET_POINTS, "points per sheet capped");
        assertTrue(first.items().size() <= InkLimits.MAX_ITEMS, "items capped");
        for (InkItem it : first.items()) {
            assertEquals(InkLimits.MAX_POINTS, it.pointCount(), "points per item capped");
            assertTrue(it.valid(), "an unknown kind is dropped, not kept broken");
        }
        assertEquals(InkLimits.MAX_POINTS, InkLimits.MAX_SHEET_POINTS / first.items().size(),
                "the sheet stops adding items at its point budget");
    }

    @Test
    void editRules() {
        MapPlayerState s = new MapPlayerState();
        assertEquals(MapPlayerState.Result.NAME_EMPTY, s.inkCreate(A, "  ", OW, 0, "", null));
        assertEquals(MapPlayerState.Result.NAME_DENIED, s.inkCreate(A, "bad word", OW, 0, "bad", null));
        assertTrue(s.find(A).isEmpty(), "a refused create keeps no record");
        for (int i = 0; i < InkLimits.MAX_SHEETS; i++) {
            sheet(s, A, "S" + i);
        }
        assertEquals(MapPlayerState.Result.LIMIT, s.inkCreate(A, "One more", OW, 0, "", null));
        int id = s.find(A).orElseThrow().ink().sheets().get(0).id();
        assertEquals(MapPlayerState.Result.INVALID, s.inkAdd(A, id, line(1, 1), ""));
        assertEquals(MapPlayerState.Result.NAME_DENIED, s.inkAdd(A, id, InkItem.note(0, 0, 0, "bad"), "bad"));
        assertEquals(MapPlayerState.Result.NOT_FOUND, s.inkAdd(B, id, line(0, 0, 1, 1), ""), "only own sheets");
        assertEquals(MapPlayerState.Result.NOT_FOUND, s.inkAdd(A, 999, line(0, 0, 1, 1), ""));
        for (int i = 0; i < InkLimits.MAX_ITEMS; i++) {
            assertEquals(MapPlayerState.Result.OK, s.inkAdd(A, id, line(i, 0, i, 1), ""));
        }
        assertEquals(MapPlayerState.Result.LIMIT, s.inkAdd(A, id, line(0, 0, 1, 1), ""));
        InkItem third = s.find(A).orElseThrow().ink().sheet(id).orElseThrow().items().get(2);
        assertEquals(MapPlayerState.Result.NOT_FOUND, s.inkRemove(A, id, 2, third.contentHash() + 1),
                "a stale remove does nothing");
        assertEquals(MapPlayerState.Result.OK, s.inkRemove(A, id, 2, third.contentHash()));
        assertEquals(InkLimits.MAX_ITEMS - 1, s.find(A).orElseThrow().ink().sheet(id).orElseThrow().items().size());
        assertEquals(MapPlayerState.Result.OK, s.inkRename(A, id, "Renamed", ""));
        assertEquals("Renamed", s.find(A).orElseThrow().ink().sheet(id).orElseThrow().name());
        assertEquals(MapPlayerState.Result.OK, s.inkClear(A, id));
        assertTrue(s.find(A).orElseThrow().ink().sheet(id).orElseThrow().items().isEmpty());
        assertEquals(MapPlayerState.Result.OK, s.inkDelete(A, id));
        assertTrue(s.find(A).orElseThrow().ink().sheet(id).isEmpty());
        assertEquals(MapPlayerState.Result.NOT_FOUND, s.inkDelete(A, id));
    }

    @Test
    void erasureTakesTheInkAndExportShowsIt() {
        MapPlayerState s = new MapPlayerState();
        int a = sheet(s, A, "Secret plan");
        s.inkAdd(A, a, InkItem.note(0, 12, 34, "Hidden base"), "");
        int b = sheet(s, B, "Other");
        s.inkAdd(B, b, line(0, 0, 5, 5), "");
        JsonObject full = PlayerExport.build(s, A);
        String text = full.toString();
        assertTrue(text.contains("Secret plan"));
        assertTrue(text.contains("Hidden base"));
        assertFalse(text.contains("Other"), "only the caller's sheets");
        JsonObject summary = CoreExport.summary(s, A);
        JsonArray sheets = summary.getAsJsonArray("inkSheets");
        assertEquals(1, sheets.size());
        assertEquals(1, sheets.get(0).getAsJsonObject().get("items").getAsInt());
        assertFalse(summary.toString().contains("Hidden base"), "the Core summary lists counts, not ink text");
        assertTrue(s.retains(A));
        s.erase(A);
        assertFalse(s.retains(A));
        assertTrue(s.find(A).isEmpty());
        assertNull(CoreExport.summary(s, A));
        assertEquals(1, s.find(B).orElseThrow().ink().sheet(b).orElseThrow().items().size(), "a bystander keeps theirs");
    }

    @Test
    void anEmptyBookKeepsNoRecord() {
        MapPlayerState s = new MapPlayerState();
        int id = sheet(s, A, "Only");
        assertEquals(MapPlayerState.Result.OK, s.inkDelete(A, id));
        assertTrue(s.find(A).isEmpty(), "deleting the last sheet of an otherwise empty record drops it");
        List<InkItem> none = new ArrayList<>();
        assertTrue(new InkSheet(1, "x", OW, 0, true, none).items().isEmpty());
    }
}

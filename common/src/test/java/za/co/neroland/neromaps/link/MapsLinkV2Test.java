package za.co.neroland.neromaps.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import za.co.neroland.nerolandcore.link.LinkActionResult;
import za.co.neroland.nerolandcore.link.LinkEvent;

import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.server.layers.FieldService;
import za.co.neroland.neromaps.server.tiles.LinkTiles;
import za.co.neroland.neromaps.server.tiles.ServerTileStore;
import za.co.neroland.neromaps.store.ConsentLedger;
import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.MapPlayerState;
import za.co.neroland.neromaps.store.ShareScope;
import za.co.neroland.neromaps.tile.Fixtures;
import za.co.neroland.neromaps.tile.TileCodec;
import za.co.neroland.neromaps.tile.TileKey;

/** The schema-2 sections, actions and events: own data only, the in-game cuts, policy locks and hostile params. */
class MapsLinkV2Test {

    static final UUID A = MapsLinkTest.A;
    static final UUID B = MapsLinkTest.B;
    static final UUID C = MapsLinkTest.C;
    static final String OW = FakeWorld.OW;
    static final String FIELD = "testmod:heat";
    static final List<String> V2 = List.of("lines", "ranges", "alerts", "system", "fields", "ink", "history");

    FakeWorld w;
    MapsLinkSnapshots snap;
    MapsLinkActions act;

    @BeforeEach
    void setUp() {
        w = new FakeWorld();
        MapsPalette pal = MapsPalette.build(Map.of("minecraft:stone", 0x7d7d7d), List.of());
        snap = new MapsLinkSnapshots(() -> w, () -> pal);
        act = new MapsLinkActions(() -> w);
        w.online.put(A, new MapsLinkWorld.Online("Ann", OW, 0, 64, 0, 0, true));
        w.online.put(B, new MapsLinkWorld.Online("Bee", OW, 5, 64, 5, 0, true));
    }

    static Map<String, String> q(String... kv) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return m;
    }

    static JsonObject obj(String... kv) {
        JsonObject o = new JsonObject();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            o.addProperty(kv[i], kv[i + 1]);
        }
        return o;
    }

    int sheet(UUID who, String name) {
        int[] id = new int[1];
        assertEquals(MapPlayerState.Result.OK, w.state.inkCreate(who, name, OW, 0x56B4E9, "rude", id));
        assertEquals(MapPlayerState.Result.OK, w.state.inkAdd(who, id[0], InkItem.stroke(0xE69F00, 2, 10, 10, 40, 40),
                "rude"));
        return id[0];
    }

    void shareSheet(UUID from, UUID to, int sheetId) {
        long[] req = new long[1];
        ConsentLedger l = new ConsentLedger(w.state, () -> 77L);
        assertEquals(ConsentLedger.Offer.SENT, l.offer(from, to, ShareScope.inkSheet(sheetId), w.today(), req));
        assertNotNull(l.accept(to, req[0]));
    }

    static Payloads.LayerItem line(String id) {
        return new Payloads.LayerItem("testmod:ducts", id, Payloads.LayerItem.LINE, 5, 0, 5, "", "label.duct", false,
                List.of(), 0xFF00FF00, 0, 0, new int[] {0, 0, 10, 10}, "", false, 0, 0, true, 2, false, List.of());
    }

    // --- schema -----------------------------------------------------------------------------------------------

    @Test
    void schemaVersionIsTwoAndEveryNewSectionIsDeclared() {
        assertEquals(2, MapsLinkModule.SCHEMA_VERSION);
        assertEquals(2, snap.schemaVersion());
        assertTrue(MapsLinkModule.SECTIONS.containsAll(V2));
        assertTrue(MapsLinkModule.ACTIONS.contains("ink_visible"));
        assertEquals(2, snap.snapshot(A, "dimensions", Map.of()).get("v").getAsInt());
        JsonObject pol = snap.snapshot(A, "dimensions", Map.of()).getAsJsonObject("policy");
        for (String k : List.of("fields", "ranges", "systemChart", "locatedAlerts", "mapInk", "timelapse", "pings")) {
            assertTrue(pol.has(k), k);
        }
        for (String s : V2) {
            JsonObject o = snap.snapshot(A, s, Map.of());
            assertEquals(2, o.get("v").getAsInt(), s);
            assertTrue(o.toString().length() < 2048, s);
        }
    }

    // --- own data only ----------------------------------------------------------------------------------------

    @Test
    void aStrangerGetsNothingFromAnyNewSection() {
        int s1 = sheet(A, "Mine");
        shareSheet(A, B, s1);
        w.lines.put(A, List.of(line("a1")));
        w.ranges.put(A, List.of(new Payloads.RangeInfo("testmod:o2", OW, 200, 40, "testmod:tank",
                Payloads.Label.NONE, 0xFF0000FF, new int[] {3, 4})));
        w.system.put(A, new Payloads.SystemChart(List.of(new Payloads.Body("testmod:home", OW, "", 1, 4, 1,
                "testmod:p", Payloads.Label.NONE, true)), List.of()));
        w.online.put(C, new MapsLinkWorld.Online("Cee", OW, 0, 64, 0, 0, true));

        assertEquals(1, snap.snapshot(A, "lines", q("dim", OW, "x0", "0", "z0", "0", "x1", "64", "z1", "64"))
                .getAsJsonArray("lines").size());
        assertEquals(0, snap.snapshot(C, "lines", q("dim", OW, "x0", "0", "z0", "0", "x1", "64", "z1", "64"))
                .getAsJsonArray("lines").size());
        assertEquals(1, snap.snapshot(A, "ranges", Map.of()).getAsJsonArray("ranges").size());
        assertEquals(0, snap.snapshot(C, "ranges", Map.of()).getAsJsonArray("ranges").size());
        assertEquals(1, snap.snapshot(A, "system", Map.of()).getAsJsonArray("bodies").size());
        assertEquals(0, snap.snapshot(C, "system", Map.of()).getAsJsonArray("bodies").size());
        JsonObject inkC = snap.snapshot(C, "ink", Map.of());
        assertEquals(0, inkC.getAsJsonArray("own").size());
        assertEquals(0, inkC.getAsJsonArray("shared").size());
        assertEquals(0, snap.snapshot(C, "alerts", Map.of()).get("activePings").getAsInt());
        // nobody's UUID ever appears
        for (String s : V2) {
            String body = snap.snapshot(B, s, Map.of()).toString();
            for (UUID u : List.of(A, B, C)) {
                assertFalse(body.contains(u.toString()), s);
            }
        }
    }

    @Test
    void rangesAreForAnOnlineViewerOnly() {
        w.ranges.put(A, List.of(new Payloads.RangeInfo("testmod:o2", OW, 200, 40, "testmod:tank",
                Payloads.Label.NONE, 0xFF0000FF, new int[0])));
        assertTrue(snap.snapshot(A, "ranges", Map.of()).get("online").getAsBoolean());
        w.online.remove(A);
        JsonObject o = snap.snapshot(A, "ranges", Map.of());
        assertFalse(o.get("online").getAsBoolean());
        assertEquals(0, o.getAsJsonArray("ranges").size());
    }

    @Test
    void inkIsOwnSheetsAndSheetsSharedWithMeUnderTheGameKeys() {
        int s1 = sheet(A, "Mine");
        sheet(A, "Private");
        JsonObject b0 = snap.snapshot(B, "ink", Map.of());
        assertEquals(0, b0.getAsJsonArray("shared").size(), "nothing before consent");
        shareSheet(A, B, s1);

        JsonObject a = snap.snapshot(A, "ink", Map.of());
        assertEquals(2, a.getAsJsonArray("own").size());
        assertEquals("s" + s1, a.getAsJsonArray("own").get(0).getAsJsonObject().get("id").getAsString());

        JsonObject b = snap.snapshot(B, "ink", Map.of());
        JsonArray shared = b.getAsJsonArray("shared");
        assertEquals(1, shared.size(), "only the shared sheet, never the private one");
        String key = shared.get(0).getAsJsonObject().get("key").getAsString();
        assertEquals(w.inkKey(A, s1), key);
        assertEquals("Ann", shared.get(0).getAsJsonObject().get("label").getAsString());

        JsonObject full = snap.snapshot(B, "ink", q("key", key)).getAsJsonObject("sheet");
        assertEquals(1, full.getAsJsonArray("itemList").size());
        assertFalse(full.has("visible"), "the owner's visibility is the owner's");
        // a stranger with the key, or B asking for an own sheet id, gets nothing
        assertTrue(snap.snapshot(C, "ink", q("key", key)).get("sheet").isJsonNull());
        assertTrue(snap.snapshot(B, "ink", q("sheet", "s" + s1)).get("sheet").isJsonNull());
        assertTrue(snap.snapshot(A, "ink", q("sheet", "s" + s1)).getAsJsonObject("sheet").has("visible"));
        // the shares section labels ink grants and gives the viewer the same key
        JsonObject in = snap.snapshot(B, "shares", Map.of()).getAsJsonArray("incoming").get(0).getAsJsonObject();
        assertEquals("INK_SHEET", in.get("scope").getAsString());
        assertEquals("Mine", in.get("label").getAsString());
        assertEquals(key, in.get("key").getAsString());
    }

    @Test
    void fieldCellsAreCutToFogOfWarAndOwnReadingsExactlyAsInGame() {
        w.fields.add(new Payloads.FieldInfo(FIELD, "field.heat", "", 0f, 1f, 0, true, 1));
        w.fieldRaw = new FieldService.Raw(true, false, new int[] {0, 1, 50}, new int[] {0, 0, 50},
                new float[] {0.5f, 0.6f, 0.9f}, false);
        w.state.markExplored(A, OW, 0, 0, 4096);
        w.state.markExplored(A, OW, 1, 0, 4096);
        w.state.markMeasured(A, FIELD, OW, 0, 0, 0);
        Map<String, String> req = q("field", FIELD, "dim", OW, "x0", "0", "z0", "0", "x1", "1000", "z1", "1000");

        JsonArray mine = snap.snapshot(A, "fields", req).getAsJsonArray("cells");
        assertEquals(1, mine.size(), "explored and measured: only chunk 0,0");
        assertEquals(0, snap.snapshot(C, "fields", req).getAsJsonArray("cells").size());

        // not measured-only: fog of war alone
        w.fieldRaw = new FieldService.Raw(false, false, new int[] {0, 1, 50}, new int[] {0, 0, 50},
                new float[] {0.5f, 0.6f, Float.NaN}, false);
        assertEquals(2, snap.snapshot(A, "fields", req).getAsJsonArray("cells").size());
        // the catalogue
        JsonObject cat = snap.snapshot(A, "fields", Map.of());
        assertEquals(FIELD, cat.getAsJsonArray("fields").get(0).getAsJsonObject().get("id").getAsString());
        // an unknown field is a bad request, never a query
        assertTrue(snap.snapshot(A, "fields", q("field", "x:y", "dim", OW, "x0", "0", "z0", "0", "x1", "1", "z1", "1"))
                .has("needParams"));
    }

    // --- policy -----------------------------------------------------------------------------------------------

    @Test
    void everyPolicyBitLocksItsSection() {
        sheet(A, "Mine");
        w.policy = FakeWorld.policy(false);
        for (String s : List.of("ranges", "alerts", "system", "fields", "ink", "history")) {
            JsonObject o = snap.snapshot(A, s, q("dim", OW));
            assertTrue(o.get("locked").getAsBoolean(), s);
        }
        assertEquals(0, snap.snapshot(A, "ink", Map.of()).getAsJsonArray("own").size());
        JsonObject vis = obj("sheet", "s1");
        vis.addProperty("visible", false);
        assertEquals("locked", act.execute(A, "ink_visible", vis).message());
        JsonObject offer = obj("player", "Bee", "scope", "INK_SHEET", "sheetId", "s1");
        assertEquals("locked", act.execute(A, "share_offer", offer).message());
    }

    // --- hostile params ---------------------------------------------------------------------------------------

    @Test
    void hostileParamsNeverThrowAndNeverQuery() {
        List<Map<String, String>> bad = List.of(Map.of(), q("dim", "../../etc"), q("dim", OW, "x0", "1e9"),
                q("dim", OW, "x0", "0", "z0", "0", "x1", "0", "z1", "999999999999"), q("field", FIELD),
                q("key", "x".repeat(500)), q("sheet", "s-1"), q("sheet", "s99999999999"),
                q("dim", OW, "day", "0", "lod", "9", "bx", "0", "bz", "0", "want", "zz"),
                q("dim", OW, "day", "999999", "lod", "0", "bx", "0", "bz", "0", "want", "1"));
        for (String s : V2) {
            for (Map<String, String> p : bad) {
                assertNotNull(snap.snapshot(A, s, p), s + " " + p);
            }
        }
        assertEquals(0, w.lineQueries, "bad bounds never reach a provider");
        assertTrue(snap.snapshot(A, "history", q("dim", OW, "day", "999999", "lod", "0", "bx", "0", "bz", "0",
                "want", "1")).has("needParams"));
    }

    @Test
    void providerQueriesAreRateLimitedPerPlayer() {
        Map<String, String> p = q("dim", OW, "x0", "0", "z0", "0", "x1", "64", "z1", "64");
        int limited = 0;
        for (int i = 0; i < 20; i++) {
            if (snap.snapshot(A, "lines", p).has("retryMs")) {
                limited++;
            }
        }
        assertTrue(limited >= 20 - MapsLinkSnapshots.QUERY_BURST - 1, "limited " + limited);
        // another player has their own window
        assertFalse(snap.snapshot(B, "lines", p).has("retryMs"));
    }

    // --- actions: the two step-2 gaps -------------------------------------------------------------------------

    @Test
    void inkSharesCanBeOfferedAndAMissingSheetIsRefused() {
        int s1 = sheet(A, "Mine");
        LinkActionResult sent = act.execute(A, "share_offer", obj("player", "Bee", "scope", "INK_SHEET", "sheetId",
                "s" + s1));
        assertTrue(sent.ok(), sent.message());
        // a sheet that does not exist used to fall through to "sent"
        assertEquals("not_found", act.execute(A, "share_offer", obj("player", "Bee", "scope", "INK_SHEET",
                "sheetId", "s42")).message());
        assertEquals("bad_scope", act.execute(A, "share_offer", obj("player", "Bee", "scope", "INK_SHEET",
                "sheetId", "nope")).message());
        assertEquals("not_found", act.execute(B, "share_offer", obj("player", "Ann", "scope", "INK_SHEET",
                "sheetId", "s" + s1)).message(), "only an own sheet can be offered");
    }

    @Test
    void inkVisibleChangesOnlyAnOwnSheet() {
        int s1 = sheet(A, "Mine");
        JsonObject off = obj("sheet", "s" + s1);
        off.addProperty("visible", false);
        assertTrue(act.execute(A, "ink_visible", off).ok());
        assertFalse(w.state.find(A).orElseThrow().ink().sheet(s1).orElseThrow().visible());
        assertEquals(List.of(Integer.toString(s1)), w.inkVisibility);
        assertEquals("not_found", act.execute(B, "ink_visible", off).message());
        assertEquals("bad_request", act.execute(A, "ink_visible", obj("sheet", "s" + s1)).message());
    }

    // --- history ----------------------------------------------------------------------------------------------

    @Test
    void historyIsMaskedToTodaysFogOfWar() throws Exception {
        w.now = 20L * 86_400_000L; // day 20, so day 5 is in the past
        byte[] b = TileCodec.encode(Fixtures.plains());
        w.past.put(TileKey.tile(0, 0, 0), new ServerTileStore.Encoded(b, TileCodec.contentHash(b)));
        // dates: pending, then the day
        assertTrue(snap.snapshot(A, "history", q("dim", OW)).get("pending").getAsBoolean());
        w.runHistory();
        assertEquals(5, snap.snapshot(A, "history", q("dim", OW)).getAsJsonArray("days").get(0).getAsInt());

        Map<String, String> page = q("dim", OW, "lod", "0", "bx", "0", "bz", "0", "day", "5", "want",
                LinkTiles.hex(1L));
        // C has explored nothing: the tile is left out and nothing is queued
        JsonObject c = snap.snapshot(C, "history", page);
        assertEquals(0, c.getAsJsonObject("tiles").size());
        assertEquals(LinkTiles.hex(0), c.get("pending").getAsString());
        assertTrue(w.historyJobs.isEmpty());
        // A explored one chunk of it: pending, then a masked copy whose etag differs from the full tile's
        w.state.markExplored(A, OW, 0, 0, 4096);
        assertEquals(LinkTiles.hex(1L), snap.snapshot(A, "history", page).get("pending").getAsString());
        w.runHistory();
        JsonObject t = snap.snapshot(A, "history", page).getAsJsonObject("tiles").getAsJsonObject("0");
        assertNotNull(t);
        assertFalse(t.get("e").getAsString().equals(LinkTiles.hex(TileCodec.contentHash(b))));
        // a day before any snapshot: nothing
        Map<String, String> early = new HashMap<>(page);
        early.put("day", "2");
        snap.snapshot(A, "history", early);
        w.runHistory();
        assertEquals(0, snap.snapshot(A, "history", early).getAsJsonObject("tiles").size());
    }

    // --- events -----------------------------------------------------------------------------------------------

    @Test
    void newEventsGoOnlyToTheirPlayerAndCarryNoContent() {
        List<LinkEvent> out = new ArrayList<>();
        MapsLinkEvents.reset();
        MapsLinkEvents.publishTo(out::add);
        try {
            MapsLinkEvents.ink(A);
            MapsLinkEvents.fields(B);
            MapsLinkEvents.alert(A, "nerologistics", true);
            MapsLinkEvents.second(w.state, w.tiles, false, w.now);
            assertEquals(3, out.size());
            for (LinkEvent e : out) {
                String body = e.toString();
                assertFalse(body.contains(OW));
                assertFalse(body.contains("Ann"));
            }
            // field readers get a hint when the catalogue changes, nobody else does
            out.clear();
            MapsLinkEvents.fieldReader(C, w.now);
            MapsLinkEvents.fieldCatalogue(1L, w.now);
            MapsLinkEvents.fieldCatalogue(2L, w.now);
            MapsLinkEvents.second(w.state, w.tiles, false, w.now);
            assertEquals(1, out.size());
            // erasure drops what is queued
            out.clear();
            MapsLinkEvents.alert(A, "nerologistics", false);
            MapsLinkEvents.ink(A);
            MapsLinkEvents.forget(A);
            MapsLinkEvents.second(w.state, w.tiles, false, w.now);
            assertTrue(out.isEmpty());
        } finally {
            MapsLinkEvents.reset();
            MapsLinkEvents.publishTo(e -> { });
        }
    }
}

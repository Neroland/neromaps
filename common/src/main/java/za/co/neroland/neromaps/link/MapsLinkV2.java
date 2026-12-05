package za.co.neroland.neromaps.link;

import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.UnaryOperator;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.fog.Visibility;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.server.layers.FieldCut;
import za.co.neroland.neromaps.server.layers.FieldService;
import za.co.neroland.neromaps.server.tiles.HistoryRules;
import za.co.neroland.neromaps.server.tiles.LinkHistory;
import za.co.neroland.neromaps.server.tiles.LinkTiles;
import za.co.neroland.neromaps.store.ConsentLedger;
import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.InkSheet;
import za.co.neroland.neromaps.store.PlayerRecord;
import za.co.neroland.neromaps.store.Waypoint;

/**
 * The schema-2 sections of the {@code neromaps} link module: {@code lines}, {@code ranges}, {@code alerts},
 * {@code system}, {@code fields}, {@code ink} and {@code history}. Each is scoped to the requesting player exactly as
 * the in-game client is: the answers come from the same server services ({@code LayerService}, {@code RangeService},
 * {@code SystemService}, {@code FieldService} with {@link FieldCut#forViewer}, the player store and the consent ledger,
 * {@link LinkHistory} masked through {@code TileService}), never from a second copy of a privacy rule. A section whose
 * policy is off answers {@code {"locked":true}} with empty contents. Pure apart from the {@link MapsLinkWorld} seam.
 */
final class MapsLinkV2 {

    /** Lines per {@code lines} answer. */
    static final int MAX_LINES = 512;
    /** Byte budget of the entries in one answer (the bridge page is 256 KiB). */
    static final int MAX_BYTES = 240 * 1024;

    static final String[] FLOW = {"FLOWING", "IDLE", "STALLED"};
    static final String[] BODY_KIND = {"STAR", "PLANET", "MOON", "STATION", "OTHER"};
    static final String[] RAMP = {"HEAT", "TOXIC", "RADIATION", "RESOURCE", "GROWTH"};

    private MapsLinkV2() {
    }

    static JsonObject head(MapsLinkWorld w) {
        JsonObject o = new JsonObject();
        o.addProperty("v", MapsLinkSnapshots.V);
        o.addProperty("asOf", w.nowMillis());
        return o;
    }

    /** The policy-off shape: {@code locked}, and each named array present and empty. */
    static JsonObject locked(MapsLinkWorld w, String... arrays) {
        JsonObject o = head(w);
        o.addProperty("locked", true);
        for (String a : arrays) {
            o.add(a, new JsonArray());
        }
        return o;
    }

    static JsonObject needParams(JsonObject o) {
        o.addProperty("needParams", true);
        return o;
    }

    /** The answer while a section's per-player query rate is spent. */
    static JsonObject limited(MapsLinkWorld w) {
        JsonObject o = head(w);
        o.addProperty("retryMs", MapsLinkSnapshots.QUERY_REFILL_MS);
        return o;
    }

    static String colour(int argb) {
        return String.format("#%06X", argb & 0xFFFFFF);
    }

    static String text(Payloads.Label l, UnaryOperator<String> translate) {
        return text(l.text(), l.literal(), l.args(), translate);
    }

    static String text(String text, boolean literal, List<String> args, UnaryOperator<String> translate) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (literal) {
            return text;
        }
        String pattern = translate.apply(text);
        try {
            return args.isEmpty() ? pattern : String.format(java.util.Locale.ROOT, pattern, args.toArray());
        } catch (java.util.IllegalFormatException e) {
            return pattern;
        }
    }

    static JsonArray points(int[] xz) {
        JsonArray pts = new JsonArray(xz.length / 2);
        for (int i = 0; i + 1 < xz.length; i += 2) {
            JsonArray pt = new JsonArray(2);
            pt.add(xz[i]);
            pt.add(xz[i + 1]);
            pts.add(pt);
        }
        return pts;
    }

    /** A {@code dim} parameter naming one of the server's dimensions, or null. */
    static @Nullable String dim(MapsLinkWorld w, Map<String, String> p) {
        String raw = p.get("dim");
        String dim = raw == null ? null : Waypoint.cleanId(raw, "");
        return dim == null || dim.isEmpty() || !MapsLinkSnapshots.knownDimension(w, dim) ? null : dim;
    }

    /** {@code x0 z0 x1 z1} as block coordinates, or null. */
    static int @Nullable [] bounds(Map<String, String> p) {
        OptionalInt x0 = MapsLinkSnapshots.intParam(p, "x0", -30_000_000, 30_000_000);
        OptionalInt z0 = MapsLinkSnapshots.intParam(p, "z0", -30_000_000, 30_000_000);
        OptionalInt x1 = MapsLinkSnapshots.intParam(p, "x1", -30_000_000, 30_000_000);
        OptionalInt z1 = MapsLinkSnapshots.intParam(p, "z1", -30_000_000, 30_000_000);
        if (x0.isEmpty() || z0.isEmpty() || x1.isEmpty() || z1.isEmpty()) {
            return null;
        }
        return new int[] {x0.getAsInt(), z0.getAsInt(), x1.getAsInt(), z1.getAsInt()};
    }

    // --- lines ------------------------------------------------------------------------------------------------

    /**
     * Lines of the map layers the viewer may see (Core's guarded query as them; layers have no policy bit of their own,
     * a provider's own scoping applies). Params: {@code dim}, {@code x0 z0 x1 z1}.
     */
    static JsonObject lines(MapsLinkWorld w, UUID me, Map<String, String> p) {
        JsonObject o = head(w);
        String dim = dim(w, p);
        int[] b = bounds(p);
        if (dim == null || b == null) {
            o.add("lines", new JsonArray());
            return needParams(o);
        }
        JsonArray out = new JsonArray();
        int bytes = 0;
        boolean truncated = false;
        for (Payloads.LayerItem it : w.lines(me, dim, b[0], b[1], b[2], b[3], MAX_LINES)) {
            if (it.shape() != Payloads.LayerItem.LINE) {
                continue;
            }
            JsonObject e = new JsonObject();
            e.addProperty("layer", it.layer());
            e.addProperty("id", it.id());
            e.add("points", points(it.coords()));
            e.addProperty("directed", it.directed());
            e.addProperty("flow", FLOW[Math.max(0, Math.min(FLOW.length - 1, it.flow()))]);
            if (it.argb() != 0) {
                e.addProperty("colour", colour(it.argb()));
            } else {
                e.add("colour", JsonNull.INSTANCE);
            }
            e.addProperty("label", text(it.label(), it.literal(), it.args(), w::translate));
            int size = e.toString().length();
            if (bytes + size > MAX_BYTES) {
                truncated = true;
                break;
            }
            bytes += size;
            out.add(e);
        }
        o.addProperty("dim", dim);
        o.add("lines", out);
        o.addProperty("truncated", truncated || out.size() >= MAX_LINES);
        return o;
    }

    // --- ranges -----------------------------------------------------------------------------------------------

    /** The viewer's own travel ranges, while they are online (ranges are live). */
    static JsonObject ranges(MapsLinkWorld w, UUID me) {
        if (!w.policy().ranges()) {
            return locked(w, "ranges");
        }
        JsonObject o = head(w);
        List<Payloads.RangeInfo> list = w.ranges(me);
        o.addProperty("online", list != null);
        JsonArray out = new JsonArray();
        if (list != null) {
            for (Payloads.RangeInfo r : list) {
                JsonObject e = new JsonObject();
                e.addProperty("id", r.id());
                e.addProperty("dim", r.dimension());
                e.addProperty("reach", r.reach());
                e.addProperty("warn", r.warn());
                e.addProperty("icon", r.icon());
                e.addProperty("colour", colour(r.argb()));
                e.addProperty("label", text(r.label(), w::translate));
                e.add("safe", points(r.safe()));
                out.add(e);
            }
        }
        o.add("ranges", out);
        return o;
    }

    // --- alerts -----------------------------------------------------------------------------------------------

    /**
     * Located alerts and pings. The server keeps neither for anyone: an alert goes straight to an online player's map
     * and a ping straight to its recipients, and neither is stored to serve the link. So this answers what is held: no
     * alert, and the count of the viewer's own pings still showing. The {@code alerts} event tells the app that an
     * alert was raised or cleared on the player's map.
     */
    static JsonObject alerts(MapsLinkWorld w, UUID me) {
        PolicySnapshot pol = w.policy();
        if (!pol.locatedAlerts() && !pol.pings()) {
            JsonObject o = locked(w, "alerts");
            o.addProperty("held", false);
            o.addProperty("activePings", 0);
            return o;
        }
        JsonObject o = head(w);
        o.addProperty("held", false);
        o.addProperty("alertsLocked", !pol.locatedAlerts());
        o.addProperty("pingsLocked", !pol.pings());
        o.add("alerts", new JsonArray());
        o.addProperty("activePings", pol.pings() ? Math.max(0, w.activePings(me)) : 0);
        return o;
    }

    // --- system -----------------------------------------------------------------------------------------------

    static JsonObject system(MapsLinkWorld w, UUID me) {
        if (!w.policy().systemChart()) {
            return locked(w, "bodies", "links");
        }
        JsonObject o = head(w);
        Payloads.SystemChart chart = w.system(me);
        JsonArray bodies = new JsonArray();
        for (Payloads.Body b : chart.bodies()) {
            JsonObject e = new JsonObject();
            e.addProperty("id", b.id());
            if (b.dimension().isEmpty()) {
                e.add("dim", JsonNull.INSTANCE);
            } else {
                e.addProperty("dim", b.dimension());
            }
            if (b.parent().isEmpty()) {
                e.add("parent", JsonNull.INSTANCE);
            } else {
                e.addProperty("parent", b.parent());
            }
            e.addProperty("orbit", b.orbit());
            e.addProperty("size", b.size());
            e.addProperty("kind", BODY_KIND[Math.max(0, Math.min(BODY_KIND.length - 1, b.kind()))]);
            e.addProperty("icon", b.icon());
            e.addProperty("label", text(b.label(), w::translate));
            e.addProperty("visited", b.visited());
            bodies.add(e);
        }
        JsonArray links = new JsonArray();
        for (Payloads.BodyLink l : chart.links()) {
            JsonObject e = new JsonObject();
            e.addProperty("id", l.id());
            e.addProperty("from", l.from());
            e.addProperty("to", l.to());
            e.addProperty("flow", FLOW[Math.max(0, Math.min(FLOW.length - 1, l.flow()))]);
            e.addProperty("directed", l.directed());
            e.addProperty("label", text(l.label(), w::translate));
            e.addProperty("colour", colour(l.argb()));
            links.add(e);
        }
        o.add("bodies", bodies);
        o.add("links", links);
        return o;
    }

    // --- fields -----------------------------------------------------------------------------------------------

    /** The field catalogue (no {@code field} param), or one field's cells cut for the viewer. */
    static JsonObject fields(MapsLinkWorld w, UUID me, Map<String, String> p, boolean mayQuery) {
        PolicySnapshot pol = w.policy();
        if (!pol.fields()) {
            return locked(w, "fields");
        }
        MapsLinkEvents.fieldReader(me, w.nowMillis());
        List<Payloads.FieldInfo> catalogue = w.fieldCatalogue();
        String field = p.get("field");
        if (field == null) {
            JsonObject o = head(w);
            o.addProperty("fieldsPublic", pol.fieldsPublic());
            JsonArray out = new JsonArray();
            for (Payloads.FieldInfo f : catalogue) {
                if (out.size() >= Payloads.MAX_FIELDS) {
                    break;
                }
                JsonObject e = new JsonObject();
                e.addProperty("id", f.id());
                e.addProperty("name", w.translate(f.titleKey()));
                e.addProperty("unit", f.unitKey().isEmpty() ? "" : w.translate(f.unitKey()));
                e.addProperty("min", f.min());
                e.addProperty("max", f.max());
                e.addProperty("ramp", RAMP[Math.max(0, Math.min(RAMP.length - 1, f.ramp()))]);
                e.addProperty("measuredOnly", f.measuredOnly());
                out.add(e);
            }
            o.add("fields", out);
            return o;
        }
        String dim = dim(w, p);
        int[] b = bounds(p);
        boolean known = false;
        for (Payloads.FieldInfo f : catalogue) {
            known |= f.id().equals(field);
        }
        JsonObject o = head(w);
        if (!known || dim == null || b == null) {
            o.add("cells", new JsonArray());
            return needParams(o);
        }
        if (!mayQuery) {
            return limited(w);
        }
        FieldService.Raw raw = w.fieldQuery(me, field, dim, b[0], b[1], b[2], b[3]);
        o.addProperty("field", field);
        o.addProperty("dim", dim);
        if (raw == null) {
            // the provider is over its time budget: ask again later, as the in-game map does
            o.add("cells", new JsonArray());
            o.addProperty("retryMs", LinkTiles.RETRY_MS);
            return o;
        }
        JsonArray cells = new JsonArray();
        boolean truncated = false;
        if (!raw.failed()) {
            FieldCut.Cut cut = FieldCut.forViewer(w.state(), me, field, dim, raw.measuredOnly(), w.publicMap(),
                    pol.fieldsPublic(), raw.xs(), raw.zs(), raw.values(), Payloads.MAX_FIELD_CHUNKS,
                    raw.truncated());
            for (int i = 0; i < cut.chunks().length; i++) {
                JsonArray c = new JsonArray(3);
                c.add(Payloads.FieldData.chunkX(cut.chunks()[i]));
                c.add(Payloads.FieldData.chunkZ(cut.chunks()[i]));
                c.add(cut.values()[i]);
                cells.add(c);
            }
            truncated = cut.truncated();
        }
        o.addProperty("failed", raw.failed());
        o.add("cells", cells);
        o.addProperty("truncated", truncated);
        return o;
    }

    // --- ink --------------------------------------------------------------------------------------------------

    static String sheetId(int id) {
        return "s" + id;
    }

    /** {@code s<n>} → n, or -1. */
    static int sheetId(@Nullable String s) {
        if (s == null || s.length() < 2 || s.length() > 11 || s.charAt(0) != 's') {
            return -1;
        }
        try {
            int v = Integer.parseInt(s.substring(1));
            return v > 0 ? v : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static JsonObject sheetHead(InkSheet sh) {
        JsonObject e = new JsonObject();
        e.addProperty("name", sh.name());
        e.addProperty("dim", sh.dimension());
        e.addProperty("colour", colour(sh.colour()));
        e.addProperty("items", sh.items().size());
        return e;
    }

    private static JsonArray items(InkSheet sh) {
        JsonArray out = new JsonArray(sh.items().size());
        for (InkItem it : sh.items()) {
            JsonObject e = new JsonObject();
            e.addProperty("kind", it.kind().name());
            e.addProperty("colour", colour(it.colour()));
            e.addProperty("width", it.width());
            e.add("points", points(it.points()));
            if (it.kind() == InkItem.Kind.NOTE) {
                e.addProperty("text", it.text());
            }
            out.add(e);
        }
        return out;
    }

    /**
     * Map ink: the viewer's own sheets and the sheets shared with them, under the same opaque keys and sharer labels the
     * game client gets. No params: the index. {@code sheet=s<n>}: one own sheet with its items. {@code key=<key>}: one
     * sheet shared with the viewer, with its items.
     */
    static JsonObject ink(MapsLinkWorld w, UUID me, Map<String, String> p) {
        if (!w.policy().mapInk()) {
            return locked(w, "own", "shared");
        }
        JsonObject o = head(w);
        PlayerRecord rec = w.state().find(me).orElse(null);
        List<ConsentLedger.SharedSheet> shared = new ConsentLedger(w.state(), () -> 0L).inkSharedWith(me);
        String own = p.get("sheet");
        String key = p.get("key");
        if (own != null || key != null) {
            InkSheet found = null;
            String label = null;
            if (own != null) {
                int id = sheetId(own);
                found = id < 0 || rec == null ? null : rec.ink().sheet(id).orElse(null);
            } else if (key.length() <= 64) {
                for (int i = 0; i < shared.size() && i < Payloads.MAX_SHARED_SHEETS; i++) {
                    ConsentLedger.SharedSheet ss = shared.get(i);
                    if (w.inkKey(ss.sharer(), ss.sheet().id()).equals(key)) {
                        found = ss.sheet();
                        label = w.nameOf(ss.sharer());
                        break;
                    }
                }
            }
            if (found == null) {
                o.add("sheet", JsonNull.INSTANCE); // unknown, gone, or not shared with this viewer: all the same
                return o;
            }
            JsonObject e = sheetHead(found);
            if (own != null) {
                e.addProperty("id", sheetId(found.id()));
                e.addProperty("visible", found.visible());
            } else {
                e.addProperty("key", key);
                e.addProperty("label", label);
            }
            e.add("itemList", items(found));
            o.add("sheet", e);
            return o;
        }
        JsonArray ownArr = new JsonArray();
        if (rec != null) {
            for (InkSheet sh : rec.ink().sheets()) {
                JsonObject e = sheetHead(sh);
                e.addProperty("id", sheetId(sh.id()));
                e.addProperty("visible", sh.visible());
                ownArr.add(e);
            }
        }
        JsonArray sharedArr = new JsonArray();
        for (ConsentLedger.SharedSheet ss : shared) {
            if (sharedArr.size() >= Payloads.MAX_SHARED_SHEETS) {
                break;
            }
            JsonObject e = sheetHead(ss.sheet());
            e.addProperty("key", w.inkKey(ss.sharer(), ss.sheet().id()));
            e.addProperty("label", w.nameOf(ss.sharer()));
            sharedArr.add(e);
        }
        o.add("own", ownArr);
        o.add("shared", sharedArr);
        return o;
    }

    // --- history ----------------------------------------------------------------------------------------------

    /**
     * Time-lapse. {@code dim} alone: the snapshot days. {@code dim lod bx bz day want}: a page of one block as it
     * looked that day, masked to the viewer's fog of war today.
     */
    static JsonObject history(MapsLinkWorld w, UUID me, Map<String, String> p) {
        if (!w.policy().timelapse()) {
            return locked(w, "days");
        }
        JsonObject o = head(w);
        String dim = dim(w, p);
        LinkHistory h = w.history();
        if (dim == null) {
            o.add("days", new JsonArray());
            return needParams(o);
        }
        o.addProperty("dim", dim);
        if (!w.capture() || h == null) {
            o.add("days", new JsonArray()); // nothing is captured, so there is no past to show
            return o;
        }
        w.ensureTiles();
        long now = w.nowMillis();
        if (!p.containsKey("day")) {
            int[] days = h.dates(dim, now);
            if (days == null) {
                o.add("days", new JsonArray());
                o.addProperty("pending", true);
                o.addProperty("retryMs", LinkTiles.RETRY_MS);
                return o;
            }
            o.add("days", LinkHistory.json(days));
            return o;
        }
        int today = HistoryRules.epochDay(now);
        OptionalInt lod = MapsLinkSnapshots.intParam(p, "lod", 0, LinkTiles.MAX_LOD);
        OptionalInt bx = MapsLinkSnapshots.intParam(p, "bx", -1_000_000, 1_000_000);
        OptionalInt bz = MapsLinkSnapshots.intParam(p, "bz", -1_000_000, 1_000_000);
        OptionalInt day = MapsLinkSnapshots.intParam(p, "day", 0, today + 1);
        OptionalLong want = LinkTiles.parseMask(p.get("want"));
        if (lod.isEmpty() || bx.isEmpty() || bz.isEmpty() || day.isEmpty() || want.isEmpty()
                || !HistoryRules.acceptTiles(true, 2, lod.getAsInt(), day.getAsInt(), today)
                || !LinkTiles.blockInWorld(lod.getAsInt(), bx.getAsInt(), bz.getAsInt())) {
            return needParams(o);
        }
        Visibility v = Visibility.of(w.state(), me, dim, w.publicMap());
        JsonObject page = h.page(w.tiles(), me, dim, lod.getAsInt(), bx.getAsInt(), bz.getAsInt(), day.getAsInt(),
                today, want.getAsLong(), v, now);
        page.addProperty("v", MapsLinkSnapshots.V);
        page.addProperty("dim", dim);
        return page;
    }
}

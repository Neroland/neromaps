package za.co.neroland.neromaps.server.layers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import za.co.neroland.nerolandcore.map.MapArea;
import za.co.neroland.nerolandcore.map.MapBounds;
import za.co.neroland.nerolandcore.map.MapCard;
import za.co.neroland.nerolandcore.map.MapDimensionBadge;
import za.co.neroland.nerolandcore.map.MapEvents;
import za.co.neroland.nerolandcore.map.MapLabel;
import za.co.neroland.nerolandcore.map.MapLayerInfo;
import za.co.neroland.nerolandcore.map.MapLayerProvider;
import za.co.neroland.nerolandcore.map.MapLayerRegistry;
import za.co.neroland.nerolandcore.map.MapLine;
import za.co.neroland.nerolandcore.map.MapMarker;
import za.co.neroland.nerolandcore.map.MapQueryResult;
import za.co.neroland.nerolandcore.map.MapViewer;

import za.co.neroland.neromaps.network.MapNetwork;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.server.MapServer;

/**
 * NeroMaps as the consumer of Core's map API (and its consumer obligations). For each online viewer it
 * queries every registered provider through {@link MapLayerRegistry#query} (the guarded path) for that viewer, their
 * dimension and the bounds they look at, on a bounded schedule and when a {@link MapEvents} hint marks them dirty, and
 * sends that viewer only the changes since the last refresh.
 *
 * <ul>
 *   <li>Each query is timed ({@code elapsedNanos}); a provider over {@link #PROVIDER_BUDGET_NANOS} is skipped for the
 *       next {@link #SKIP_REFRESHES} refreshes (its earlier items are kept meanwhile).</li>
 *   <li>Total items per viewer per refresh are capped at {@link #MAX_ITEMS} across providers.</li>
 *   <li>Items a re-query no longer returns are removed from the viewer's client (membership removed, erasure).</li>
 *   <li>Events are coalesced per layer and dimension and only mark viewers dirty; an event, its bounds or its timing
 *       never reaches a client.</li>
 *   <li>A layer whose mod is absent does not exist: the catalogue lists registered layers only.</li>
 *   <li>Lines, height bands and card flags go only to a viewer whose client announced protocol 2
 *       ({@link Payloads.ClientHello}); an older client gets the protocol-1 delta without lines.</li>
 *   <li>A marker's {@link MapCard} stays here, beside the item last sent to that viewer: a card request is answered
 *       only for a marker this viewer was sent with a card ({@link #card}).</li>
 * </ul>
 */
public final class LayerService {

    public static final long PROVIDER_BUDGET_NANOS = 2_000_000L;
    public static final int SKIP_REFRESHES = 10;
    public static final int MAX_ITEMS = 1024;
    public static final int VIEWERS_PER_SECOND = 16;
    public static final int REFRESH_SECONDS = 5;
    public static final int MINIMAP_RADIUS = 512;

    private static final class Viewer {
        String dimension = "";
        /** The client's protocol: 1 until it sends {@link Payloads.ClientHello}. Memory only. */
        int protocol = 1;
        final Map<String, Payloads.LayerItem> sent = new HashMap<>();
        /** The card behind each marker last sent with the card flag, keyed like {@link #sent}. Never sent. */
        Map<String, MapCard> cards = new HashMap<>();
        List<Payloads.DimensionBadge> badges = List.of();
        MapBounds view;
        String viewDimension = "";
        boolean viewOpen;
        boolean dirty = true;
        boolean reset = true;
        int age;
    }

    private static final LinkedHashMap<UUID, Viewer> VIEWERS = new LinkedHashMap<>();
    private static final Map<String, Integer> SKIP = new HashMap<>();
    private static final ConcurrentLinkedQueue<MapEvents.LayerChanged> EVENTS = new ConcurrentLinkedQueue<>();
    private static final AtomicBoolean LISTENING = new AtomicBoolean();
    private static long queries;
    private static long queryNanos;
    private static long slowSkips;
    private static long itemsSent;
    private static long capped;

    private LayerService() {
    }

    /** Subscribes to Core's map events once (common init). The listener only queues the hint. */
    public static void init() {
        if (LISTENING.compareAndSet(false, true)) {
            MapEvents.onLayerChanged(e -> {
                if (EVENTS.size() < 4096) {
                    EVENTS.add(e);
                }
            });
        }
    }

    public static void reset() {
        VIEWERS.clear();
        SKIP.clear();
        EVENTS.clear();
    }

    // --- session hooks (server thread) ------------------------------------------------------------------------

    public static void joined(ServerPlayer p) {
        Viewer v = new Viewer();
        v.dimension = MapServer.dimension(p);
        VIEWERS.put(p.getUUID(), v);
        List<Payloads.LayerInfo> infos = new ArrayList<>();
        for (MapLayerInfo info : MapLayerRegistry.layers()) {
            String id = info.id().toString();
            infos.add(new Payloads.LayerInfo(id, info.titleKey(), info.icon().toString(), info.defaultVisible(),
                    info.defaultOnMinimap() && !LayerItems.MINIMAP_OFF_BY_DEFAULT.contains(id)));
        }
        MapNetwork.send(p, new Payloads.LayerCatalogue(infos));
    }

    public static void left(UUID id) {
        VIEWERS.remove(id);
    }

    /**
     * The client announced its protocol ({@link Payloads.ClientHello}). Its layer state starts again in the form it
     * understands; protocols above {@link Payloads.Hello#PROTOCOL} are treated as this server's own.
     */
    public static void clientHello(ServerPlayer p, int protocol) {
        Viewer v = VIEWERS.get(p.getUUID());
        if (v == null) {
            return;
        }
        v.protocol = Math.max(1, Math.min(Payloads.Hello.PROTOCOL, protocol));
        v.sent.clear();
        v.cards = new HashMap<>();
        v.reset = true;
        v.dirty = true;
    }

    /** The protocol this online viewer announced (1 when unknown or offline). */
    public static int protocol(UUID id) {
        Viewer v = VIEWERS.get(id);
        return v == null ? 1 : v.protocol;
    }

    /**
     * The card behind marker {@code markerId} of {@code layer} as last sent to this viewer with the card flag, or
     * null: a marker never sent, sent without a card, or since removed has none.
     */
    public static @org.jetbrains.annotations.Nullable MapCard card(UUID viewer, String layer, String markerId) {
        Viewer v = VIEWERS.get(viewer);
        return v == null ? null : CardService.find(v.cards, layer, markerId);
    }

    /** {@code true} while this provider is skipped for being over its time budget (shared by every query kind). */
    public static boolean skipping(String modId) {
        return SKIP.getOrDefault(modId, 0) > 0;
    }

    /** Accounts one guarded query's time against the provider's budget: over budget skips it for a while. */
    public static void timed(String modId, long elapsedNanos) {
        queries++;
        queryNanos += elapsedNanos;
        if (elapsedNanos > PROVIDER_BUDGET_NANOS) {
            SKIP.put(modId, SKIP_REFRESHES);
            slowSkips++;
        }
    }

    public static void dimensionChanged(ServerPlayer p) {
        Viewer v = VIEWERS.get(p.getUUID());
        if (v != null) {
            v.dimension = MapServer.dimension(p);
            v.sent.clear();
            v.cards = new HashMap<>();
            v.reset = true;
            v.dirty = true;
            v.viewOpen = false;
        }
    }

    /** A share involving this player changed: their entitlements may differ, so re-query soon. */
    public static void sharesChanged(UUID id) {
        Viewer v = VIEWERS.get(id);
        if (v != null) {
            v.dirty = true;
        }
    }

    /** The client's world map view (clamped to Core's span limit; only used while open and in their dimension). */
    public static void view(ServerPlayer p, Payloads.LayerView msg) {
        Viewer v = VIEWERS.get(p.getUUID());
        if (v == null) {
            return;
        }
        v.viewOpen = msg.open();
        v.viewDimension = msg.dimension();
        v.view = new MapBounds(msg.minX(), msg.minZ(), msg.maxX(), msg.maxZ()).clampSpan();
        v.dirty = true;
    }

    // --- schedule ---------------------------------------------------------------------------------------------

    public static void second(MinecraftServer s, List<ServerPlayer> players) {
        // coalesce events: each (layer, dimension, audience) marks viewers dirty once
        Set<String> seen = new HashSet<>();
        MapEvents.LayerChanged e;
        while ((e = EVENTS.poll()) != null) {
            String dim = e.dimension().identifier().toString();
            String k = e.layer() + "|" + dim + "|" + e.audience();
            if (!seen.add(k)) {
                continue;
            }
            if (e.audience() != null) {
                Viewer v = VIEWERS.get(e.audience());
                if (v != null && v.dimension.equals(dim)) {
                    v.dirty = true;
                }
            } else {
                for (Viewer v : VIEWERS.values()) {
                    if (v.dimension.equals(dim)) {
                        v.dirty = true;
                    }
                }
            }
        }
        if (MapLayerRegistry.providers().isEmpty()) {
            return;
        }
        SKIP.replaceAll((k, n) -> Math.max(0, n - 1));
        int budget = VIEWERS_PER_SECOND;
        for (ServerPlayer p : players) {
            Viewer v = VIEWERS.get(p.getUUID());
            if (v == null) {
                continue;
            }
            v.age++;
            if (budget > 0 && (v.dirty || v.age >= REFRESH_SECONDS)) {
                budget--;
                refresh(p, v);
            }
        }
    }

    private static void refresh(ServerPlayer p, Viewer v) {
        v.age = 0;
        v.dirty = false;
        ServerLevel level = p.level();
        ResourceKey<Level> dim = level.dimension();
        String dimId = dim.identifier().toString();
        MapBounds bounds = v.viewOpen && dimId.equals(v.viewDimension) && v.view != null ? v.view
                : MapBounds.around(p.getBlockX(), p.getBlockZ(), MINIMAP_RADIUS);
        MapViewer viewer = MapViewer.of(p);
        boolean v2 = v.protocol >= 2;
        boolean cards = v2 && MapServer.policy().markerCards();
        Map<String, Payloads.LayerItem> now = new LinkedHashMap<>();
        Map<String, MapCard> nowCards = new HashMap<>();
        Set<String> keep = new HashSet<>();
        int total = 0;
        for (MapLayerProvider provider : MapLayerRegistry.providers()) {
            String mod = provider.modId();
            if (SKIP.getOrDefault(mod, 0) > 0) {
                for (MapLayerInfo info : provider.layers()) {
                    keep.add(info.id().toString());
                }
                continue;
            }
            MapQueryResult r = MapLayerRegistry.query(mod, viewer, dim, bounds);
            timed(mod, r.elapsedNanos());
            if (r.failed()) {
                continue; // partial output was discarded; its items are removed below (privacy over continuity)
            }
            Map<String, net.minecraft.resources.Identifier> icons = new HashMap<>();
            for (MapLayerInfo info : provider.layers()) {
                icons.put(info.id().toString(), info.icon());
            }
            for (MapMarker m : r.markers()) {
                if (total >= MAX_ITEMS) {
                    capped++;
                    break;
                }
                Payloads.LayerItem item = LayerItems.of(m, icons.get(m.layer().toString()), cards);
                now.put(item.key(), item);
                if (item.card() && m.card() != null) {
                    nowCards.put(item.key(), m.card());
                }
                total++;
            }
            for (MapArea a : r.areas()) {
                if (total >= MAX_ITEMS) {
                    capped++;
                    break;
                }
                Payloads.LayerItem item = LayerItems.of(a);
                now.put(item.key(), item);
                total++;
            }
            if (!v2) {
                continue;
            }
            for (MapLine line : r.lines()) {
                if (total >= MAX_ITEMS) {
                    capped++;
                    break;
                }
                Payloads.LayerItem item = LayerItems.of(line);
                now.put(item.key(), item);
                total++;
            }
        }
        badges(p, viewer, v);
        boolean reset = v.reset;
        if (reset) {
            v.sent.clear();
        }
        LayerItems.Delta d = LayerItems.diff(v.sent, now, keep);
        Map<String, MapCard> nextCards = new HashMap<>(nowCards);
        for (Map.Entry<String, MapCard> e : v.cards.entrySet()) {
            Payloads.LayerItem kept = v.sent.get(e.getKey());
            if (!now.containsKey(e.getKey()) && kept != null && kept.card()) {
                nextCards.put(e.getKey(), e.getValue()); // a skipped provider's items stay as they were
            }
        }
        v.cards = nextCards;
        if (reset || !d.isEmpty()) {
            v.reset = false;
            itemsSent += d.upserts().size();
            Payloads.LayerDelta delta = new Payloads.LayerDelta(dimId, reset, d.upserts(), d.removed());
            MapNetwork.send(p, v2 ? Payloads.LayerDeltaV2.of(delta) : delta.legacy());
        }
    }

    /**
     * The lines {@code viewer} may see in {@code dimension} within {@code bounds} (clamped to Core's span), from every
     * provider through the guarded {@link MapLayerRegistry#query} as that viewer, timed against the same per-provider
     * budget and skipped while a provider is over it, at most {@code max}. The link module's {@code lines} section; the
     * in-game refresh reads the same query's lines for a protocol-2 viewer.
     */
    public static List<Payloads.LayerItem> lines(MapViewer viewer, ResourceKey<Level> dimension, MapBounds bounds,
            int max) {
        List<Payloads.LayerItem> out = new ArrayList<>();
        MapBounds clamped = bounds.clampSpan();
        for (MapLayerProvider provider : MapLayerRegistry.providers()) {
            String mod = provider.modId();
            if (SKIP.getOrDefault(mod, 0) > 0) {
                continue;
            }
            MapQueryResult r = MapLayerRegistry.query(mod, viewer, dimension, clamped);
            timed(mod, r.elapsedNanos());
            if (r.failed()) {
                continue; // partial output is discarded, as in game
            }
            for (MapLine line : r.lines()) {
                if (out.size() >= max) {
                    return out;
                }
                out.add(LayerItems.of(line));
            }
        }
        return out;
    }

    /** Dimension badges (no position) from every provider, guarded by the registry; sent only when they change. */
    private static void badges(ServerPlayer p, MapViewer viewer, Viewer v) {
        List<Payloads.DimensionBadge> out = new ArrayList<>();
        for (MapLayerProvider provider : MapLayerRegistry.providers()) {
            if (SKIP.getOrDefault(provider.modId(), 0) > 0) {
                continue;
            }
            for (MapDimensionBadge b : MapLayerRegistry.dimensionBadges(provider.modId(), viewer)) {
                MapLabel l = b.label();
                out.add(new Payloads.DimensionBadge(b.id().toString(), b.dimension().identifier().toString(),
                        b.icon().toString(), l == null ? "" : l.text(), l != null && l.literal()));
            }
        }
        if (!out.equals(v.badges)) {
            v.badges = out;
            MapNetwork.send(p, new Payloads.DimensionBadges(out));
        }
    }

    public static List<String> perfLines() {
        List<String> l = new ArrayList<>();
        l.add("layer viewers " + VIEWERS.size() + ", providers " + MapLayerRegistry.providers().size()
                + ", queries " + queries + (queries == 0 ? "" : String.format(" (%.1f us avg)",
                        queryNanos / 1000.0 / queries)) + ", slow skips " + slowSkips + ", items sent " + itemsSent
                + ", capped " + capped);
        return l;
    }
}

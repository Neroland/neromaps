package za.co.neroland.neromaps.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.client.hud.PerfOverlay;
import za.co.neroland.neromaps.compat.PlayerMessages;
import za.co.neroland.neromaps.network.ClientSink;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.perf.PerfCounters;
import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.store.DeathPoint;
import za.co.neroland.neromaps.store.ShareScope;
import za.co.neroland.neromaps.store.Waypoint;
import za.co.neroland.neromaps.tile.Tile;
import za.co.neroland.neromaps.tile.TileCodec;
import za.co.neroland.neromaps.tile.TileCorruptException;
import za.co.neroland.neromaps.tile.TileKey;

/**
 * Everything the client knows from the server, in memory only and cleared on disconnect: the hello (world id and
 * policy), the player's waypoints and shares, live positions under accepted grants, layer items, and shared terrain
 * tiles (never written to the client's disk cache). Also the temporary waypoints, which never leave the client.
 * Client thread only.
 */
public final class ClientState implements ClientSink {

    public static final ClientState INSTANCE = new ClientState();
    public static final int MAX_SHARED_TILES = 96;

    private boolean serverHasMod;
    private String worldId = "default";
    private PolicySnapshot policy = PolicySnapshot.CLIENT_ONLY;
    /** Fields, ranges, system chart, alerts and card answers (protocol 2); memory only, cleared on disconnect. */
    private final ClientExtras extras = new ClientExtras();
    /** Map ink: own and shared sheets and the selected tool; memory only, cleared on disconnect. */
    private final ClientInk ink = new ClientInk();
    /** Time-lapse: snapshot days and history tiles of the day shown; memory only, cleared on disconnect. */
    private final ClientHistory history = new ClientHistory();
    private List<Waypoint> own = List.of();
    private List<DeathPoint> deaths = List.of();
    /** The world spawn and this player's own respawn point (protocol 3); memory only, cleared on disconnect. */
    private Payloads.SpawnPoints spawnPoints = Payloads.SpawnPoints.NONE;
    private List<Payloads.SharedWaypoint> shared = List.of();
    private final List<Waypoint> temporary = new ArrayList<>();
    private int nextTemp = -1;
    private Payloads.@Nullable Shares shares;
    private List<Payloads.Position> positions = List.of();
    private final LinkedHashMap<String, Payloads.LayerInfo> catalogue = new LinkedHashMap<>();
    private String layerDimension = "";
    private final LinkedHashMap<String, Payloads.LayerItem> items = new LinkedHashMap<>();
    private List<Payloads.DimensionBadge> badges = List.of();
    private final LinkedHashMap<Long, Tile> sharedTiles = new LinkedHashMap<>(64, 0.75f, true);
    private final Map<Long, Long> sharedEtags = new HashMap<>();
    private String sharedTilesDim = "";
    private int version;
    private @Nullable Object connection;

    private ClientState() {
    }

    /** Installs this as the clientbound sink (client init). */
    public static void install() {
        ClientSink.Holder.install(INSTANCE);
    }

    // --- accessors ---------------------------------------------------------------------------------------------

    public boolean serverHasMod() {
        return serverHasMod;
    }

    public String worldId() {
        return worldId;
    }

    public PolicySnapshot policy() {
        return policy;
    }

    public boolean allows(PolicySnapshot.Feature f) {
        return policy.allows(f);
    }

    public ClientInk ink() {
        return ink;
    }

    public List<Waypoint> own() {
        return own;
    }

    public List<DeathPoint> deaths() {
        return deaths;
    }

    /** The world spawn and this player's own respawn point, as the server last sent them. */
    public Payloads.SpawnPoints spawnPoints() {
        return spawnPoints;
    }

    public List<Payloads.SharedWaypoint> shared() {
        return shared;
    }

    public List<Waypoint> temporary() {
        return Collections.unmodifiableList(temporary);
    }

    public Payloads.@Nullable Shares shares() {
        return shares;
    }

    public List<Payloads.Position> positions() {
        return positions;
    }

    public Map<String, Payloads.LayerInfo> catalogue() {
        return Collections.unmodifiableMap(catalogue);
    }

    /** One layer's catalogue entry, or null; no wrapper, so a per-frame caller allocates nothing. */
    public Payloads.@Nullable LayerInfo layerInfo(String id) {
        return catalogue.get(id);
    }

    public Map<String, Payloads.LayerItem> items(String dimension) {
        return dimension.equals(layerDimension) ? Collections.unmodifiableMap(items) : Map.of();
    }

    /** Dimension badges the player may see (no positions). */
    public List<Payloads.DimensionBadge> badges() {
        return badges;
    }

    /** Bumped on every change, so the minimap rebuilds its marker list only then. */
    public int version() {
        return version;
    }

    /** True when someone shares their explored map of {@code dimension} with this player. */
    public boolean hasSharedMap(String dimension) {
        Payloads.Shares s = shares;
        if (s == null) {
            return false;
        }
        for (Payloads.ShareLine l : s.incoming()) {
            if (l.scope().coversDimension(dimension)) {
                return true;
            }
        }
        return false;
    }

    public @Nullable Tile sharedTile(String dimension, int lod, int tx, int tz) {
        if (!dimension.equals(sharedTilesDim)) {
            return null;
        }
        return sharedTiles.get(TileKey.tile(lod, tx, tz));
    }

    public long sharedEtag(String dimension, int lod, int tx, int tz) {
        if (!dimension.equals(sharedTilesDim)) {
            return 0L;
        }
        Long e = sharedEtags.get(TileKey.tile(lod, tx, tz));
        return e == null ? 0L : e;
    }

    // --- temporary waypoints (client memory only, never sent) --------------------------------------------------

    public Waypoint addTemporary(Waypoint w) {
        Waypoint t = new Waypoint(nextTemp--, w.set(), w.name(), w.colour(), w.icon(), w.dimension(), w.x(), w.y(),
                w.z(), false, w.beam(), w.distanceLabel());
        temporary.add(t);
        version++;
        return t;
    }

    public void updateTemporary(Waypoint w) {
        for (int i = 0; i < temporary.size(); i++) {
            if (temporary.get(i).id() == w.id()) {
                temporary.set(i, w);
                version++;
            }
        }
    }

    public void removeTemporary(int id) {
        if (temporary.removeIf(w -> w.id() == id)) {
            version++;
        }
    }

    // --- lifecycle ---------------------------------------------------------------------------------------------

    /** Client tick: forgets everything when the connection changes (logout, server switch). */
    public void tick(Minecraft mc) {
        attach(mc);
        WallTiles.tick();
    }

    /**
     * Notices a new connection and forgets the old one's state. Runs on the client tick and before every server
     * message is applied: the server sends its hello and the waypoints the moment the player joins, and when those
     * were handled before the next tick saw the new connection, that tick wiped them (no waypoints until the next
     * sync, most often right after starting the game).
     */
    private void attach(Minecraft mc) {
        Object c = mc.getConnection();
        if (c != connection) {
            connection = c;
            clear();
        }
    }

    private void clear() {
        EXPORTS.clear();
        serverHasMod = false;
        worldId = "default";
        policy = PolicySnapshot.CLIENT_ONLY;
        own = List.of();
        deaths = List.of();
        spawnPoints = Payloads.SpawnPoints.NONE;
        shared = List.of();
        temporary.clear();
        shares = null;
        positions = List.of();
        catalogue.clear();
        items.clear();
        layerDimension = "";
        badges = List.of();
        sharedTiles.clear();
        sharedEtags.clear();
        WallTiles.clear();
        GlobeTextures.clear();
        extras.clear();
        ink.clear();
        history.clear();
        FloorPlanView.reset();
        version++;
    }

    // --- sink --------------------------------------------------------------------------------------------------

    @Override
    public void hello(Payloads.Hello p) {
        attach(Minecraft.getInstance());
        serverHasMod = true;
        String id = za.co.neroland.neromaps.cache.TileDiskCache.safe(p.worldId());
        boolean changed = !id.equals(worldId);
        worldId = id;
        policy = p.policy();
        extras.hello(p.protocol(), p.policy());
        history.hello(p.policy());
        version++;
        if (changed) {
            ClientMap.reopenStore();
        }
        if (p.protocol() >= 2) {
            // announce our protocol: the server then sends lines, cards, fields, ranges and alerts in the 1.0 form
            za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(
                    new Payloads.ClientHello(Payloads.Hello.PROTOCOL));
        }
    }

    @Override
    public void waypoints(Payloads.Waypoints p) {
        attach(Minecraft.getInstance());
        own = p.own();
        deaths = p.deaths();
        shared = p.shared();
        version++;
    }

    @Override
    public void spawnPoints(Payloads.SpawnPoints p) {
        attach(Minecraft.getInstance());
        spawnPoints = p;
        version++;
    }

    @Override
    public void shares(Payloads.Shares p) {
        attach(Minecraft.getInstance());
        boolean hadMap = shares != null && !shares.incoming().isEmpty();
        shares = p;
        if (hadMap && p.incoming().stream().noneMatch(l -> l.scope().kind() == ShareScope.Kind.EXPLORED_MAP)) {
            sharedTiles.clear(); // a revoked share: its terrain goes now
            sharedEtags.clear();
        }
        version++;
    }

    @Override
    public void positions(Payloads.Positions p) {
        attach(Minecraft.getInstance());
        positions = p.positions();
        version++;
    }

    @Override
    public void notice(Payloads.Notice p) {
        attach(Minecraft.getInstance());
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        Object[] args = new Object[p.args().size()];
        for (int i = 0; i < args.length; i++) {
            String a = p.args().get(i);
            args[i] = a.startsWith("neromaps.") ? Component.translatable(a) : Component.literal(a);
        }
        MutableComponent msg = Component.translatable(p.key(), args);
        if (p.requestId() != 0) {
            msg.append(" ").append(button("neromaps.share.button.accept", "/neromaps share accept " + p.requestId(),
                    ChatFormatting.GREEN));
            msg.append(" ").append(button("neromaps.share.button.decline", "/neromaps share decline " + p.requestId(),
                    ChatFormatting.RED));
        }
        PlayerMessages.chat(mc.player, msg);
    }

    /** The export the server sent last, waiting for the player's Save click. */
    public static final ExportInbox EXPORTS = new ExportInbox();

    /**
     * The server's export of this player's data. Nothing is written on arrival (a server may send one unasked, as
     * often as it likes): it is held in memory and saved to {@code <game>/neromaps/exports/} only when the player
     * clicks Save, see {@link #saveExport()}.
     */
    @Override
    public void export(Payloads.Export p) {
        attach(Minecraft.getInstance());
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !EXPORTS.hold(p.deflated())) {
            return;
        }
        PlayerMessages.chat(mc.player, Component.translatable("neromaps.export.arrived").append(" ")
                .append(button("neromaps.export.button.save", "/" + ClientCommands.ROOT + " export save",
                        ChatFormatting.GREEN)));
    }

    /** {@code /neromaps-client export save}: writes the held export, if any (one click, one file). */
    public static void saveExport() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        if (!EXPORTS.holding()) {
            PlayerMessages.chat(mc.player, Component.translatable("neromaps.export.none"));
            return;
        }
        String file = ExportInbox.PREFIX + java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".json";
        try {
            java.nio.file.Path dir = mc.gameDirectory.toPath().resolve("neromaps").resolve("exports");
            EXPORTS.save(dir, file);
            PlayerMessages.chat(mc.player, Component.translatable("neromaps.export.saved", "neromaps/exports/" + file));
        } catch (java.io.IOException | RuntimeException e) {
            PlayerMessages.chat(mc.player, Component.translatable("neromaps.export.failed"));
        }
    }

    private static MutableComponent button(String key, String command, ChatFormatting colour) {
        //? if >=1.21.5 {
        ClickEvent click = new ClickEvent.RunCommand(command);
        //?} else {
        /*ClickEvent click = new ClickEvent(ClickEvent.Action.RUN_COMMAND, command);
        *///?}
        return Component.literal("[").append(Component.translatable(key)).append("]")
                .setStyle(Style.EMPTY.withColor(colour).withClickEvent(click));
    }

    @Override
    public void layerCatalogue(Payloads.LayerCatalogue p) {
        attach(Minecraft.getInstance());
        catalogue.clear();
        for (Payloads.LayerInfo l : p.layers()) {
            catalogue.put(l.id(), l);
        }
        version++;
    }

    @Override
    public void layerDelta(Payloads.LayerDelta p) {
        attach(Minecraft.getInstance());
        if (p.reset() || !p.dimension().equals(layerDimension)) {
            items.clear();
            layerDimension = p.dimension();
        }
        for (String k : p.removed()) {
            items.remove(k);
        }
        for (Payloads.LayerItem i : p.upserts()) {
            if (items.size() < Payloads.MAX_LAYER_ITEMS || items.containsKey(i.key())) {
                items.put(i.key(), i);
            }
        }
        version++;
    }

    @Override
    public void fieldCatalogue(Payloads.FieldCatalogue p) {
        attach(Minecraft.getInstance());
        extras.fieldCatalogue(p);
    }

    @Override
    public void fieldData(Payloads.FieldData p) {
        attach(Minecraft.getInstance());
        extras.fieldData(p);
    }

    @Override
    public void ranges(Payloads.Ranges p) {
        attach(Minecraft.getInstance());
        extras.ranges(p);
    }

    @Override
    public void systemChart(Payloads.SystemChart p) {
        attach(Minecraft.getInstance());
        extras.systemChart(p);
    }

    @Override
    public void locatedAlert(Payloads.LocatedAlert p) {
        attach(Minecraft.getInstance());
        extras.locatedAlert(p, System.currentTimeMillis());
    }

    @Override
    public void cardAnswer(Payloads.CardAnswer p) {
        attach(Minecraft.getInstance());
        extras.cardAnswer(p);
    }

    @Override
    public void cardResult(Payloads.CardResult p) {
        attach(Minecraft.getInstance());
        extras.cardResult(p);
    }

    @Override
    public void pinged(Payloads.Pinged p) {
        attach(Minecraft.getInstance());
        extras.pinged(p, System.currentTimeMillis());
    }

    /** Time-lapse: the snapshot days and the history tiles of the day the world map shows. */
    public ClientHistory history() {
        return history;
    }

    @Override
    public void historyDates(Payloads.HistoryDates p) {
        attach(Minecraft.getInstance());
        history.dates(p);
    }

    @Override
    public void historyTile(Payloads.HistoryTile p) {
        attach(Minecraft.getInstance());
        history.accept(p);
    }

    /** The protocol-2 extras (fields, ranges, system chart, alerts, card answers) this server sent. */
    public ClientExtras extras() {
        return extras;
    }

    /** The lines of the current layer dimension (items of shape {@link Payloads.LayerItem#LINE}). */
    public List<Payloads.LayerItem> lines() {
        List<Payloads.LayerItem> out = new ArrayList<>();
        for (Payloads.LayerItem i : items.values()) {
            if (i.shape() == Payloads.LayerItem.LINE) {
                out.add(i);
            }
        }
        return out;
    }

    @Override
    public void dimensionBadges(Payloads.DimensionBadges p) {
        attach(Minecraft.getInstance());
        badges = p.badges();
        version++;
    }

    @Override
    public void signpostOpen(Payloads.SignpostOpen p) {
        attach(Minecraft.getInstance());
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            ClientMap.setScreen(mc, new za.co.neroland.neromaps.client.screen.SignpostEditScreen(p));
        }
    }

    @Override
    public void inkIndex(Payloads.InkIndex p) {
        attach(Minecraft.getInstance());
        ink.index(p);
    }

    @Override
    public void inkSheet(Payloads.InkSheetData p) {
        attach(Minecraft.getInstance());
        ink.sheet(p);
    }

    @Override
    public void inkPrintOpen(Payloads.InkPrintOpen p) {
        attach(Minecraft.getInstance());
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            ClientMap.setScreen(mc, new za.co.neroland.neromaps.client.screen.InkPrintScreen(p));
        }
    }

    @Override
    public void wallTile(Payloads.WallTileData p) {
        attach(Minecraft.getInstance());
        WallTiles.acceptWall(p); // that wall's own copy only: never the shared tiles or the world map's cache
    }

    @Override
    public void openWorldMap(String dimension) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && za.co.neroland.neromaps.client.screen.WorldMapScreen.canShow(
                za.co.neroland.neromaps.client.screen.WorldMapScreen.mappedDimensions(), dimension)) {
            ClientMap.setScreen(mc, new za.co.neroland.neromaps.client.screen.WorldMapScreen(dimension));
        }
    }

    @Override
    public void tile(Payloads.TileData p) {
        attach(Minecraft.getInstance());
        WallTiles.accept(p);
        if (!p.dimension().equals(sharedTilesDim)) {
            sharedTiles.clear();
            sharedEtags.clear();
            sharedTilesDim = p.dimension();
        }
        long key = TileKey.tile(p.lod(), p.tx(), p.tz());
        if (p.data().length == 0) {
            return; // unchanged
        }
        try {
            Tile t = TileCodec.decode(p.data());
            sharedTiles.put(key, t);
            sharedEtags.put(key, p.etag());
            while (sharedTiles.size() > MAX_SHARED_TILES) {
                Long eldest = sharedTiles.keySet().iterator().next();
                sharedTiles.remove(eldest);
                sharedEtags.remove(eldest);
            }
        } catch (TileCorruptException e) {
            // a malformed tile is dropped; nothing else happens
        }
    }

    @Override
    public void perf(Payloads.Perf p) {
        attach(Minecraft.getInstance());
        Minecraft mc = Minecraft.getInstance();
        PerfOverlay.serverLines = List.copyOf(p.serverLines());
        switch (p.op()) {
            case Payloads.Perf.TOGGLE -> {
                PerfOverlay.enabled = !PerfOverlay.enabled;
                if (mc.player != null) {
                    PlayerMessages.chat(mc.player, Component.translatable(PerfOverlay.enabled
                            ? "gui.neromaps.perf.on" : "gui.neromaps.perf.off"));
                }
            }
            case Payloads.Perf.RESET -> {
                PerfCounters.reset();
                if (mc.player != null) {
                    PlayerMessages.chat(mc.player, Component.translatable("gui.neromaps.perf.reset"));
                }
            }
            default -> {
                if (mc.player != null) {
                    for (String line : PerfOverlay.lines()) {
                        PlayerMessages.chat(mc.player, Component.literal(line));
                    }
                    for (String line : p.serverLines()) {
                        PlayerMessages.chat(mc.player, Component.literal("[server] " + line));
                    }
                }
            }
        }
    }

    // --- line list for both maps (rebuilt on change, read every frame without allocating) ----------------------

    /** Most lines kept for drawing (the per-frame caps then limit what is drawn). */
    public static final int MAX_LINES = 1024;
    /** The lines of {@link #lineDimension}, in arrival order; only the first {@link #lineCount} are valid. */
    public final Payloads.LayerItem[] lineItems = new Payloads.LayerItem[MAX_LINES];
    /** Each line's fallback colour (a stable palette colour from its layer id), parallel to {@link #lineItems}. */
    public final int[] lineLayerColour = new int[MAX_LINES];
    public int lineCount;
    private int lineVersion = -1;
    private String lineDimension = "";

    /**
     * Rebuilds the drawable line list for {@code dimension} if anything changed. Layer visibility is not applied here
     * (each surface checks its own toggle per line), so one list serves the world map and the minimap.
     */
    public void refreshLines(String dimension) {
        if (lineVersion == version && dimension.equals(lineDimension)) {
            return;
        }
        lineVersion = version;
        lineDimension = dimension;
        int n = 0;
        if (dimension.equals(layerDimension)) {
            for (Payloads.LayerItem i : items.values()) {
                if (n >= MAX_LINES) {
                    break;
                }
                if (i.shape() == Payloads.LayerItem.LINE && i.coords().length >= 4) {
                    lineItems[n] = i;
                    lineLayerColour[n] = layerColour(i.layer());
                    n++;
                }
            }
        }
        for (int k = n; k < lineCount; k++) {
            lineItems[k] = null; // let removed lines go
        }
        lineCount = n;
    }

    /**
     * Core layers carry no colour of their own, so a line without one is drawn in a stable colour picked from the
     * marker palette by its layer id: every line of a layer shares it.
     */
    public static int layerColour(String layer) {
        int[] p = za.co.neroland.neromaps.colour.MapPalette.MARKERS;
        return p[Math.floorMod(layer.hashCode(), p.length)];
    }

    // --- marker list for the minimap (rebuilt on change, read every frame without allocating) -----------------

    public static final int MARKERS = 256;
    public final double[] markerX = new double[MARKERS];
    public final double[] markerZ = new double[MARKERS];
    public final int[] markerColour = new int[MARKERS];
    public int markerCount;
    private int markerVersion = -1;
    private String markerDim = "";
    private int markerSettings = -1;

    /** Rebuilds the minimap markers for {@code dimension} if anything changed. */
    public void refreshMarkers(String dimension, za.co.neroland.neromaps.settings.MinimapSettings s) {
        if (markerVersion == version && dimension.equals(markerDim) && markerSettings == s.version) {
            return;
        }
        markerVersion = version;
        markerDim = dimension;
        markerSettings = s.version;
        int n = 0;
        if (s.waypointsOnMinimap) {
            for (Waypoint w : own) {
                n = add(n, w, dimension, 0xFF000000 | w.colour());
            }
            for (Waypoint w : temporary) {
                n = add(n, w, dimension, 0xFF000000 | w.colour());
            }
            for (Payloads.SharedWaypoint sw : shared) {
                n = add(n, sw.waypoint(), dimension, 0xFF000000 | sw.waypoint().colour());
            }
        }
        if (s.deathPointsShown) {
            for (DeathPoint d : deaths) {
                if (d.dimension().equals(dimension) && n < MARKERS) {
                    markerX[n] = d.x() + 0.5;
                    markerZ[n] = d.z() + 0.5;
                    markerColour[n++] = 0xFFD55E00;
                }
            }
        }
        if (s.spawnPointsShown) {
            n = add(n, spawnPoints.worldSpawn(), dimension, 0xFFF0E442);
            n = add(n, spawnPoints.respawn(), dimension, 0xFF56B4E9);
        }
        for (Payloads.Position p : positions) {
            if (p.known() && p.dimension().equals(dimension) && n < MARKERS) {
                markerX[n] = p.x() + 0.5;
                markerZ[n] = p.z() + 0.5;
                markerColour[n++] = 0xFF56B4E9;
            }
        }
        if (dimension.equals(layerDimension)) {
            for (Payloads.LayerItem i : items.values()) {
                if (n >= MARKERS) {
                    break;
                }
                Payloads.LayerInfo info = catalogue.get(i.layer());
                if (i.shape() != 0 || info == null || !s.layerOnMinimap(i.layer(), info.defaultOnMinimap())) {
                    continue;
                }
                markerX[n] = i.x() + 0.5;
                markerZ[n] = i.z() + 0.5;
                markerColour[n++] = i.argb() == 0 ? 0xFFF2F5F8 : 0xFF000000 | i.argb();
            }
        }
        for (int k = 0; k < n; k++) {
            markerColour[k] = za.co.neroland.neromaps.colour.MapPalette.marker(markerColour[k], s.markerPalette);
        }
        markerCount = n;
    }

    private int add(int n, Payloads.SpawnMark m, String dimension, int argb) {
        if (n < MARKERS && m.known() && m.dimension().equals(dimension)) {
            markerX[n] = m.x() + 0.5;
            markerZ[n] = m.z() + 0.5;
            markerColour[n] = argb;
            return n + 1;
        }
        return n;
    }

    private int add(int n, Waypoint w, String dimension, int argb) {
        if (n < MARKERS && w.dimension().equals(dimension)) {
            markerX[n] = w.x() + 0.5;
            markerZ[n] = w.z() + 0.5;
            markerColour[n] = argb;
            return n + 1;
        }
        return n;
    }
}

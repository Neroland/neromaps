package za.co.neroland.neromaps.client.screen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
//? if >=26.4 {
import net.minecraft.client.gui.GuiPipeline;
//?} else {
/*import net.minecraft.client.renderer.RenderPipelines;
*///?}
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.client.ClientMap;
import za.co.neroland.neromaps.client.ClientState;
import za.co.neroland.neromaps.client.ColourTables;
import za.co.neroland.neromaps.client.MapKeys;
import za.co.neroland.neromaps.client.texture.MapTexture;
import za.co.neroland.neromaps.client.texture.WorldMapTextures;
import za.co.neroland.neromaps.colour.MapPalette;
import za.co.neroland.neromaps.colour.RasterOptions;
import za.co.neroland.neromaps.engine.ControlStyle;
import za.co.neroland.neromaps.engine.MapStore;
import za.co.neroland.neromaps.perf.PerfCounters;
import za.co.neroland.neromaps.settings.MinimapSettings;
import za.co.neroland.neromaps.tile.Tile;
import za.co.neroland.neromaps.tile.TileKey;
import za.co.neroland.neromaps.tile.TileLod;

/**
 * The full-screen world map: pan (drag), zoom (wheel, about the cursor), dimension switcher over every dimension
 * this client has mapped on this server, follow-me, and a distance measure (click two points). Far zoom draws
 * level-of-detail tiles built on the I/O worker. Side panels list layers, waypoints and map ink; with an ink tool
 * selected the left button draws on the selected own sheet and the right or middle button pans. Layer lines are drawn
 * with their flow state (moving dashes, dimmed, stalled amber) and name themselves on hover; the Lifeline draws the
 * player's travel ring, their safe points and a small legend. Shows only terrain this client captured itself. Client
 * only.
 */
public final class WorldMapScreen extends Screen {

    /** GUI pixels per block at each zoom step. */
    private static final float[] ZOOMS = {1f / 16, 1f / 8, 1f / 4, 1f / 2, 1f, 2f, 4f, 8f};
    private static final Identifier PRISM = Identifier.fromNamespaceAndPath("neromaps", "textures/gui/map_player_prism.png");

    private final RasterOptions raster = new RasterOptions();
    private @Nullable WorldMapTextures textures;
    private int zoom = 4;
    private double camX;
    private double camZ;
    private boolean follow = true;
    private boolean measuring;
    private double measureAx = Double.NaN;
    private double measureAz;
    private double measureBx = Double.NaN;
    private double measureBz;
    private final List<String> dimensions = new ArrayList<>();
    private int dimension;
    private @Nullable MapStore foreign;
    private @Nullable Button dimButton;
    private @Nullable Button followButton;
    private @Nullable Button measureButton;
    private boolean dragging;
    /** Located alerts and pings drawn on the map (memory only). */
    private final WorldMapAlerts alertMarks = new WorldMapAlerts();
    /** The open marker card, if any. */
    private final CardPopup card = new CardPopup();
    private int lastExtrasVersion = -1;

    public WorldMapScreen() {
        super(Component.translatable("gui.neromaps.worldmap.title"));
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) {
            camX = p.getX();
            camZ = p.getZ();
        }
        zoom = Math.max(0, Math.min(ZOOMS.length - 1, zoomIndex(ClientMap.SETTINGS.zoom)));
    }

    /** Opens the world map on dimension {@code dimensionId} (the Star Chart's way back), centred on its origin. */
    public WorldMapScreen(String dimensionId) {
        this();
        pendingDimension = dimensionId;
    }

    /** A dimension to switch to once the screen is up (the Star Chart's way back), or null. */
    private @Nullable String pendingDimension;

    private static int zoomIndex(float z) {
        for (int i = 0; i < ZOOMS.length; i++) {
            if (ZOOMS[i] >= z) {
                return i;
            }
        }
        return ZOOMS.length - 1;
    }

    @Override
    protected void init() {
        MapStore live = ClientMap.store();
        if (live != null) {
            live.flush(); // LOD builds read the cache; queue the saves ahead of them
        }
        int budgetTextures = (int) (ClientMap.SETTINGS.textureBudgetMb * 1048576L / (Tile.SIZE * Tile.SIZE * 8L)) - 8;
        if (textures == null) {
            textures = new WorldMapTextures(budgetTextures);
        }
        listDimensions();
        controls.clear();
        panelHints.clear();
        clearButton = null;
        deleteButton = null;
        // The top bar: the panel tabs keep the right edge (as wide as the side panel, so they read as its tab strip),
        // and the left group takes the width its labels need and wraps onto further rows when the window is narrow in
        // GUI pixels (a high GUI scale, a small window, a long translation), so no two buttons ever share space.
        Component layersLabel = Component.translatable("gui.neromaps.worldmap.layers");
        Component waypointsLabel = Component.translatable("gui.neromaps.worldmap.waypoints.header");
        Component inkLabel = Component.translatable("gui.neromaps.worldmap.ink");
        Component settingsLabel = Component.translatable("gui.neromaps.worldmap.settings");
        Component alertsLabel = Component.translatable("gui.neromaps.worldmap.alerts");
        boolean alertsButton = alertsOffered();
        if (!alertsButton && panel == Panel.ALERTS) {
            panel = Panel.NONE;
        }
        int tabsBottom = tabs(layersLabel, waypointsLabel, inkLabel, alertsButton ? alertsLabel : null);
        flowX = 4;
        flowY = 4;
        flowLimit = panelX() - 4 - 4;
        int dimW = 90;
        for (int i = 0; i < Math.max(1, dimensions.size()); i++) {
            dimW = Math.max(dimW, font.width(dimLabel(i)) + 12);
        }
        dimW = Math.min(dimW, 150);
        int followW = Math.max(font.width(Component.translatable("gui.neromaps.worldmap.follow.on")),
                font.width(Component.translatable("gui.neromaps.worldmap.follow.off"))) + 12;
        int measureW = Math.max(font.width(Component.translatable("gui.neromaps.worldmap.measure.on")),
                font.width(Component.translatable("gui.neromaps.worldmap.measure.off"))) + 12;
        int settingsW = font.width(settingsLabel) + 12;
        int w = flow(dimW);
        dimButton = button(Button.builder(dimLabel(), b -> cycleDimension())
                .bounds(flowX - w - 4, flowY, w, 20).build());
        w = flow(followW);
        followButton = controls.live(button(Button.builder(followLabel(), b -> {
            follow = !follow;
            b.setMessage(followLabel());
        }).bounds(flowX - w - 4, flowY, w, 20).build()), () -> follow ? ControlStyle.Kind.ON : ControlStyle.Kind.OFF);
        w = flow(measureW);
        measureButton = controls.live(button(Button.builder(measureLabel(), b -> {
            measuring = !measuring;
            measureAx = Double.NaN;
            measureBx = Double.NaN;
            b.setMessage(measureLabel());
        }).bounds(flowX - w - 4, flowY, w, 20).build()),
                () -> measuring ? ControlStyle.Kind.ON : ControlStyle.Kind.OFF);
        w = flow(settingsW);
        controls.hint(button(Button.builder(settingsLabel, b ->
                ClientMap.setScreen(Minecraft.getInstance(),
                        new za.co.neroland.neromaps.client.screen.MapSettingsScreen(this)))
                .bounds(flowX - w - 4, flowY, w, 20).build()),
                Component.translatable("gui.neromaps.worldmap.settings.tooltip"));
        StarChartScreen.request(StarChartScreen.REFRESH_MILLIS); // learns whether this server has a chart at all
        boolean chartLocked = StarChartScreen.locked();
        chartShown = StarChartScreen.offered() || chartLocked;
        if (chartShown) {
            Component chartLabel = Component.translatable("gui.neromaps.worldmap.star_chart");
            w = flow(font.width(chartLabel) + 12);
            Button chart = controls.hint(button(Button.builder(chartLabel, b -> openStarChart())
                    .bounds(flowX - w - 4, flowY, w, 20).build()), Component.translatable(chartLocked
                            ? za.co.neroland.neromaps.policy.PolicySnapshot.Feature.SYSTEM_CHART.lockKey()
                            : "gui.neromaps.worldmap.star_chart.tooltip"));
            chart.active = !chartLocked;
        }
        // the title plate takes what is left of the last toolbar row (trimmed or dropped at draw time)
        titleX = flowX;
        titleY = flowY + (20 - za.co.neroland.neromaps.client.NeroChrome.TITLE_H) / 2;
        titleLimit = flowLimit;
        // the dark top bar holds every toolbar row and the tab rows; the map starts under it
        topH = Math.max(flowY + 24, tabsBottom + 4);
        badgeY = topH + 6;
        // the side panel's plate hangs straight off the tab strip; its content starts just inside
        panelPlateTop = tabsBottom;
        panelTop = tabsBottom + 6;
        if (panel == Panel.ALERTS) {
            panelRows = alertRows();
        } else if (panel == Panel.LAYERS) {
            panelRows = layerRows();
        } else if (panel == Panel.WAYPOINTS) {
            panelRows = waypointRows();
        } else if (panel == Panel.INK) {
            panelRows = inkRows();
        } else {
            panelRows = 0;
        }
        timeSlider();
        if (card.isOpen()) {
            card.layout(topH, mapRight(), height - 16);
            card.buttons(b -> button(b), font);
        }
    }

    // --- time-lapse --------------------------------------------------------------------------------------------

    /** Closest zoom step while a past day is shown: the history path serves LOD 0 to 2, at most one screen of tiles. */
    private static final int HISTORY_MIN_ZOOM = 2;
    private static final int HISTORY_MAX_LOD = 2;
    private @Nullable WorldMapTextures historyTextures;
    private boolean datesAsked;
    private int lastHistoryVersion;
    private long lastHistoryRequest;

    /** True when this server offers time-lapse for the map being viewed (its own current dimension only). */
    private boolean historyAllowed() {
        ClientState st = ClientState.INSTANCE;
        return dimension == 0 && st.serverHasMod() && st.extras().serverProtocol() >= 2
                && st.allows(za.co.neroland.neromaps.policy.PolicySnapshot.Feature.TIMELAPSE);
    }

    /** True while a past day is being shown. */
    private boolean showingPast() {
        return historyAllowed() && ClientState.INSTANCE.history().showing(ClientMap.dimensionId());
    }

    /**
     * Asks for the snapshot days once per screen, and adds the time slider when the server reported any; until then
     * (or with none recorded yet) a plain note sits where the slider would be.
     */
    private void timeSlider() {
        lastHistoryVersion = ClientState.INSTANCE.history().version(); // the slider below matches this version
        if (!historyAllowed()) {
            return;
        }
        za.co.neroland.neromaps.client.ClientHistory h = ClientState.INSTANCE.history();
        if (!datesAsked) {
            datesAsked = true;
            za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(
                    new za.co.neroland.neromaps.network.Payloads.HistoryDatesRequest(ClientMap.dimensionId()));
        }
        int[] days = h.dates(ClientMap.dimensionId());
        // the slider sits above the cursor readout, left of an open side panel, never over the toolbar
        int right = panel != Panel.NONE ? panelX() - 8 : width - 4;
        int w = Math.max(80, Math.min(260, right - 8));
        int x = Math.max(4, 4 + (right - 4 - w) / 2);
        int y = height - 44; // above the cursor readout's plate
        if (days == null || days.length == 0) {
            // nothing to slide through yet: a read-out, not a control, drawn as plain text where the slider goes
            Component note = Component.translatable("gui.neromaps.timelapse.none_yet");
            int nw = Math.min(right - 8, font.width(note) + 12);
            Button none = addWidget(Button.builder(note, b -> { })
                    .bounds(Math.max(4, 4 + (right - 4 - nw) / 2), y, nw, 20).build());
            none.active = false;
            controls.plain(none);
            return;
        }
        int steps = days.length; // positions 0 .. steps - 1 are the days, steps is "Now"
        int selected = steps;
        if (h.day() != za.co.neroland.neromaps.client.ClientHistory.LIVE) {
            int at = java.util.Arrays.binarySearch(days, h.day());
            selected = at < 0 ? steps : at;
        }
        net.minecraft.client.gui.components.AbstractSliderButton b =
                new net.minecraft.client.gui.components.AbstractSliderButton(x, y, w, 20, Component.empty(),
                        (double) selected / steps) {
                    {
                        updateMessage();
                    }

                    private int index() {
                        return (int) Math.round(value * steps);
                    }

                    @Override
                    protected void updateMessage() {
                        setMessage(historyLabel(days, index()));
                    }

                    @Override
                    protected void applyValue() {
                        selectHistory(days, index());
                    }
                };
        controls.hint(controls.field(addRenderableWidget(b)),
                Component.translatable("gui.neromaps.timelapse.tooltip"));
    }

    private static Component historyLabel(int[] days, int index) {
        if (index < 0 || index >= days.length) {
            return Component.translatable("gui.neromaps.timelapse.now");
        }
        return Component.translatable("gui.neromaps.timelapse.date", isoDate(days[index]));
    }

    /** An epoch day as {@code yyyy-MM-dd}. */
    private static String isoDate(int epochDay) {
        return java.time.LocalDate.ofEpochDay(epochDay).toString();
    }

    private void selectHistory(int[] days, int index) {
        za.co.neroland.neromaps.client.ClientHistory h = ClientState.INSTANCE.history();
        int day = index < 0 || index >= days.length ? za.co.neroland.neromaps.client.ClientHistory.LIVE : days[index];
        h.view(ClientMap.dimensionId(), day);
        if (day == za.co.neroland.neromaps.client.ClientHistory.LIVE) {
            closeHistoryTextures(); // back to now: the history textures are freed
        } else if (zoom < HISTORY_MIN_ZOOM) {
            zoom = HISTORY_MIN_ZOOM; // about the view's centre
        }
        lastHistoryRequest = 0;
    }

    private void closeHistoryTextures() {
        WorldMapTextures t = historyTextures;
        if (t != null) {
            t.close();
        }
        historyTextures = null;
    }

    /** Asks for the visible history tiles not held yet, once a second, at most one request's worth. */
    private void historyTraffic(double left, double top, float ppb, int lod, String dim) {
        za.co.neroland.neromaps.client.ClientHistory h = ClientState.INSTANCE.history();
        long now = System.currentTimeMillis();
        if (lod > HISTORY_MAX_LOD || now - lastHistoryRequest < 1000) {
            return;
        }
        int span = Tile.SIZE << lod;
        int tx0 = (int) Math.floor(left / span);
        int tz0 = (int) Math.floor(top / span);
        int tx1 = (int) Math.floor((left + width / ppb) / span);
        int tz1 = (int) Math.floor((top + height / ppb) / span);
        long[] keys = new long[za.co.neroland.neromaps.network.Payloads.MAX_TILE_REQUEST];
        long[] etags = new long[keys.length];
        int n = 0;
        for (int tz = tz0; tz <= tz1 && n < keys.length; tz++) {
            for (int tx = tx0; tx <= tx1 && n < keys.length; tx++) {
                long key = TileKey.tile(lod, tx, tz);
                if (h.shouldAsk(key, now)) {
                    keys[n] = key;
                    etags[n++] = h.etag(lod, tx, tz);
                }
            }
        }
        if (n > 0) {
            lastHistoryRequest = now;
            za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(
                    new za.co.neroland.neromaps.network.Payloads.HistoryTileRequest(dim, lod, h.day(),
                            java.util.Arrays.copyOf(keys, n), java.util.Arrays.copyOf(etags, n)));
        }
    }

    /** The "Viewing <date>" banner above the slider while a past day is shown. */
    private void drawHistoryBanner(GuiGraphicsExtractor g) {
        if (!showingPast()) {
            return;
        }
        String text = Component.translatable("gui.neromaps.timelapse.viewing",
                isoDate(ClientState.INSTANCE.history().day())).getString();
        int right = panel != Panel.NONE ? panelX() - 8 : width - 4;
        int tw = font.width(text);
        int x = Math.max(4, 4 + (right - 4 - tw) / 2);
        int y = height - 58;
        g.fill(x - 4, y - 2, x + tw + 4, y + 10, (MapPalette.PANEL & 0xFFFFFF) | 0xE0000000);
        g.text(font, text, x, y, MapPalette.MAP_ACCENT_BRIGHT);
    }

    // --- toolbar flow ------------------------------------------------------------------------------------------

    private int flowX;
    private int flowY;
    private int flowLimit;
    /** Top of the side panel's content, just inside its plate. */
    private int panelTop = 30;
    /** Top of the side panel's plate: the bottom of the tab strip. */
    private int panelPlateTop = 24;
    /** Height of the dark top bar (toolbar and tab rows); the map area starts below it. */
    private int topH = 28;
    /** Row of the dimension badges, just inside the map area. */
    private int badgeY = 34;
    /** Where the title plate may go in the top bar: its left edge, its top, and the right edge it must stay left of. */
    private int titleX = 4;
    private int titleY = 7;
    private int titleLimit;
    /** Gap between two tabs of the strip. */
    private static final int TAB_GAP = 2;
    /** Each tab button with the panel it opens (drawn lit when that panel is open). */
    private final List<Button> tabButtons = new ArrayList<>();
    private final List<Panel> tabPanels = new ArrayList<>();
    /** Every toolbar, tab and panel button of this layout, drawn in the Neroland look (one system for all screens). */
    private final za.co.neroland.neromaps.client.NeroChrome.Controls controls =
            new za.co.neroland.neromaps.client.NeroChrome.Controls();

    /** A hint for a rectangle of the side panel, shown inside the panel while the pointer is over it. */
    private record PanelHint(int x, int y, int w, int h, Component text) {
    }

    private final List<PanelHint> panelHints = new ArrayList<>();

    /** Shows {@code text} inside the side panel while the pointer is over {@code w} (in place of a vanilla tooltip). */
    private void hint(net.minecraft.client.gui.components.AbstractWidget w, Component text) {
        panelHints.add(new PanelHint(w.getX(), w.getY(), w.getWidth(), w.getHeight(), text));
    }

    /** Adds a button the screen handles but does not draw, registered with {@link #controls} (which draws it). */
    private <T extends net.minecraft.client.gui.components.AbstractWidget> T button(T w) {
        return controls.add(addWidget(w));
    }

    /** Marks {@code w} as a toggle or choice that is on (or off) on this layout, and returns it. */
    private <T extends net.minecraft.client.gui.components.AbstractWidget> T toggled(T w, boolean on) {
        return controls.toggle(w, on);
    }


    /**
     * Lays out the panel tabs as one strip across the side panel's outer width at the top right (two rows when the
     * labels do not fit one), and returns the strip's bottom edge.
     */
    private int tabs(Component layers, Component waypoints, Component ink, @Nullable Component alerts) {
        tabButtons.clear();
        tabPanels.clear();
        List<Component> labels = new ArrayList<>(List.of(layers, waypoints, ink));
        List<Panel> panels = new ArrayList<>(List.of(Panel.LAYERS, Panel.WAYPOINTS, Panel.INK));
        if (alerts != null) {
            labels.add(alerts);
            panels.add(Panel.ALERTS);
        }
        int x0 = panelPlateX();
        int total = panelPlateRight() - x0;
        int n = labels.size();
        int need = TAB_GAP * (n - 1);
        for (Component c : labels) {
            need += font.width(c) + 10;
        }
        int perRow = need <= total ? n : (n + 1) / 2;
        int y = 4;
        for (int start = 0; start < n; start += perRow) {
            int end = Math.min(n, start + perRow);
            int[] widths = new int[end - start];
            int sum = 0;
            for (int i = start; i < end; i++) {
                widths[i - start] = font.width(labels.get(i)) + 10;
                sum += widths[i - start];
            }
            int free = total - TAB_GAP * (end - start - 1);
            // share out what is left (or what is missing) evenly, the last tab taking the remainder
            int extra = (free - sum) / (end - start);
            int x = x0;
            for (int i = start; i < end; i++) {
                int w = i == end - 1 ? x0 + total - x : Math.max(16, widths[i - start] + extra);
                Panel p = panels.get(i);
                Button b = Button.builder(panel == p ? labels.get(i) : labels.get(i), btn -> {
                    panel = panel == p ? Panel.NONE : p;
                    page = 0;
                    rebuildWidgets();
                }).bounds(x, y, w, 20).build();
                toggled(button(b), panel == p);
                if (p == Panel.ALERTS) {
                    controls.hint(b, Component.translatable("gui.neromaps.worldmap.alerts.tooltip"));
                }
                tabButtons.add(b);
                tabPanels.add(p);
                x += w + TAB_GAP;
            }
            y += 24;
        }
        return y - 4;
    }

    /**
     * Reserves the next toolbar slot of the wanted width, wrapping to a new row when it would cross the right
     * column, and returns the width granted (never wider than a whole row). The slot's left edge is
     * {@code flowX - width - 4} at {@code flowY} once this returns.
     */
    private int flow(int want) {
        int w = Math.max(20, Math.min(want, flowLimit - 4));
        if (flowX > 4 && flowX + w > flowLimit) {
            flowX = 4;
            flowY += 24;
        }
        flowX += w + 4;
        return w;
    }

    // --- side panels (waypoints, layers) -------------------------------------------------------------------

    private enum Panel { NONE, LAYERS, WAYPOINTS, INK, ALERTS }

    private static final int ROW = 22;
    private static final int PANEL_W = 214;
    private Panel panel = Panel.NONE;
    private int page;
    private int panelRows;
    private int lastStateVersion = -1;
    private int lastInkVersion = -1;
    /** Map ink drawing and tools (allocation-free per frame). */
    private final InkTools inkTools = new InkTools();

    /** Padding between the side panel's plate edge and its content. */
    private static final int PANEL_PAD = 4;
    /** Gap between the side panel's plate and the screen's right edge. */
    private static final int PANEL_MARGIN = 4;

    /** The left edge of the side panel's content. */
    private int panelX() {
        return width - PANEL_MARGIN - PANEL_PAD - PANEL_W;
    }

    /** The left edge of the side panel's plate (and of its tab strip): where the map frame ends. */
    private int panelPlateX() {
        return panelX() - PANEL_PAD;
    }

    /** The right edge of the side panel's plate (and of its tab strip), inside the screen. */
    private int panelPlateRight() {
        return width - PANEL_MARGIN;
    }

    /** {@code s} as it fits in {@code w} GUI pixels: whole, or cut with an ellipsis. */
    private String fit(String s, int w) {
        if (font.width(s) <= w) {
            return s;
        }
        String dots = "...";
        return font.plainSubstrByWidth(s, Math.max(0, w - font.width(dots))).stripTrailing() + dots;
    }

    /** {@code s} word-wrapped to lines no wider than {@code w} GUI pixels (at most {@code max} lines). */
    private List<String> wrap(String s, int w, int max) {
        List<String> lines = new ArrayList<>();
        String rest = s.trim();
        while (!rest.isEmpty() && lines.size() < max) {
            String part = font.plainSubstrByWidth(rest, w);
            if (part.isEmpty()) {
                part = rest.substring(0, 1);
            }
            int space = part.lastIndexOf(' ');
            if (part.length() < rest.length() && space > 0) {
                part = part.substring(0, space);
            }
            lines.add(part);
            rest = rest.substring(part.length()).trim();
        }
        return lines;
    }

    private int rowsPerPage() {
        return Math.max(3, (height - 8 - panelTop) / ROW - 1);
    }

    /** Adds the paging buttons and returns the first row index of this page. */
    private int pager(int total) {
        return pager(total, rowsPerPage());
    }

    /** {@link #pager(int)} for a panel showing {@code per} list rows a page (under its own fixed rows). */
    private int pager(int total, int per) {
        per = Math.max(1, per);
        int pages = Math.max(1, (total + per - 1) / per);
        page = Math.max(0, Math.min(page, pages - 1));
        if (pages > 1) {
            int y = panelTop + rowsPerPage() * ROW;
            button(Button.builder(Component.literal("<"), b -> {
                page = Math.max(0, page - 1);
                rebuildWidgets();
            }).bounds(panelX(), y, 20, 20).build());
            // the page number is a read-out, not a control: drawn as plain text
            Button pageNo = addWidget(Button.builder(Component.literal((page + 1) + "/" + pages), b -> { })
                    .bounds(panelX() + 22, y, 40, 20).build());
            pageNo.active = false;
            controls.plain(pageNo);
            button(Button.builder(Component.literal(">"), b -> {
                page = Math.min(pages - 1, page + 1);
                rebuildWidgets();
            }).bounds(panelX() + 64, y, 20, 20).build());
        }
        return page * per;
    }

    /** Where a layer row's name starts, after its two toggles and its icon. */
    private static final int LAYER_TEXT_X = 90;

    private int layerRows() {
        List<za.co.neroland.neromaps.network.Payloads.LayerInfo> infos =
                new ArrayList<>(ClientState.INSTANCE.catalogue().values());
        fieldRows = fieldRows();
        layerPer = Math.max(1, rowsPerPage() - fieldRows);
        int first = pager(infos.size(), layerPer);
        int per = layerPer;
        MinimapSettings s = ClientMap.SETTINGS;
        int y = panelTop + fieldRows * ROW;
        for (int i = first; i < Math.min(infos.size(), first + per); i++) {
            za.co.neroland.neromaps.network.Payloads.LayerInfo info = infos.get(i);
            boolean w = s.layerOnWorld(info.id(), info.defaultVisible());
            boolean m = s.layerOnMinimap(info.id(), info.defaultOnMinimap());
            toggled(button(Button.builder(Component.translatable(w ? "gui.neromaps.layers.world_on"
                    : "gui.neromaps.layers.world_off"), b -> {
                        s.setLayerOnWorld(info.id(), info.defaultVisible(), !w);
                        ClientMap.saveSettings();
                        rebuildWidgets();
                    }).bounds(panelX(), y, 34, 20).build()), w);
            toggled(button(Button.builder(Component.translatable(m ? "gui.neromaps.layers.minimap_on"
                    : "gui.neromaps.layers.minimap_off"), b -> {
                        s.setLayerOnMinimap(info.id(), info.defaultOnMinimap(), !m);
                        ClientMap.saveSettings();
                        rebuildWidgets();
                    }).bounds(panelX() + 36, y, 34, 20).build()), m);
            String title = Component.translatable(info.titleKey()).getString();
            if (font.width(title) > PANEL_W - LAYER_TEXT_X) {
                // the name is cut with an ellipsis in the row; the whole name shows on hover
                panelHints.add(new PanelHint(panelX() + LAYER_TEXT_X, y, PANEL_W - LAYER_TEXT_X, 20,
                        Component.literal(title)));
            }
            y += ROW;
        }
        return Math.min(infos.size() - first, per);
    }

    // --- instrument maps (fields) ------------------------------------------------------------------------------

    /** Rows the Fields section takes at the top of the Layers panel (0 when this server offers no field). */
    private int fieldRows;
    /** Fields offered when the panel was last laid out. */
    private int lastFieldCount = -1;
    /** Layer rows a page under the Fields section. */
    private int layerPer = 1;
    /** The heat map's textures, released when the screen closes. */
    private final za.co.neroland.neromaps.client.texture.FieldTextures fieldTextures =
            new za.co.neroland.neromaps.client.texture.FieldTextures();

    /** True when this server sends fields and its policy allows them. */
    private static boolean fieldsOffered() {
        ClientState st = ClientState.INSTANCE;
        return st.serverHasMod() && st.extras().serverProtocol() >= 2
                && st.allows(za.co.neroland.neromaps.policy.PolicySnapshot.Feature.FIELDS)
                && !st.extras().fields().isEmpty();
    }

    /** The selected field's catalogue entry, or null for none (or none offered). */
    private static za.co.neroland.neromaps.network.Payloads.@Nullable FieldInfo selectedField() {
        if (!fieldsOffered()) {
            return null;
        }
        return ClientState.INSTANCE.extras().fieldInfo(ClientMap.SETTINGS.selectedField);
    }

    /** A field's name with its unit, for the panel and the legend. */
    private static String fieldName(za.co.neroland.neromaps.network.Payloads.FieldInfo f) {
        String name = Component.translatable(f.titleKey()).getString();
        if (f.unitKey().isEmpty()) {
            return name;
        }
        return Component.translatable("gui.neromaps.fields.with_unit", name, Component.translatable(f.unitKey()))
                .getString();
    }

    private void selectField(String id) {
        ClientMap.SETTINGS.selectedField = id;
        ClientMap.saveSettings();
        rebuildWidgets();
    }

    /**
     * The Fields section: one row a field plus "None", one selected at a time; when that would leave fewer than
     * three layer rows, one button that steps through them instead. Returns the rows it takes.
     */
    private int fieldRows() {
        if (!fieldsOffered()) {
            return 0;
        }
        List<za.co.neroland.neromaps.network.Payloads.FieldInfo> fields = ClientState.INSTANCE.extras().fields();
        za.co.neroland.neromaps.network.Payloads.FieldInfo sel = selectedField();
        String selId = sel == null ? "" : sel.id();
        int x = panelX();
        int w = PANEL_W - 4;
        int y = panelTop + ROW; // under the "Fields" heading
        if (fields.size() + 1 + 2 > rowsPerPage() - 3) {
            int at = -1;
            for (int i = 0; i < fields.size(); i++) {
                if (fields.get(i).id().equals(selId)) {
                    at = i;
                }
            }
            int nextAt = at + 1 >= fields.size() ? -1 : at + 1;
            String nextId = nextAt < 0 ? "" : fields.get(nextAt).id();
            Component label = sel == null ? Component.translatable("gui.neromaps.fields.none")
                    : Component.literal(fieldName(sel));
            toggled(button(Button.builder(Component.translatable("gui.neromaps.fields.cycle", label),
                    b -> selectField(nextId)).bounds(x, y, w, 20).build()), sel != null);
            return 3;
        }
        toggled(button(Button.builder(Component.translatable(selId.isEmpty()
                ? "gui.neromaps.fields.picked" : "gui.neromaps.fields.pick",
                Component.translatable("gui.neromaps.fields.none")),
                b -> selectField("")).bounds(x, y, w, 20).build()), selId.isEmpty());
        y += ROW;
        for (za.co.neroland.neromaps.network.Payloads.FieldInfo f : fields) {
            boolean on = f.id().equals(selId);
            String fid = f.id();
            toggled(button(Button.builder(Component.translatable(on ? "gui.neromaps.fields.picked"
                    : "gui.neromaps.fields.pick", fieldName(f)), b -> selectField(fid))
                    .bounds(x, y, w, 20).build()), on);
            y += ROW;
        }
        return fields.size() + 3; // heading, None, the fields, the "Layers" heading
    }

    /**
     * The selected field as a heat map over the terrain of the viewed dimension: one translucent cell a chunk, one
     * small texture a 32-chunk region. Asks the server for regions in view, nearest first, within its rate limit.
     */
    private void drawField(GuiGraphicsExtractor g, double left, double top, float ppb, String dim) {
        za.co.neroland.neromaps.network.Payloads.FieldInfo f = selectedField();
        za.co.neroland.neromaps.engine.FieldRegions regions = ClientState.INSTANCE.extras().fieldRegions();
        if (f == null || showingPast()) {
            return;
        }
        regions.select(f.id(), dim);
        fieldTextures.beginFrame();
        double right = left + mapRight() / ppb;
        double bottom = top + height / ppb;
        za.co.neroland.neromaps.network.Payloads.FieldRequest req =
                regions.next(System.currentTimeMillis(), left, top, right, bottom);
        if (req != null) {
            za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(req);
        }
        if (za.co.neroland.neromaps.engine.FieldRegions.visibleCount(left, top, right, bottom) < 0) {
            return; // too far out: the legend asks the player to zoom in
        }
        int rb = za.co.neroland.neromaps.engine.FieldRegions.REGION_BLOCKS;
        int rx0 = Math.floorDiv((int) Math.floor(left), rb);
        int rz0 = Math.floorDiv((int) Math.floor(top), rb);
        int rx1 = Math.floorDiv((int) Math.floor(right), rb);
        int rz1 = Math.floorDiv((int) Math.floor(bottom), rb);
        int look = f.id().hashCode() * 31 + Math.round(ClientMap.SETTINGS.fieldOpacity * 1000f);
        //? if <1.21.2 {
        /*com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        *///?}
        for (int rz = rz0; rz <= rz1; rz++) {
            for (int rx = rx0; rx <= rx1; rx++) {
                za.co.neroland.neromaps.engine.FieldRegions.Region r = regions.get(rx, rz);
                if (r == null || !r.fetched()) {
                    continue;
                }
                MapTexture mt = fieldTextures.texture(r, f.ramp(), f.min(), f.max(),
                        ClientMap.SETTINGS.fieldOpacity, look);
                if (mt == null) {
                    continue;
                }
                int x0 = (int) Math.floor(((double) rx * rb - left) * ppb);
                int y0 = (int) Math.floor(((double) rz * rb - top) * ppb);
                int x1 = (int) Math.floor(((double) (rx + 1) * rb - left) * ppb);
                int y1 = (int) Math.floor(((double) (rz + 1) * rb - top) * ppb);
                blit(g, mt.id, x0, y0, x1 - x0, y1 - y0, za.co.neroland.neromaps.engine.FieldRegions.REGION_CHUNKS);
            }
        }
        //? if <1.21.2 {
        /*com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        *///?}
    }

    /**
     * The field legend (bottom left, above the range legend): the field's name and unit, the ramp from min to max,
     * and the value under the cursor ("not measured" for a measured-only field the player has not surveyed there).
     */
    private void drawFieldLegend(GuiGraphicsExtractor g, int bottom, int mouseX, int mouseY) {
        za.co.neroland.neromaps.network.Payloads.FieldInfo f = selectedField();
        if (f == null || showingPast()) {
            return;
        }
        za.co.neroland.neromaps.engine.FieldRegions regions = ClientState.INSTANCE.extras().fieldRegions();
        String title = fieldName(f);
        String range = Component.translatable("gui.neromaps.fields.range", number(f.min()), number(f.max()))
                .getString();
        String reading;
        float ppb = ppb();
        double left = camX - width / 2.0 / ppb;
        double top = camZ - height / 2.0 / ppb;
        if (za.co.neroland.neromaps.engine.FieldRegions.visibleCount(left, top, left + mapRight() / ppb,
                top + height / ppb) < 0) {
            reading = Component.translatable("gui.neromaps.fields.zoom_in").getString();
        } else if (mouseX >= mapRight()) {
            reading = "";
        } else {
            int cx = Math.floorDiv((int) Math.floor(worldX(mouseX)), 16);
            int cz = Math.floorDiv((int) Math.floor(worldZ(mouseY)), 16);
            float v = regions.value(cx, cz);
            if (!regions.known(cx, cz)) {
                reading = Component.translatable("gui.neromaps.fields.loading").getString();
            } else if (!Float.isNaN(v)) {
                reading = Component.translatable("gui.neromaps.fields.value", number(v)).getString();
            } else if (f.measuredOnly() && !ClientState.INSTANCE.allows(
                    za.co.neroland.neromaps.policy.PolicySnapshot.Feature.FIELDS_PUBLIC)) {
                reading = Component.translatable("gui.neromaps.fields.not_measured").getString();
            } else {
                reading = Component.translatable("gui.neromaps.fields.no_reading").getString();
            }
        }
        int barW = 80;
        int w = Math.max(Math.max(font.width(title), font.width(reading)), barW + 8 + font.width(range));
        int h = 3 * 11 + 2;
        int x = 4;
        int y = bottom - h;
        g.fill(x - 2, y - 3, x + w + 4, y + h - 2, (MapPalette.PANEL & 0xFFFFFF) | 0xC0000000);
        g.text(font, title, x, y, MapPalette.TEXT);
        y += 11;
        g.fill(x, y + 1, x + barW + 2, y + 9, MapPalette.G_DARK);
        for (int i = 0; i < barW; i++) {
            int c = za.co.neroland.neromaps.colour.FieldRamp.rgb(f.ramp(), i / (float) (barW - 1));
            g.fill(x + 1 + i, y + 2, x + 2 + i, y + 8, 0xFF000000 | c);
        }
        g.text(font, range, x + barW + 6, y, MapPalette.TEXT_SECONDARY);
        y += 11;
        g.text(font, reading, x, y, MapPalette.TEXT_SECONDARY);
    }

    /** A reading for the legend: whole numbers plain, others to two places. */
    private static String number(float v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e9f) {
            return Long.toString((long) v);
        }
        return String.format(java.util.Locale.ROOT, "%.2f", v);
    }

    /** One waypoint panel row: what it is and what clicking it does. */
    private record WpRow(Component text, int colour, @Nullable Runnable edit, @Nullable Runnable delete,
            @Nullable Runnable go) {

        WpRow(Component text, int colour, @Nullable Runnable edit, @Nullable Runnable delete) {
            this(text, colour, edit, delete, null);
        }
    }

    /** The waypoint panel's search text (case-insensitive, matched against the row text). */
    private String search = "";
    private @Nullable net.minecraft.client.gui.components.EditBox searchBox;
    private boolean searchChanged;

    private void centreOn(int x, int z) {
        follow = false;
        if (followButton != null) {
            followButton.setMessage(followLabel());
        }
        camX = x + 0.5;
        camZ = z + 0.5;
    }

    private List<WpRow> wpRowList() {
        ClientState st = ClientState.INSTANCE;
        List<WpRow> rows = new ArrayList<>();
        za.co.neroland.neromaps.network.Payloads.Shares sh = st.shares();
        if (sh != null) {
            for (za.co.neroland.neromaps.network.Payloads.ShareLine l : sh.pending()) {
                rows.add(new WpRow(Component.translatable("gui.neromaps.sharing.pending_row", l.name(),
                        Component.translatable("neromaps.share.kind." + kind(l.scope()))), MapPalette.M_YELLOW,
                        () -> answer(l.requestId(), true), () -> answer(l.requestId(), false)));
            }
        }
        for (za.co.neroland.neromaps.store.Waypoint w : st.own()) {
            rows.add(new WpRow(Component.literal(w.name()), w.colour(), () -> edit(w, false), () -> {
                za.co.neroland.neromaps.client.ClientWaypoints.delete(w);
            }, () -> centreOn(w.x(), w.z())));
        }
        for (za.co.neroland.neromaps.store.Waypoint w : st.temporary()) {
            rows.add(new WpRow(Component.translatable("gui.neromaps.waypoint.temp_row", w.name()), w.colour(),
                    () -> edit(w, true), () -> za.co.neroland.neromaps.client.ClientWaypoints.delete(w),
                    () -> centreOn(w.x(), w.z())));
        }
        for (za.co.neroland.neromaps.network.Payloads.SharedWaypoint sw : st.shared()) {
            rows.add(new WpRow(Component.translatable("gui.neromaps.waypoint.shared_row", sw.waypoint().name(),
                    sw.sharerName()), sw.waypoint().colour(), null, null));
        }
        for (int i = 0; i < st.deaths().size(); i++) {
            int index = i;
            za.co.neroland.neromaps.store.DeathPoint d = st.deaths().get(i);
            rows.add(new WpRow(Component.translatable("gui.neromaps.waypoint.death_row", i + 1, d.x(), d.z()),
                    0xD55E00, null, () -> za.co.neroland.neromaps.client.ClientWaypoints.deleteDeath(index)));
        }
        if (!search.isBlank()) {
            String q = search.trim().toLowerCase(java.util.Locale.ROOT);
            rows.removeIf(r -> !r.text().getString().toLowerCase(java.util.Locale.ROOT).contains(q));
        }
        return rows;
    }

    private static String kind(za.co.neroland.neromaps.store.ShareScope s) {
        return switch (s.kind()) {
            case WAYPOINT -> "waypoint";
            case EXPLORED_MAP -> "map";
            case LIVE_POSITION -> "position";
            case INK_SHEET -> "ink";
        };
    }

    private void answer(long requestId, boolean accept) {
        za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(
                new za.co.neroland.neromaps.network.Payloads.ShareAction(accept
                        ? za.co.neroland.neromaps.network.Payloads.ShareAction.ACCEPT
                        : za.co.neroland.neromaps.network.Payloads.ShareAction.DECLINE, "", requestId,
                        za.co.neroland.neromaps.store.ShareScope.livePosition(), false));
    }

    private void edit(za.co.neroland.neromaps.store.Waypoint w, boolean temporary) {
        ClientMap.setScreen(Minecraft.getInstance(), new WaypointEditScreen(w, false, temporary, this));
    }

    private int waypointRows() {
        List<WpRow> rows = wpRowList();
        int per = rowsPerPage() - 2;
        int first = pager(rows.size() + 1);
        int y = panelTop;
        net.minecraft.client.gui.components.EditBox box = new net.minecraft.client.gui.components.EditBox(font,
                panelX(), y, PANEL_W, 18, Component.translatable("gui.neromaps.worldmap.search"));
        box.setMaxLength(32);
        box.setValue(search);
        box.setHint(Component.translatable("gui.neromaps.worldmap.search"));
        hint(box, Component.translatable("gui.neromaps.worldmap.search.tooltip"));
        box.setResponder(text -> {
            if (!text.equals(search)) {
                search = text;
                page = 0;
                searchChanged = true;
            }
        });
        searchBox = controls.field(addRenderableWidget(box));
        y += ROW;
        if (first == 0) {
            button(Button.builder(Component.translatable("gui.neromaps.worldmap.waypoints.new"), b -> {
                LocalPlayer p = Minecraft.getInstance().player;
                int py = p == null ? 64 : p.getBlockY();
                newWaypointAt((int) Math.floor(camX), py, (int) Math.floor(camZ));
            }).bounds(panelX(), y, PANEL_W, 20).build());
            y += ROW;
        }
        int start = Math.max(0, first - 1);
        int shown = 0;
        for (int i = start; i < rows.size() && shown < per; i++, shown++) {
            WpRow r = rows.get(i);
            if (r.go() != null) {
                Runnable go = r.go();
                hint(button(Button.builder(Component.translatable("gui.neromaps.worldmap.go"),
                        b -> go.run()).bounds(panelX() + PANEL_W - 114, y, 36, 20).build()),
                        Component.translatable("gui.neromaps.worldmap.go.tooltip"));
            }
            if (r.edit() != null) {
                Runnable e = r.edit();
                button(Button.builder(Component.translatable("gui.neromaps.waypoint.edit"),
                        b -> e.run()).bounds(panelX() + PANEL_W - 76, y, 36, 20).build());
            }
            if (r.delete() != null) {
                Runnable d = r.delete();
                button(Button.builder(Component.literal("x"), b -> {
                    d.run();
                }).bounds(panelX() + PANEL_W - 38, y, 36, 20).build());
            }
            y += ROW;
        }
        return shown;
    }

    private void newWaypointAt(int x, int y, int z) {
        String name = za.co.neroland.neromaps.text.NameFilter.clean(
                Component.translatable("neromaps.waypoint.default_name", x, z).getString());
        String dim = dimensions.isEmpty() ? ClientMap.dimensionId() : dimensions.get(dimension);
        ClientMap.setScreen(Minecraft.getInstance(), new WaypointEditScreen(new za.co.neroland.neromaps.store.Waypoint(
                0, za.co.neroland.neromaps.store.Waypoint.DEFAULT_SET, name,
                za.co.neroland.neromaps.client.ClientWaypoints.PALETTE[0],
                za.co.neroland.neromaps.client.ClientWaypoints.glyph(0), dim, x, y, z, false, true, true), true, false,
                this));
    }

    // --- ink panel ---------------------------------------------------------------------------------------------

    /** Rows above the ink panel's sheet list: New sheet, the tools, the swatches and width, Undo / Clear / Delete. */
    private static final int INK_HEADER = 4;
    /** The ink panel's two-step Clear and Delete (armed for a few seconds, for the sheet in use when armed). */
    private final za.co.neroland.neromaps.engine.TwoStep clearConfirm = new za.co.neroland.neromaps.engine.TwoStep();
    private final za.co.neroland.neromaps.engine.TwoStep deleteConfirm = new za.co.neroland.neromaps.engine.TwoStep();
    private int confirmSheet;
    private @Nullable Button clearButton;
    private @Nullable Button deleteButton;

    /** One ink panel list row: an own sheet ({@code own}) or a sheet shared with this player ({@code shared}). */
    private record InkRow(za.co.neroland.neromaps.store.@Nullable InkSheet own,
            za.co.neroland.neromaps.client.ClientInk.@Nullable Shared shared) {
    }

    private String viewedDim() {
        return dimension <= 0 || dimension >= dimensions.size() ? ClientMap.dimensionId() : dimensions.get(dimension);
    }

    private List<InkRow> inkRowList() {
        za.co.neroland.neromaps.client.ClientInk in = ClientState.INSTANCE.ink();
        List<InkRow> rows = new ArrayList<>();
        for (za.co.neroland.neromaps.store.InkSheet sh : in.ownSheets()) {
            rows.add(new InkRow(sh, null));
        }
        for (za.co.neroland.neromaps.client.ClientInk.Shared sh : in.sharedSheets()) {
            rows.add(new InkRow(null, sh));
        }
        return rows;
    }

    private static final za.co.neroland.neromaps.client.ClientInk.Tool[] INK_TOOLS = {
        za.co.neroland.neromaps.client.ClientInk.Tool.PEN, za.co.neroland.neromaps.client.ClientInk.Tool.ZONE,
        za.co.neroland.neromaps.client.ClientInk.Tool.NOTE, za.co.neroland.neromaps.client.ClientInk.Tool.ERASER};

    private int inkRows() {
        za.co.neroland.neromaps.client.ClientInk in = ClientState.INSTANCE.ink();
        boolean allowed = InkTools.allowed();
        Component locked =
                Component.translatable(za.co.neroland.neromaps.policy.PolicySnapshot.Feature.MAP_INK.lockKey());
        int x = panelX();
        int y = panelTop;
        Button create = button(Button.builder(Component.translatable("gui.neromaps.ink.new_sheet"), b -> {
            int n = in.ownSheets().size() + 1;
            String name = za.co.neroland.neromaps.text.NameFilter.clean(
                    Component.translatable("gui.neromaps.ink.default_name", n).getString());
            in.expectCreate();
            za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(
                    za.co.neroland.neromaps.network.Payloads.InkEdit.create(name, viewedDim(), in.colour));
        }).bounds(x, y, PANEL_W, 20).build());
        create.active = allowed && in.ownSheets().size() < za.co.neroland.neromaps.store.InkLimits.MAX_SHEETS;
        hint(create, allowed ? Component.translatable("gui.neromaps.ink.new_sheet.tooltip") : locked);
        y += ROW;
        for (int i = 0; i < INK_TOOLS.length; i++) {
            za.co.neroland.neromaps.client.ClientInk.Tool t = INK_TOOLS[i];
            String key = "gui.neromaps.ink.tool." + t.name().toLowerCase(java.util.Locale.ROOT);
            Component label = in.tool == t && allowed ? Component.translatable(key)
                    : Component.translatable(key);
            Button b = button(Button.builder(label, w -> {
                in.tool = in.tool == t ? za.co.neroland.neromaps.client.ClientInk.Tool.NONE : t;
                inkTools.cancel();
                rebuildWidgets();
            }).bounds(x + i * 54, y, 51, 20).build());
            b.active = allowed;
            toggled(b, in.tool == t);
            hint(b, allowed ? Component.translatable(key + ".tooltip") : locked);
        }
        y += ROW;
        int[] palette = za.co.neroland.neromaps.client.ClientWaypoints.PALETTE;
        for (int i = 0; i < palette.length; i++) {
            int c = palette[i];
            Button b = button(Button.builder(Component.empty(), w -> {
                in.colour = c;
                rebuildWidgets();
            }).bounds(x + i * 22, y, 20, 20).build());
            toggled(b, c == in.colour);
            hint(b, Component.translatable("gui.neromaps.colour."
                    + za.co.neroland.neromaps.client.ClientWaypoints.PALETTE_NAMES[i]));
            b.active = allowed;
        }
        Button widthButton = button(Button.builder(Component.translatable("gui.neromaps.ink.width",
                in.width), w -> {
                    in.width = in.width >= za.co.neroland.neromaps.store.InkLimits.MAX_WIDTH
                            ? za.co.neroland.neromaps.store.InkLimits.MIN_WIDTH : in.width + 1;
                    rebuildWidgets();
                }).bounds(x + 156, y, PANEL_W - 156, 20).build());
        hint(widthButton, Component.translatable("gui.neromaps.ink.width.tooltip"));
        widthButton.active = allowed;
        y += ROW;
        sheetActions(in, allowed, x, y);
        y += ROW;
        List<InkRow> rows = inkRowList();
        int per = rowsPerPage() - INK_HEADER;
        int first = pager(rows.size(), per);
        int shown = 0;
        for (int i = first; i < rows.size() && shown < per; i++, shown++) {
            InkRow r = rows.get(i);
            za.co.neroland.neromaps.store.InkSheet own = r.own();
            za.co.neroland.neromaps.client.ClientInk.Shared shared = r.shared();
            if (own != null) {
                int id = own.id();
                boolean inUse = in.selected == id;
                hint(toggled(button(Button.builder(Component.translatable(inUse
                        ? "gui.neromaps.ink.selected" : "gui.neromaps.ink.select"), b -> {
                            in.selected = in.selected == id ? 0 : id;
                            rebuildWidgets();
                        }).bounds(x + PANEL_W - 114, y, 36, 20).build()), inUse),
                        Component.translatable("gui.neromaps.ink.select.tooltip"));
                Button vis = button(Button.builder(Component.translatable(own.visible()
                        ? "gui.neromaps.layers.world_on" : "gui.neromaps.layers.world_off"), b ->
                        za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(
                                new za.co.neroland.neromaps.network.Payloads.InkEdit(
                                        za.co.neroland.neromaps.network.Payloads.InkEdit.VISIBLE, id, "", "", 0,
                                        !own.visible(), 0, 0)))
                        .bounds(x + PANEL_W - 76, y, 36, 20).build());
                vis.active = allowed;
                toggled(vis, own.visible());
                Button edit = button(Button.builder(Component.translatable("gui.neromaps.waypoint.edit"),
                        b -> ClientMap.setScreen(Minecraft.getInstance(), new InkSheetScreen(own, this)))
                        .bounds(x + PANEL_W - 38, y, 36, 20).build());
                edit.active = allowed;
            } else if (shared != null) {
                String key = shared.key();
                boolean visible = !in.sharedHidden(key);
                hint(toggled(button(Button.builder(Component.translatable(visible
                        ? "gui.neromaps.layers.world_on" : "gui.neromaps.layers.world_off"), b -> {
                            in.toggleSharedHidden(key);
                            rebuildWidgets();
                        }).bounds(x + PANEL_W - 38, y, 36, 20).build()), visible),
                        Component.translatable("gui.neromaps.ink.shared_hide.tooltip"));
            }
            y += ROW;
        }
        return shown;
    }

    /**
     * The row acting on the sheet in use: Undo (its last item), Clear (every item, two-step) and Delete (the sheet,
     * two-step). Each goes through the same validated, rate-limited edits as the sheet screen.
     */
    private void sheetActions(za.co.neroland.neromaps.client.ClientInk in, boolean allowed, int x, int y) {
        za.co.neroland.neromaps.store.InkSheet sheet = in.selectedSheet();
        int id = sheet == null ? 0 : sheet.id();
        if (id != confirmSheet) {
            confirmSheet = id; // a different sheet in use: nothing stays armed for it
            clearConfirm.reset();
            deleteConfirm.reset();
        }
        boolean any = sheet != null && !sheet.items().isEmpty();
        Button undo = button(Button.builder(Component.translatable("gui.neromaps.ink.undo"), b -> {
            clearConfirm.reset();
            deleteConfirm.reset();
            InkTools.undo();
        }).bounds(x, y, 70, 20).build());
        undo.active = allowed && any;
        hint(undo, Component.translatable("gui.neromaps.ink.undo.tooltip"));
        Button clear = button(Button.builder(Component.translatable("gui.neromaps.ink.clear_sheet"), b -> {
            deleteConfirm.reset();
            if (clearConfirm.press(System.currentTimeMillis()) && confirmSheet != 0) {
                za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(
                        za.co.neroland.neromaps.network.Payloads.InkEdit.of(
                                za.co.neroland.neromaps.network.Payloads.InkEdit.CLEAR, confirmSheet));
            }
        }).bounds(x + 72, y, 70, 20).build());
        clear.active = allowed && any;
        controls.live(clear, () -> clearConfirm.armed(System.currentTimeMillis()) ? ControlStyle.Kind.WARN
                : ControlStyle.Kind.OFF);
        hint(clear, Component.translatable("gui.neromaps.ink.clear_sheet.tooltip"));
        clearButton = clear;
        Button delete = button(Button.builder(Component.translatable("gui.neromaps.ink.delete_sheet"), b -> {
            clearConfirm.reset();
            if (deleteConfirm.press(System.currentTimeMillis()) && confirmSheet != 0) {
                za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(
                        za.co.neroland.neromaps.network.Payloads.InkEdit.of(
                                za.co.neroland.neromaps.network.Payloads.InkEdit.DELETE, confirmSheet));
            }
        }).bounds(x + 144, y, PANEL_W - 144, 20).build());
        delete.active = allowed && sheet != null;
        controls.live(delete, () -> deleteConfirm.armed(System.currentTimeMillis()) ? ControlStyle.Kind.WARN
                : ControlStyle.Kind.OFF);
        hint(delete, Component.translatable("gui.neromaps.ink.delete_sheet.tooltip"));
        deleteButton = delete;
    }

    /** Clear and Delete read "Confirm?" while armed and their own name again once the window runs out. */
    private void confirmLabels() {
        long now = System.currentTimeMillis();
        Button c = clearButton;
        if (c != null) {
            c.setMessage(Component.translatable(clearConfirm.armed(now) ? "gui.neromaps.ink.confirm"
                    : "gui.neromaps.ink.clear_sheet"));
        }
        Button d = deleteButton;
        if (d != null) {
            d.setMessage(Component.translatable(deleteConfirm.armed(now) ? "gui.neromaps.ink.confirm"
                    : "gui.neromaps.ink.delete_sheet"));
        }
    }

    private void drawInkPanel(GuiGraphicsExtractor g, int x, int y) {
        za.co.neroland.neromaps.client.ClientInk in = ClientState.INSTANCE.ink();
        y += ROW * 2; // New sheet and the tools
        int[] palette = za.co.neroland.neromaps.client.ClientWaypoints.PALETTE;
        for (int i = 0; i < palette.length; i++) {
            int sx = x + i * 22;
            if (palette[i] == in.colour) {
                g.fill(sx - 1, y - 1, sx + 21, y + 21, MapPalette.MAP_ACCENT_BRIGHT);
            }
            g.fill(sx + 4, y + 4, sx + 16, y + 16, 0xFF000000 | palette[i]);
        }
        y += ROW * 2; // the swatches, then Undo / Clear / Delete
        List<InkRow> rows = inkRowList();
        int per = Math.max(1, rowsPerPage() - INK_HEADER);
        int first = page * per;
        int shown = 0;
        for (int i = first; i < rows.size() && shown < per; i++, shown++) {
            InkRow r = rows.get(i);
            za.co.neroland.neromaps.store.InkSheet own = r.own();
            za.co.neroland.neromaps.client.ClientInk.Shared shared = r.shared();
            String text;
            int colour;
            int limit;
            if (own != null) {
                colour = own.colour();
                // the id is what /neromaps share ink takes
                text = (in.selected == own.id() ? "> " : "") + own.id() + ". " + own.name();
                limit = PANEL_W - 134;
            } else if (shared != null) {
                colour = shared.sheet().colour();
                text = Component.translatable("gui.neromaps.ink.shared_row", shared.sheet().name(),
                        shared.sharerName()).getString();
                limit = PANEL_W - 58;
            } else {
                continue;
            }
            g.fill(x, y + 4, x + 10, y + 14, 0xFF000000 | colour);
            g.text(font, fit(text, limit), x + 14, y + 6, MapPalette.TEXT);
            y += ROW;
        }
        String hint = null;
        if (!InkTools.allowed()) {
            hint = Component.translatable(za.co.neroland.neromaps.policy.PolicySnapshot.Feature.MAP_INK.lockKey())
                    .getString();
        } else if (rows.isEmpty()) {
            hint = Component.translatable("gui.neromaps.ink.none").getString();
        } else if (inkTools.active() && InkTools.target(viewedDim()) == null) {
            hint = Component.translatable("gui.neromaps.ink.pick_sheet").getString();
        } else if (in.tool == za.co.neroland.neromaps.client.ClientInk.Tool.ZONE) {
            hint = Component.translatable("gui.neromaps.ink.zone_hint").getString();
        } else if (in.tool == za.co.neroland.neromaps.client.ClientInk.Tool.ERASER) {
            hint = Component.translatable("gui.neromaps.ink.erase_hint").getString();
        }
        if (hint != null) {
            for (String part : wrap(hint, PANEL_W, 4)) {
                g.text(font, part, x, y + 6, MapPalette.TEXT_SECONDARY);
                y += 10;
            }
        }
    }

    // --- alerts panel ----------------------------------------------------------------------------------------------

    /** The alert rows the panel shows this page, newest first, as laid out by {@link #alertRows()}. */
    private List<za.co.neroland.neromaps.client.ClientExtras.Alert> alertList = List.of();

    /** True when this server sends located alerts or relays pings (the Alerts button shows). */
    private static boolean alertsOffered() {
        ClientState st = ClientState.INSTANCE;
        return st.serverHasMod() && st.extras().serverProtocol() >= 2
                && (st.allows(za.co.neroland.neromaps.policy.PolicySnapshot.Feature.LOCATED_ALERTS)
                        || st.allows(za.co.neroland.neromaps.policy.PolicySnapshot.Feature.PINGS));
    }

    /** The right edge of the map area: the side panel's left edge while one is open. */
    private int mapRight() {
        return panel != Panel.NONE ? panelPlateX() : width;
    }

    private int alertRows() {
        List<za.co.neroland.neromaps.client.ClientExtras.Alert> all =
                new ArrayList<>(ClientState.INSTANCE.extras().alerts(System.currentTimeMillis()));
        java.util.Collections.reverse(all);
        int per = rowsPerPage();
        int first = pager(all.size(), per);
        alertList = all.subList(first, Math.min(all.size(), first + per));
        int y = panelTop;
        for (za.co.neroland.neromaps.client.ClientExtras.Alert a : alertList) {
            za.co.neroland.neromaps.network.Payloads.LocatedAlert al = a.alert();
            int index = dimensionIndex(al.dimension());
            Button go = button(Button.builder(Component.translatable("gui.neromaps.worldmap.go"),
                    b -> goTo(index, al.x(), al.z())).bounds(panelX() + PANEL_W - 38, y, 36, 20).build());
            hint(go, Component.translatable(index < 0
                    ? "gui.neromaps.worldmap.alerts.go.unmapped" : "gui.neromaps.worldmap.alerts.go.tooltip"));
            go.active = index >= 0;
            y += ROW;
        }
        return alertList.size();
    }

    /** Whether the Star Chart button was laid out (the chart's first answer may arrive after the screen opens). */
    private boolean chartShown;

    /** Leaves for the Star Chart. */
    private void openStarChart() {
        ClientMap.setScreen(Minecraft.getInstance(), new StarChartScreen());
    }

    /** The index of {@code id} in the world map's dimension list, or -1 when this client never mapped it. */
    private int dimensionIndex(String id) {
        if (dimensions.isEmpty()) {
            return id.equals(ClientMap.dimensionId()) ? 0 : -1;
        }
        for (int i = 0; i < dimensions.size(); i++) {
            if (WorldMapAlerts.sameDimension(id, dimensions.get(i))) {
                return i;
            }
        }
        return -1;
    }

    /** Centres the map on an alert, switching to its dimension first when it is another one. */
    private void goTo(int index, int x, int z) {
        if (index < 0) {
            return;
        }
        if (index != dimension) {
            selectDimension(index);
        }
        centreOn(x, z);
    }

    private void drawAlertPanel(GuiGraphicsExtractor g, int x, int y) {
        if (alertList.isEmpty()) {
            g.text(font, Component.translatable("gui.neromaps.worldmap.alerts.none").getString(), x, y + 6,
                    MapPalette.TEXT_SECONDARY);
            return;
        }
        String here = viewedDim();
        for (za.co.neroland.neromaps.client.ClientExtras.Alert a : alertList) {
            za.co.neroland.neromaps.network.Payloads.LocatedAlert al = a.alert();
            int colour = za.co.neroland.neromaps.engine.AlertGeometry.colour(al.severity(), a.ping());
            g.fill(x, y + 4, x + 10, y + 14, MapPalette.G_DARK);
            g.fill(x + 1, y + 5, x + 9, y + 13, colour);
            String text = WorldMapAlerts.title(a);
            if (!a.ping()) {
                text = Component.translatable("gui.neromaps.worldmap.alerts.row",
                        Component.translatable(za.co.neroland.neromaps.engine.AlertGeometry.severityKey(al.severity())),
                        text).getString();
            }
            if (!WorldMapAlerts.sameDimension(al.dimension(), here)) {
                text = Component.translatable("gui.neromaps.worldmap.alerts.elsewhere", text,
                        dimName(al.dimension())).getString();
            }
            g.text(font, fit(text, PANEL_W - 58), x + 14, y + 6, MapPalette.TEXT);
            y += ROW;
        }
    }

    /** A dimension's display name (its translation, else its path). */
    private static Component dimName(String id) {
        int c = id.indexOf(':');
        String path = c < 0 ? id : id.substring(c + 1);
        return Component.translatableWithFallback("gui.neromaps.dimension." + id.replace(':', '.'), path);
    }

    /** A panel heading's teal underline, the Neroland plate's line. */
    private static void underline(GuiGraphicsExtractor g, int x, int y, int w) {
        g.fill(x, y, x + w + 2, y + 1, za.co.neroland.neromaps.engine.NeroPalette.NERO_ALLOY);
    }

    /**
     * The side panel's plate, drawn with the map background so the panel's controls sit on top of it: the dark surface
     * from the tab strip down to the bottom margin, a starsteel edge down both sides, a teal line along its top under
     * the tabs and the Neroland plate's chamfered foot.
     */
    private void drawPanelPlate(GuiGraphicsExtractor g) {
        if (panel == Panel.NONE) {
            return;
        }
        int x0 = panelPlateX();
        int x1 = panelPlateRight();
        int y0 = panelPlateTop;
        int y1 = height - PANEL_MARGIN;
        za.co.neroland.neromaps.client.NeroChrome.plate(g, x0, y0, x1 - x0, y1 - y0, true);
        g.fill(x0, y0, x1, y0 + 1, za.co.neroland.neromaps.engine.NeroPalette.NERO_ALLOY);
    }

    /** Plates under the vanilla-drawn search field and time slider (drawn with the background, under them). */
    private void drawFieldPlates(GuiGraphicsExtractor g) {
        controls.drawFieldPlates(g);
    }

    /** The open tab's foot: a core bar joining it to the panel plate below (its ON look comes from the controls). */
    private void drawOpenTab(GuiGraphicsExtractor g) {
        int core = za.co.neroland.neromaps.engine.NeroPalette.CORE;
        for (int i = 0; i < tabButtons.size(); i++) {
            if (tabPanels.get(i) != panel) {
                continue;
            }
            Button b = tabButtons.get(i);
            // in the strip's last row it runs on into the plate; in an upper row it stops at the tab's foot
            int foot = b.getY() + b.getHeight() >= panelPlateTop ? panelPlateTop + 1 : b.getY() + b.getHeight();
            g.fill(b.getX(), b.getY() + b.getHeight() - 1, b.getX() + b.getWidth(), foot, core);
        }
    }

    /** The hint for the panel control under the pointer, inside the panel, under the control (or above it). */
    private void drawPanelHint(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (panel == Panel.NONE) {
            return;
        }
        for (PanelHint h : panelHints) {
            if (mouseX < h.x() || mouseX >= h.x() + h.w() || mouseY < h.y() || mouseY >= h.y() + h.h()) {
                continue;
            }
            List<String> lines = wrap(h.text().getString(), PANEL_W - 8, 6);
            if (lines.isEmpty()) {
                return;
            }
            int bx0 = panelX();
            int bx1 = panelX() + PANEL_W;
            int bh = lines.size() * 10 + 6;
            int by = h.y() + h.h() + 2;
            if (by + bh > height - PANEL_MARGIN - 2) {
                by = Math.max(panelPlateTop + 2, h.y() - 2 - bh);
            }
            g.fill(bx0, by, bx1, by + bh, MapPalette.PANEL | 0xFF000000);
            g.fill(bx0, by, bx1, by + 1, za.co.neroland.neromaps.engine.NeroPalette.NERO_ALLOY);
            g.fill(bx0, by + bh - 1, bx1, by + bh, za.co.neroland.neromaps.engine.NeroPalette.NERO_ALLOY);
            int ty = by + 4;
            for (String line : lines) {
                g.text(font, line, bx0 + 4, ty, MapPalette.TEXT);
                ty += 10;
            }
            return;
        }
    }

    private void drawPanel(GuiGraphicsExtractor g) {
        if (panel == Panel.NONE) {
            return;
        }
        int x = panelX();
        int y = panelTop;
        if (panel == Panel.INK) {
            drawInkPanel(g, x, y);
            return;
        }
        if (panel == Panel.ALERTS) {
            drawAlertPanel(g, x, y);
            return;
        }
        if (panel == Panel.LAYERS) {
            List<za.co.neroland.neromaps.network.Payloads.LayerInfo> infos =
                    new ArrayList<>(ClientState.INSTANCE.catalogue().values());
            if (fieldRows > 0) {
                String fieldsHeader = Component.translatable("gui.neromaps.fields.header").getString();
                g.text(font, fieldsHeader, x, y + 6, MapPalette.MAP_ACCENT);
                underline(g, x, y + 16, font.width(fieldsHeader));
                y += (fieldRows - 1) * ROW;
                String layersHeader = Component.translatable("gui.neromaps.worldmap.layers").getString();
                g.text(font, layersHeader, x, y + 6, MapPalette.MAP_ACCENT);
                underline(g, x, y + 16, font.width(layersHeader));
                y += ROW;
            }
            if (infos.isEmpty()) {
                g.text(font, Component.translatable("gui.neromaps.layers.none").getString(), x, y + 6,
                        MapPalette.TEXT_SECONDARY);
                return;
            }
            int first = page * layerPer;
            for (int i = first; i < Math.min(infos.size(), first + panelRows); i++) {
                za.co.neroland.neromaps.network.Payloads.LayerInfo info = infos.get(i);
                int[] uv = atlas().uv(info.icon());
                icon(g, x + 74, y + 4, 12, uv);
                g.text(font, fit(Component.translatable(info.titleKey()).getString(), PANEL_W - LAYER_TEXT_X),
                        x + LAYER_TEXT_X, y + 6, MapPalette.TEXT);
                y += ROW;
            }
            return;
        }
        List<WpRow> rows = wpRowList();
        int per = rowsPerPage() - 2;
        int first = page * rowsPerPage();
        y += ROW; // the search field
        if (first == 0) {
            y += ROW;
        }
        int start = Math.max(0, first - 1);
        int shown = 0;
        for (int i = start; i < rows.size() && shown < per; i++, shown++) {
            WpRow r = rows.get(i);
            g.fill(x, y + 4, x + 10, y + 14, 0xFF000000 | r.colour());
            String t = fit(r.text().getString(), PANEL_W - 134);
            g.text(font, t, x + 14, y + 6, MapPalette.TEXT);
            y += ROW;
        }
        if (rows.isEmpty()) {
            g.text(font, Component.translatable("gui.neromaps.waypoint.none").getString(), x, y + 6,
                    MapPalette.TEXT_SECONDARY);
        }
    }

    // --- map overlays: waypoints, positions, layers -------------------------------------------------------------

    private static final Identifier ICONS = Identifier.fromNamespaceAndPath("neromaps", "textures/gui/map_icons.png");
    private static za.co.neroland.neromaps.engine.@Nullable IconAtlas atlas;

    private static za.co.neroland.neromaps.engine.IconAtlas atlas() {
        za.co.neroland.neromaps.engine.IconAtlas a = atlas;
        if (a == null) {
            a = za.co.neroland.neromaps.engine.IconAtlas.builtin();
            atlas = a;
        }
        return a;
    }

    private static void icon(GuiGraphicsExtractor g, int x, int y, int size, int[] uv) {
        //? if >=1.21.2 {
        //? if >=26.4 {
        g.blit(GuiPipeline.TEXTURED, ICONS, x, y, uv[0], uv[1], size, size, uv[2], uv[3], 256, 256);
        //?} else {
        /*g.blit(RenderPipelines.GUI_TEXTURED, ICONS, x, y, uv[0], uv[1], size, size, uv[2], uv[3], 256, 256);
        *///?}
        //?} else {
        /*g.blit(ICONS, x, y, size, size, uv[0], uv[1], uv[2], uv[3], 256, 256);
        *///?}
    }

    private @Nullable String hover;

    private void overlays(GuiGraphicsExtractor g, double left, double top, float ppb, String dim, int mouseX,
            int mouseY) {
        hover = null;
        ClientState st = ClientState.INSTANCE;
        MinimapSettings s = ClientMap.SETTINGS;
        // floor plans: the structure under the view's centre and the floor picked for it
        floorState(dim);
        // layer areas first, then markers on top
        for (za.co.neroland.neromaps.network.Payloads.LayerItem it : st.items(dim).values()) {
            za.co.neroland.neromaps.network.Payloads.LayerInfo info = st.catalogue().get(it.layer());
            if (info == null || !s.layerOnWorld(it.layer(), info.defaultVisible()) || it.shape() == 0) {
                continue;
            }
            if (!it.hasHeight()) {
                area(g, it, left, top, ppb, false);
                continue;
            }
            // a height-banded area: only the picked floor of the structure in view is drawn as a room; with "All
            // floors", or for a structure out of view, every banded area is a plain outline
            za.co.neroland.neromaps.engine.FloorPlans.@Nullable Room room =
                    za.co.neroland.neromaps.client.FloorPlanView.room(it);
            java.util.List<za.co.neroland.neromaps.engine.FloorPlans.Room> cluster = floorCluster;
            if (room != null && cluster != null && floorSelected >= 0 && cluster.contains(room)) {
                if (za.co.neroland.neromaps.engine.FloorPlans.floorOfBand(floorList, room.minY(), room.maxY())
                        == floorSelected) {
                    area(g, it, left, top, ppb, false);
                }
                continue;
            }
            area(g, it, left, top, ppb, true);
        }
        // layer lines (ducts, power lines, routes) over the areas, under the ink and every marker
        flowLines(g, st, s, dim, left, top, ppb, mouseX, mouseY);
        // map ink over the areas, under every marker
        inkTools.draw(g, font, dim, left, top, ppb, width, height, mouseX, mouseY);
        // the Lifeline around the player (their own dimension only), under the markers
        if (dimension == 0) {
            lifeline(g, s, dim, left, top, ppb, mouseX, mouseY);
        }
        for (za.co.neroland.neromaps.network.Payloads.LayerItem it : st.items(dim).values()) {
            za.co.neroland.neromaps.network.Payloads.LayerInfo info = st.catalogue().get(it.layer());
            if (info == null || !s.layerOnWorld(it.layer(), info.defaultVisible()) || it.shape() != 0) {
                continue;
            }
            String label = itemLabel(it, info);
            if (cardsOn(it)) {
                label = Component.translatable("gui.neromaps.card.hint", label).getString();
            }
            mark(g, it.x(), it.z(), atlas().uv(it.icon().isEmpty() ? info.icon() : it.icon()), label, left, top, ppb,
                    mouseX, mouseY);
            if (!it.badge().isEmpty()) {
                // the standing badge sits on the marker's top-right corner (no information by colour alone: a glyph)
                int bx = (int) Math.round((it.x() + 0.5 - left) * ppb);
                int by = (int) Math.round((it.z() + 0.5 - top) * ppb);
                icon(g, bx + 2, by - 8, 7, atlas().uv(it.badge()));
            }
        }
        for (za.co.neroland.neromaps.store.Waypoint w : st.own()) {
            if (w.dimension().equals(dim)) {
                mark(g, w.x(), w.z(), atlas().uv(w.icon()), w.name(), left, top, ppb, mouseX, mouseY);
            }
        }
        for (za.co.neroland.neromaps.store.Waypoint w : st.temporary()) {
            if (w.dimension().equals(dim)) {
                mark(g, w.x(), w.z(), atlas().uv("neromaps:waypoint_temp"), w.name(), left, top, ppb, mouseX, mouseY);
            }
        }
        for (za.co.neroland.neromaps.network.Payloads.SharedWaypoint sw : st.shared()) {
            if (sw.waypoint().dimension().equals(dim)) {
                mark(g, sw.waypoint().x(), sw.waypoint().z(), atlas().uv(sw.waypoint().icon()),
                        sw.waypoint().name() + " (" + sw.sharerName() + ")", left, top, ppb, mouseX, mouseY);
            }
        }
        if (s.deathPointsShown) {
            for (za.co.neroland.neromaps.store.DeathPoint d : st.deaths()) {
                if (d.dimension().equals(dim)) {
                    mark(g, d.x(), d.z(), atlas().uv("neromaps:death"),
                            Component.translatable("neromaps.waypoint.death_label").getString(), left, top, ppb,
                            mouseX, mouseY);
                }
            }
        }
        if (s.spawnPointsShown) {
            za.co.neroland.neromaps.network.Payloads.SpawnMark ws = st.spawnPoints().worldSpawn();
            if (ws.known() && ws.dimension().equals(dim)) {
                mark(g, ws.x(), ws.z(), atlas().uv("neromaps:world_spawn"),
                        Component.translatable("neromaps.waypoint.world_spawn_label").getString(), left, top, ppb,
                        mouseX, mouseY);
            }
            za.co.neroland.neromaps.network.Payloads.SpawnMark rs = st.spawnPoints().respawn();
            if (rs.known() && rs.dimension().equals(dim)) {
                mark(g, rs.x(), rs.z(), atlas().uv("neromaps:respawn"),
                        Component.translatable("neromaps.waypoint.respawn_label").getString(), left, top, ppb,
                        mouseX, mouseY);
            }
        }
        for (za.co.neroland.neromaps.network.Payloads.Position pos : st.positions()) {
            if (pos.known() && pos.dimension().equals(dim)) {
                mark(g, pos.x(), pos.z(), atlas().uv("neromaps:shared_player"), pos.name(), left, top, ppb, mouseX,
                        mouseY);
            }
        }
        // located alerts and pings over every marker: rings where they are, pins on the edge for those off screen
        String alertHover = alertMarks.draw(g, inkTools, dim, left, top, ppb, width, height, mapRight(), height - 16,
                mouseX, mouseY, za.co.neroland.neromaps.engine.FlowGeometry.seconds(System.nanoTime()),
                s.animations());
        if (alertHover != null) {
            hover = alertHover;
        }
        // dimension badges (no position): a row inside the map area's top-left corner, label on hover
        int bx = 10;
        for (za.co.neroland.neromaps.network.Payloads.DimensionBadge b : st.badges()) {
            if (!b.dimension().equals(dim) && !b.id().startsWith("nerospace:visited")) {
                continue;
            }
            icon(g, bx, badgeY, 12, atlas().uv(b.icon()));
            if (mouseX >= bx && mouseX < bx + 12 && mouseY >= badgeY && mouseY < badgeY + 12) {
                hover = b.label().isEmpty() ? b.dimension() : b.literal() ? b.label()
                        : Component.translatable(b.label()).getString();
            }
            bx += 14;
            if (bx > Math.min(300, mapRight() - 24)) {
                break;
            }
        }
        String h = hover;
        if (h != null) {
            int tw = font.width(h);
            g.fill(mouseX + 8, mouseY - 12, mouseX + 12 + tw, mouseY, (MapPalette.PANEL & 0xFFFFFF) | 0xE0000000);
            g.text(font, h, mouseX + 10, mouseY - 10, MapPalette.TEXT);
        }
    }

    // --- flow lines and the Lifeline ------------------------------------------------------------------------------

    private final za.co.neroland.neromaps.engine.FlowGeometry.Pieces linePieces =
            new za.co.neroland.neromaps.engine.FlowGeometry.Pieces(za.co.neroland.neromaps.engine.FlowGeometry.WORLD_CAP);
    private final double[] lineKey = new double[ClientState.MAX_LINES];
    private final int[] lineOrder = new int[ClientState.MAX_LINES];
    private final float[] ringOut = new float[za.co.neroland.neromaps.engine.RangeGeometry.RING_SEGMENTS
            * za.co.neroland.neromaps.engine.RangeGeometry.RING_STRIDE];

    /**
     * Every line of a layer shown on the world map: nearest the view's centre first, clipped to the screen, dashed
     * and coloured by its flow state, up to {@link za.co.neroland.neromaps.engine.FlowGeometry#WORLD_CAP} pieces, drawn
     * through the same line routine as map ink. The line nearest the cursor (within a few pixels) names itself in the
     * marker tooltip; a marker under the cursor still wins, as markers are drawn later.
     */
    private void flowLines(GuiGraphicsExtractor g, ClientState st, MinimapSettings s, String dim, double left,
            double top, float ppb, int mouseX, int mouseY) {
        st.refreshLines(dim);
        if (st.lineCount == 0) {
            return;
        }
        double right = left + width / (double) ppb;
        double bottom = top + height / (double) ppb;
        double cx = (left + right) * 0.5;
        double cz = (top + bottom) * 0.5;
        double mx = left + mouseX / (double) ppb;
        double mz = top + mouseY / (double) ppb;
        double reach = 4.0 / ppb;
        double bestHit = Double.POSITIVE_INFINITY;
        za.co.neroland.neromaps.network.Payloads.@Nullable LayerItem hit = null;
        int n = 0;
        for (int i = 0; i < st.lineCount; i++) {
            za.co.neroland.neromaps.network.Payloads.LayerItem it = st.lineItems[i];
            if (it == null) {
                continue;
            }
            za.co.neroland.neromaps.network.Payloads.LayerInfo info = st.layerInfo(it.layer());
            if (info == null || !s.layerOnWorld(it.layer(), info.defaultVisible())) {
                continue;
            }
            lineKey[i] = za.co.neroland.neromaps.engine.FlowGeometry.boxDistanceSq(it.coords(), cx, cz);
            lineOrder[n++] = i;
            if (za.co.neroland.neromaps.engine.FlowGeometry.hits(it.coords(), mx, mz, reach)) {
                double d = za.co.neroland.neromaps.engine.FlowGeometry.distance(it.coords(), mx, mz);
                if (d < bestHit) {
                    bestHit = d;
                    hit = it;
                }
            }
        }
        za.co.neroland.neromaps.engine.FlowGeometry.sortByKey(lineKey, lineOrder, n);
        double seconds = za.co.neroland.neromaps.engine.FlowGeometry.seconds(System.nanoTime());
        boolean animate = s.animations();
        double dash = za.co.neroland.neromaps.engine.FlowGeometry.DASH_PX / ppb;
        double gap = za.co.neroland.neromaps.engine.FlowGeometry.GAP_PX / ppb;
        za.co.neroland.neromaps.engine.FlowGeometry.Pieces out = linePieces;
        out.clear();
        for (int k = 0; k < n; k++) {
            int i = lineOrder[k];
            za.co.neroland.neromaps.network.Payloads.LayerItem it = st.lineItems[i];
            int flow = it.flow();
            int base = MapPalette.marker(za.co.neroland.neromaps.engine.FlowGeometry.base(it.argb(),
                    st.lineLayerColour[i]), s.markerPalette);
            int colour = za.co.neroland.neromaps.engine.FlowGeometry.colour(flow, base, seconds, animate);
            double phase = za.co.neroland.neromaps.engine.FlowGeometry.phase(flow, seconds, ppb, animate);
            if (!za.co.neroland.neromaps.engine.FlowGeometry.emit(it.coords(), left - 1, top - 1, right + 1,
                    bottom + 1, za.co.neroland.neromaps.engine.FlowGeometry.dashed(flow) ? dash : 0, gap, phase, colour,
                    out)) {
                break;
            }
        }
        int w = ppb >= 1f ? 2 : 1;
        for (int i = 0; i < out.count; i++) {
            inkTools.line(g, (out.x0[i] - left) * ppb, (out.z0[i] - top) * ppb, (out.x1[i] - left) * ppb,
                    (out.z1[i] - top) * ppb, w, out.colour[i], width, height);
        }
        za.co.neroland.neromaps.network.Payloads.@Nullable LayerItem h = hit;
        if (h != null) {
            za.co.neroland.neromaps.network.Payloads.LayerInfo info = st.layerInfo(h.layer());
            hover = h.label().isEmpty() ? (info == null ? h.layer() : Component.translatable(info.titleKey()).getString())
                    : h.literal() ? h.label() : Component.translatable(h.label(), h.args().toArray()).getString();
        }
    }

    /**
     * The Lifeline on the world map: the shown range's ring around the player (half the reach: there and back) and
     * every safe point of this dimension's ranges as a small diamond, named with its distance on hover. Only the
     * player's own ranges, which the server sends to nobody else.
     */
    private void lifeline(GuiGraphicsExtractor g, MinimapSettings s, String dim, double left, double top, float ppb,
            int mouseX, int mouseY) {
        LocalPlayer player = Minecraft.getInstance().player;
        za.co.neroland.neromaps.network.Payloads.@Nullable RangeInfo active =
                za.co.neroland.neromaps.client.Lifeline.active;
        if (player == null || active == null || !dim.equals(ClientMap.dimensionId())) {
            return;
        }
        double seconds = za.co.neroland.neromaps.engine.FlowGeometry.seconds(System.nanoTime());
        int colour = za.co.neroland.neromaps.engine.RangeGeometry.colour(za.co.neroland.neromaps.client.Lifeline.state,
                active.argb(), seconds, s.animations());
        double px = (player.getX() - left) * ppb;
        double pz = (player.getZ() - top) * ppb;
        if (s.showRangeRing) {
            float r = (float) (za.co.neroland.neromaps.engine.RangeGeometry.ringRadius(
                    za.co.neroland.neromaps.client.Lifeline.reach) * ppb);
            int segs = za.co.neroland.neromaps.engine.RangeGeometry.ring(r, Float.MAX_VALUE, true, ringOut);
            for (int i = 0; i < segs; i++) {
                int o = i * za.co.neroland.neromaps.engine.RangeGeometry.RING_STRIDE;
                inkTools.line(g, px + ringOut[o], pz + ringOut[o + 1], px + ringOut[o + 2], pz + ringOut[o + 3], 2,
                        colour, width, height);
            }
        }
        if (!s.showSafeArrow) {
            return;
        }
        for (za.co.neroland.neromaps.network.Payloads.RangeInfo r : ClientState.INSTANCE.extras().ranges()) {
            if (!r.dimension().equals(dim)) {
                continue;
            }
            int[] safe = r.safe();
            for (int i = 0; i + 1 < safe.length; i += 2) {
                int x = (int) Math.round((safe[i] + 0.5 - left) * ppb);
                int y = (int) Math.round((safe[i + 1] + 0.5 - top) * ppb);
                if (x < -6 || y < -6 || x > width + 6 || y > height + 6) {
                    continue;
                }
                // a small diamond: a dark outline, then the range's colour
                for (int k = -3; k <= 3; k++) {
                    int span = 3 - Math.abs(k);
                    g.fill(x - span - 1, y + k, x + span + 2, y + k + 1, MapPalette.G_DARK);
                }
                int fill = r == active ? colour : za.co.neroland.neromaps.engine.RangeGeometry.colour(
                        za.co.neroland.neromaps.engine.RangeGeometry.NORMAL, r.argb(), seconds, false);
                for (int k = -2; k <= 2; k++) {
                    int span = 2 - Math.abs(k);
                    g.fill(x - span, y + k, x + span + 1, y + k + 1, fill);
                }
                if (Math.abs(mouseX - x) <= 5 && Math.abs(mouseY - y) <= 5) {
                    long d = (long) Math.floor(za.co.neroland.neromaps.engine.RangeGeometry.distance(safe[i],
                            safe[i + 1], player.getX(), player.getZ()));
                    hover = Component.translatable("gui.neromaps.lifeline.safe_point",
                            za.co.neroland.neromaps.client.Lifeline.label(r), d).getString();
                }
            }
        }
    }

    /**
     * The Lifeline legend: every range of the player's current dimension (label and remaining metres, with the state
     * in words), bottom left above the cursor readout and the time-lapse slider. Shown only while the map shows the player's own dimension.
     */
    /** Draws the range legend and returns its top edge (the free space's bottom when there is none). */
    private int drawLegend(GuiGraphicsExtractor g) {
        MinimapSettings s = ClientMap.SETTINGS;
        if (dimension != 0 || za.co.neroland.neromaps.client.Lifeline.active == null || !s.showRangeRing) {
            return height - 61;
        }
        String dim = ClientMap.dimensionId();
        List<za.co.neroland.neromaps.network.Payloads.RangeInfo> all = ClientState.INSTANCE.extras().ranges();
        int rows = 0;
        int widest = 0;
        for (za.co.neroland.neromaps.network.Payloads.RangeInfo r : all) {
            if (r.dimension().equals(dim)) {
                rows++;
                widest = Math.max(widest, font.width(legendLine(r)));
            }
        }
        if (rows == 0) {
            return height - 61;
        }
        int x = 4;
        // above the cursor readout, the time-lapse slider and its banner
        int y = height - 64 - rows * 11;
        int legendTop = y - 3;
        g.fill(x - 2, y - 3, x + widest + 14, y + rows * 11, (MapPalette.PANEL & 0xFFFFFF) | 0xC0000000);
        double seconds = za.co.neroland.neromaps.engine.FlowGeometry.seconds(System.nanoTime());
        for (za.co.neroland.neromaps.network.Payloads.RangeInfo r : all) {
            if (!r.dimension().equals(dim)) {
                continue;
            }
            int state = r == za.co.neroland.neromaps.client.Lifeline.active ? za.co.neroland.neromaps.client.Lifeline.state
                    : za.co.neroland.neromaps.engine.RangeGeometry.state(r.reach(), r.warn(), Double.NaN);
            int swatch = za.co.neroland.neromaps.engine.RangeGeometry.colour(state, r.argb(), seconds, s.animations());
            g.fill(x, y + 1, x + 8, y + 8, MapPalette.G_DARK);
            g.fill(x + 1, y + 2, x + 7, y + 7, swatch);
            g.text(font, legendLine(r), x + 12, y, MapPalette.TEXT);
            y += 11;
        }
        return legendTop;
    }

    private static String legendLine(za.co.neroland.neromaps.network.Payloads.RangeInfo r) {
        int state = r == za.co.neroland.neromaps.client.Lifeline.active ? za.co.neroland.neromaps.client.Lifeline.state
                : za.co.neroland.neromaps.engine.RangeGeometry.state(r.reach(), r.warn(), Double.NaN);
        return Component.translatable(za.co.neroland.neromaps.client.Lifeline.readoutKey(state),
                za.co.neroland.neromaps.client.Lifeline.label(r), r.reach()).getString();
    }

    private void mark(GuiGraphicsExtractor g, int wx, int wz, int[] uv, String label, double left, double top,
            float ppb, int mouseX, int mouseY) {
        int x = (int) Math.round((wx + 0.5 - left) * ppb);
        int y = (int) Math.round((wz + 0.5 - top) * ppb);
        if (x < -8 || y < -8 || x > width + 8 || y > height + 8) {
            return;
        }
        icon(g, x - 6, y - 6, 12, uv);
        if (Math.abs(mouseX - x) <= 6 && Math.abs(mouseY - y) <= 6) {
            hover = label;
        }
    }

    // --- floor plans ---------------------------------------------------------------------------------------------

    /** The structure (cluster of banded areas) under the view's centre this frame, or null. */
    private java.util.@Nullable List<za.co.neroland.neromaps.engine.FloorPlans.Room> floorCluster;
    private java.util.List<int[]> floorList = java.util.List.of();
    private String floorKey = "";
    /** The floor shown for {@link #floorCluster}: an index (bottom = 0) or -1 for all floors. */
    private int floorSelected = -1;
    /** Floors picked by hand on this screen, per structure; memory only, gone when the screen closes. */
    private final java.util.Map<String, Integer> floorPicks = new java.util.HashMap<>();
    private int floorBarX = -1;
    private int floorBarY;
    private int floorBarW;
    private static final int FLOOR_BTN = 14;

    /** Finds the structure under the view's centre and the floor to show for it. */
    private void floorState(String dim) {
        floorCluster = null;
        floorList = java.util.List.of();
        floorSelected = -1;
        java.util.List<za.co.neroland.neromaps.engine.FloorPlans.Room> rooms =
                za.co.neroland.neromaps.client.FloorPlanView.rooms(dim, true);
        if (rooms.isEmpty()) {
            return;
        }
        java.util.List<za.co.neroland.neromaps.engine.FloorPlans.Room> c =
                za.co.neroland.neromaps.engine.FloorPlans.clusterAt(rooms, camX, camZ);
        if (c == null || c.isEmpty()) {
            return;
        }
        floorCluster = c;
        floorList = za.co.neroland.neromaps.engine.FloorPlans.floors(c);
        String key = null;
        for (za.co.neroland.neromaps.engine.FloorPlans.Room r : c) {
            String k = r.layer() + "/" + r.key();
            if (key == null || k.compareTo(key) < 0) {
                key = k;
            }
        }
        floorKey = key == null ? "" : key;
        Integer picked = floorPicks.get(floorKey);
        if (picked != null) {
            floorSelected = Math.min(picked, floorList.size() - 1);
            return;
        }
        // not picked by hand: the player's own floor when they stand in this structure, else all floors
        za.co.neroland.neromaps.engine.FloorPlans.@Nullable Plan mine =
                za.co.neroland.neromaps.client.FloorPlanView.plan();
        if (dimension == 0 && mine != null && za.co.neroland.neromaps.client.FloorPlanView.indoor()
                && c.contains(mine.inside())) {
            floorSelected = za.co.neroland.neromaps.engine.FloorPlans.floorOfBand(floorList, mine.inside().minY(),
                    mine.inside().maxY());
        }
    }

    private Component floorLabel() {
        if (floorSelected < 0) {
            return Component.translatable("gui.neromaps.worldmap.floor.all");
        }
        int[] l = za.co.neroland.neromaps.engine.FloorPlans.label(floorSelected, floorList.size());
        return Component.translatable("gui.neromaps.worldmap.floor", l[0], l[1]);
    }

    /** The floor selector (down, label, up) above the cursor line while a structure is under the view's centre. */
    private void drawFloorBar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (floorCluster == null) {
            floorBarX = -1;
            return;
        }
        Component label = floorLabel();
        int labelW = Math.max(60, font.width(label) + 8);
        floorBarW = FLOOR_BTN * 2 + labelW;
        floorBarX = READOUT_X;
        floorBarY = readoutY() - 4 - FLOOR_BTN;
        int bg = (MapPalette.PANEL & 0xFFFFFF) | 0xC0000000;
        g.fill(floorBarX, floorBarY, floorBarX + floorBarW, floorBarY + FLOOR_BTN, bg);
        boolean overDown = mouseX >= floorBarX && mouseX < floorBarX + FLOOR_BTN && mouseY >= floorBarY
                && mouseY < floorBarY + FLOOR_BTN;
        int upX = floorBarX + floorBarW - FLOOR_BTN;
        boolean overUp = mouseX >= upX && mouseX < upX + FLOOR_BTN && mouseY >= floorBarY
                && mouseY < floorBarY + FLOOR_BTN;
        g.text(font, "\u25BC", floorBarX + 4, floorBarY + 3, overDown ? MapPalette.MAP_ACCENT_BRIGHT : MapPalette.TEXT);
        g.text(font, "\u25B2", upX + 4, floorBarY + 3, overUp ? MapPalette.MAP_ACCENT_BRIGHT : MapPalette.TEXT);
        g.text(font, label, floorBarX + FLOOR_BTN + (labelW - font.width(label)) / 2, floorBarY + 3, MapPalette.TEXT);
        if (overDown || overUp) {
            String tip = Component.translatable(overUp ? "gui.neromaps.worldmap.floor.up"
                    : "gui.neromaps.worldmap.floor.down").getString();
            g.fill(mouseX + 8, mouseY - 12, mouseX + 12 + font.width(tip), mouseY,
                    (MapPalette.PANEL & 0xFFFFFF) | 0xE0000000);
            g.text(font, tip, mouseX + 10, mouseY - 10, MapPalette.TEXT);
        }
    }

    /** A click on the floor selector: down or up through all floors, 1 .. n. True when it was on the selector. */
    private boolean floorClick(double mx, double my) {
        if (floorBarX < 0 || floorCluster == null || my < floorBarY || my >= floorBarY + FLOOR_BTN || mx < floorBarX
                || mx >= floorBarX + floorBarW) {
            return false;
        }
        int n = floorList.size();
        int steps = n + 1; // "all floors" (-1) then 0 .. n-1
        int at = floorSelected + 1;
        if (mx < floorBarX + FLOOR_BTN) {
            at = (at + steps - 1) % steps;
        } else if (mx >= floorBarX + floorBarW - FLOOR_BTN) {
            at = (at + 1) % steps;
        } else {
            return true;
        }
        floorSelected = at - 1;
        floorPicks.put(floorKey, floorSelected);
        return true;
    }

    private void area(GuiGraphicsExtractor g, za.co.neroland.neromaps.network.Payloads.LayerItem it, double left,
            double top, float ppb, boolean outlineOnly) {
        int border = it.border() == 0 ? 0xC0F2F5F8 : it.border();
        int fill = outlineOnly ? 0 : it.fill() == 0 ? 0x30F2F5F8 : it.fill();
        int[] c = it.coords();
        switch (it.shape()) {
            case 1 -> {
                if (c.length < 4) {
                    return;
                }
                rect(g, c[0], c[1], c[2] + 1, c[3] + 1, left, top, ppb, fill, border);
            }
            case 3 -> {
                for (int i = 0; i + 1 < c.length; i += 2) {
                    rect(g, c[i] * 16, c[i + 1] * 16, c[i] * 16 + 16, c[i + 1] * 16 + 16, left, top, ppb, fill,
                            outlineOnly ? border : 0);
                }
            }
            case 2 -> {
                if (c.length < 3) {
                    return;
                }
                int steps = 48;
                for (int i = 0; i < steps; i++) {
                    double a = Math.PI * 2 * i / steps;
                    int x = (int) Math.round((c[0] + Math.cos(a) * c[2] - left) * ppb);
                    int y = (int) Math.round((c[1] + Math.sin(a) * c[2] - top) * ppb);
                    g.fill(x, y, x + 2, y + 2, border);
                }
            }
            case 4 -> {
                int n = c.length / 2;
                for (int i = 0; i < n; i++) {
                    int ax = (int) Math.round((c[i * 2] - left) * ppb);
                    int az = (int) Math.round((c[i * 2 + 1] - top) * ppb);
                    int bx = (int) Math.round((c[((i + 1) % n) * 2] - left) * ppb);
                    int bz = (int) Math.round((c[((i + 1) % n) * 2 + 1] - top) * ppb);
                    int steps = Math.max(1, Math.max(Math.abs(bx - ax), Math.abs(bz - az)) / 2);
                    for (int k = 0; k <= steps; k++) {
                        int x = ax + (bx - ax) * k / steps;
                        int y = az + (bz - az) * k / steps;
                        g.fill(x, y, x + 1, y + 1, border);
                    }
                }
            }
            default -> { }
        }
    }

    private void rect(GuiGraphicsExtractor g, int x0, int z0, int x1, int z1, double left, double top, float ppb,
            int fill, int border) {
        int ax = (int) Math.round((x0 - left) * ppb);
        int az = (int) Math.round((z0 - top) * ppb);
        int bx = (int) Math.round((x1 - left) * ppb);
        int bz = (int) Math.round((z1 - top) * ppb);
        if (bx < 0 || bz < 0 || ax > width || az > height) {
            return;
        }
        if (fill != 0) {
            g.fill(ax, az, bx, bz, fill);
        }
        if (border != 0) {
            g.fill(ax, az, bx, az + 1, border);
            g.fill(ax, bz - 1, bx, bz, border);
            g.fill(ax, az, ax + 1, bz, border);
            g.fill(bx - 1, az, bx, bz, border);
        }
    }

    // --- server traffic: layer view and shared tiles ----------------------------------------------------------

    private long lastViewSent;
    private int sentMinX = Integer.MIN_VALUE;
    private int sentMinZ;
    private int sentMaxX;
    private int sentMaxZ;
    private long lastTileRequest;

    private void serverTraffic(double left, double top, float ppb, int lod, String dim) {
        ClientState st = ClientState.INSTANCE;
        if (!st.serverHasMod() || dimension != 0) {
            return;
        }
        long now = System.currentTimeMillis();
        int minX = (int) Math.floor(left);
        int minZ = (int) Math.floor(top);
        int maxX = (int) Math.ceil(left + width / ppb);
        int maxZ = (int) Math.ceil(top + height / ppb);
        if (now - lastViewSent > 1000 && (Math.abs(minX - sentMinX) > 64 || Math.abs(minZ - sentMinZ) > 64
                || Math.abs(maxX - sentMaxX) > 64 || Math.abs(maxZ - sentMaxZ) > 64)) {
            lastViewSent = now;
            sentMinX = minX;
            sentMinZ = minZ;
            sentMaxX = maxX;
            sentMaxZ = maxZ;
            za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(
                    new za.co.neroland.neromaps.network.Payloads.LayerView(dim, minX, minZ, maxX, maxZ, true));
        }
        if (showingPast()) {
            historyTraffic(left, top, ppb, lod, dim);
            return;
        }
        if (lod > za.co.neroland.neromaps.server.tiles.TileService.MAX_LOD || !st.hasSharedMap(dim)
                || now - lastTileRequest < 1000) {
            return;
        }
        lastTileRequest = now;
        MapStore store = viewed();
        int span = Tile.SIZE << lod;
        int tx0 = (int) Math.floor(left / span);
        int tz0 = (int) Math.floor(top / span);
        int tx1 = (int) Math.floor((left + width / ppb) / span);
        int tz1 = (int) Math.floor((top + height / ppb) / span);
        long[] keys = new long[za.co.neroland.neromaps.network.Payloads.MAX_TILE_REQUEST];
        long[] etags = new long[keys.length];
        int n = 0;
        for (int tz = tz0; tz <= tz1 && n < keys.length; tz++) {
            for (int tx = tx0; tx <= tx1 && n < keys.length; tx++) {
                if (store != null && store.request(lod, tx, tz) != null) {
                    continue;
                }
                keys[n] = TileKey.tile(lod, tx, tz);
                etags[n++] = st.sharedEtag(dim, lod, tx, tz);
            }
        }
        if (n > 0) {
            za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(
                    new za.co.neroland.neromaps.network.Payloads.TileRequest(dim, lod,
                            java.util.Arrays.copyOf(keys, n), java.util.Arrays.copyOf(etags, n)));
        }
    }

    private Component dimLabel() {
        return dimLabel(dimension);
    }

    private Component dimLabel(int index) {
        String id = dimensions.isEmpty() ? ClientMap.dimensionId() : dimensions.get(index);
        int c = id.indexOf(':');
        String path = c < 0 ? id : id.substring(c + 1);
        return Component.translatable("gui.neromaps.worldmap.dimension",
                Component.translatableWithFallback("gui.neromaps.dimension." + id.replace(':', '.'), path));
    }

    private Component followLabel() {
        return Component.translatable(follow ? "gui.neromaps.worldmap.follow.on"
                : "gui.neromaps.worldmap.follow.off");
    }

    private Component measureLabel() {
        return Component.translatable(measuring ? "gui.neromaps.worldmap.measure.on"
                : "gui.neromaps.worldmap.measure.off");
    }

    /** The current dimension first, then every other dimension cached for this server and world. */
    /**
     * Lists the dimensions again (on every layout) and keeps showing the one that was shown. Leaving for a sub-screen
     * (a sheet's Edit, a waypoint, the settings) closes another dimension's store in {@link #removed()}; it is opened
     * again here, so the map never comes back black. A dimension that is gone falls back to the player's own.
     */
    private void listDimensions() {
        String was = dimension > 0 && dimension < dimensions.size() ? dimensions.get(dimension) : null;
        dimensions.clear();
        dimensions.addAll(mappedDimensions());
        if (dimension == 0) {
            return;
        }
        int at = was == null ? -1 : dimensions.indexOf(was);
        if (at <= 0) {
            dimension = 0;
            closeForeign();
        } else {
            dimension = at;
            if (foreign == null) {
                openForeign(was);
            }
        }
    }

    /** Opens the store of another dimension {@code id} (best effort: nothing when the cache is not ready). */
    private void openForeign(String id) {
        closeForeign();
        Path world = ClientMap.worldDir();
        var cache = ClientMap.cache();
        var io = ClientMap.io();
        int c = id.indexOf(':');
        if (world != null && cache != null && io != null && c > 0) {
            foreign = new MapStore(cache, world.resolve(id.substring(0, c)).resolve(id.substring(c + 1)), io, 64);
        }
    }

    private void closeForeign() {
        MapStore f = foreign;
        if (f != null) {
            f.close();
        }
        foreign = null;
    }

    /**
     * The dimensions the world map can show: the player's own first, then every other one this client has a map
     * cache for (best effort; read from the cache folder).
     */
    public static List<String> mappedDimensions() {
        List<String> out = new ArrayList<>();
        String current = ClientMap.dimensionId();
        out.add(current);
        Path world = ClientMap.worldDir();
        if (world == null || !Files.isDirectory(world)) {
            return out;
        }
        try (Stream<Path> ns = Files.list(world)) {
            for (Path n : (Iterable<Path>) ns::iterator) {
                if (!Files.isDirectory(n)) {
                    continue;
                }
                try (Stream<Path> ps = Files.list(n)) {
                    for (Path p : (Iterable<Path>) ps::iterator) {
                        String id = n.getFileName() + ":" + p.getFileName();
                        if (Files.isDirectory(p) && !id.equals(za.co.neroland.neromaps.cache.TileDiskCache.safe(
                                current.substring(0, Math.max(0, current.indexOf(':')))) + ":"
                                + za.co.neroland.neromaps.cache.TileDiskCache.safe(current.substring(current.indexOf(':') + 1)))) {
                            out.add(id);
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            // listing is best effort
        }
        return out;
    }

    /** True when the world map can show {@code id} (one of {@link #mappedDimensions()}). */
    public static boolean canShow(List<String> mapped, String id) {
        for (String d : mapped) {
            if (WorldMapAlerts.sameDimension(id, d)) {
                return true;
            }
        }
        return false;
    }

    private void cycleDimension() {
        if (dimensions.size() < 2) {
            return;
        }
        selectDimension((dimension + 1) % dimensions.size());
    }

    /** Shows dimension {@code index} of {@link #dimensions} (0 = the player's own). */
    private void selectDimension(int index) {
        if (index < 0 || index >= Math.max(1, dimensions.size()) || index == dimension) {
            return;
        }
        dimension = index;
        card.close();
        closeForeign();
        if (dimension > 0) {
            openForeign(dimensions.get(dimension));
            follow = false;
            if (followButton != null) {
                followButton.setMessage(followLabel());
            }
        }
        WorldMapTextures t = textures;
        if (t != null) {
            t.close();
        }
        textures = new WorldMapTextures(64);
        if (dimButton != null) {
            dimButton.setMessage(dimLabel());
        }
        ClientState.INSTANCE.history().view("", za.co.neroland.neromaps.client.ClientHistory.LIVE);
        closeHistoryTextures();
        rebuildWidgets(); // the time slider is for the player's own dimension only
    }

    private @Nullable MapStore viewed() {
        return dimension == 0 ? ClientMap.store() : foreign;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        inkTools.cancel();
        fieldTextures.close();
        card.close();
        if (ClientState.INSTANCE.serverHasMod() && sentMinX != Integer.MIN_VALUE) {
            za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(
                    new za.co.neroland.neromaps.network.Payloads.LayerView(ClientMap.dimensionId(), 0, 0, 0, 0, false));
        }
        WorldMapTextures t = textures;
        if (t != null) {
            t.close();
        }
        textures = null;
        // history is held for the open screen only: back to now, tiles and textures released
        ClientState.INSTANCE.history().view("", za.co.neroland.neromaps.client.ClientHistory.LIVE);
        closeHistoryTextures();
        closeForeign(); // reopened by init() when the screen comes back (listDimensions)
    }

    // --- drawing ------------------------------------------------------------------------------------------

    private float ppb() {
        return ZOOMS[zoom];
    }

    private int lod() {
        float p = ppb();
        int l = 0;
        while (l < TileLod.MAX_LOD && p * (1 << l) < 1f) {
            l++;
        }
        return l;
    }

    private void drawMap(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        drawMapContent(g, mouseX, mouseY);
        drawChrome(g);
    }

    /** Left edge of the cursor readout's plate (and the floor selector above it), inside the frame's corner clamp. */
    private static final int READOUT_X = 10;

    /** Top of the cursor readout's plate, inset above the frame's bottom edge. */
    private int readoutY() {
        return height - 8 - za.co.neroland.neromaps.client.NeroChrome.TITLE_H;
    }

    /** The newest alert arrival counted, and when the conduit's ripple last started (client clock, seconds). */
    private int lastArrivals = Integer.MIN_VALUE;
    private double rippleStart = -1e9;

    /**
     * The Neroland frame round the map, calmer than the minimap's: the hull bezel at the viewport's edge with its four
     * clamps, the conduit with its travelling pulse along the top edge only, and the title plate under the toolbar.
     * The only reaction is the alert ripple on the conduit. Drawn under every control; no hit box moves.
     */
    private void drawChrome(GuiGraphicsExtractor g) {
        MinimapSettings s = ClientMap.SETTINGS;
        boolean animate = s.animations();
        double seconds = za.co.neroland.neromaps.engine.FlowGeometry.seconds(System.nanoTime());
        int arrivals = ClientState.INSTANCE.extras().arrivals();
        if (arrivals != lastArrivals) {
            if (lastArrivals != Integer.MIN_VALUE && s.frameReactions
                    && seconds - rippleStart >= za.co.neroland.neromaps.engine.NeroFrame.RIPPLE_SECONDS) {
                rippleStart = seconds;
            }
            lastArrivals = arrivals;
        }
        int right = mapRight();
        // everything outside the map area is hull: the column beside an open panel, then the top bar over all of it
        if (right < width) {
            g.fill(right, topH, width, height, za.co.neroland.neromaps.engine.NeroPalette.VOID);
        }
        g.fill(0, 0, width, topH, (za.co.neroland.neromaps.engine.NeroPalette.SURFACE & 0xFFFFFF) | 0xF0000000);
        g.fill(0, topH - 1, width, topH, za.co.neroland.neromaps.engine.NeroPalette.STARSTEEL);
        za.co.neroland.neromaps.client.NeroChrome.bezel(g, 0, topH, right, height);
        za.co.neroland.neromaps.client.NeroChrome.conduitTop(g, 4, right - 4, topH + 3, seconds, animate,
                animate ? za.co.neroland.neromaps.engine.NeroFrame.rippleLevel(seconds, rippleStart) : 0);
        za.co.neroland.neromaps.client.NeroChrome.clamps(g, 0, topH, right, height,
                za.co.neroland.neromaps.engine.NeroPalette.CORE);
        drawTitle(g);
        drawPanelPlate(g);
        drawFieldPlates(g);
    }

    /**
     * The "NEROMAPS <dimension>" plate in the top bar after the toolbar buttons: whole when it fits, the title alone
     * when only that fits, else left out.
     */
    private void drawTitle(GuiGraphicsExtractor g) {
        String title = Component.translatable("gui.neromaps.frame.title").getString();
        String sub = dimName(dimension).getString();
        int room = titleLimit - titleX;
        int full = font.width(title) + 6 + font.width(sub) + 10;
        if (full <= room) {
            za.co.neroland.neromaps.client.NeroChrome.titlePlate(g, font, titleX, titleY, title, sub);
        } else if (font.width(title) + 10 <= room) {
            int subRoom = room - font.width(title) - 16;
            String cut = subRoom >= font.width("W...") ? fit(sub, subRoom) : "";
            za.co.neroland.neromaps.client.NeroChrome.titlePlate(g, font, titleX, titleY, title, cut);
        }
    }

    /** A dimension's name alone (the dimension button adds "Map:"). */
    private Component dimName(int index) {
        String id = dimensions.isEmpty() ? ClientMap.dimensionId() : dimensions.get(index);
        int c = id.indexOf(':');
        String path = c < 0 ? id : id.substring(c + 1);
        return Component.translatableWithFallback("gui.neromaps.dimension." + id.replace(':', '.'), path);
    }

    private void drawMapContent(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        g.fill(0, 0, width, height, MapPalette.VOID);
        LocalPlayer player = Minecraft.getInstance().player;
        if (follow && player != null && dimension == 0) {
            camX = player.getX();
            camZ = player.getZ();
        }
        float ppb = ppb();
        double left = camX - width / 2.0 / ppb;
        double top = camZ - height / 2.0 / ppb;
        MapStore store = viewed();
        WorldMapTextures tex = textures;
        if (store == null || tex == null) {
            drawPlayer(g, player, left, top, ppb);
            return;
        }
        tex.beginFrame();
        MinimapSettings s = ClientMap.SETTINGS;
        boolean overlays = ClientMap.overlaysAllowed();
        raster.set(s.effectiveStyle(), s.chunkBorders && overlays, s.grid && overlays, 63);
        int rasterVersion = raster.version * 31 + ColourTables.current().version();
        boolean past = showingPast();
        if (past && zoom < HISTORY_MIN_ZOOM) {
            zoom = HISTORY_MIN_ZOOM;
            ppb = ppb();
            left = camX - width / 2.0 / ppb;
            top = camZ - height / 2.0 / ppb;
        }
        za.co.neroland.neromaps.client.ClientHistory hist = ClientState.INSTANCE.history();
        WorldMapTextures htex = null;
        if (past) {
            htex = historyTextures;
            if (htex == null) {
                htex = new WorldMapTextures(za.co.neroland.neromaps.client.ClientHistory.MAX_TILES);
                historyTextures = htex;
            }
            htex.beginFrame();
        }
        int lod = lod();
        int span = Tile.SIZE << lod; // blocks per tile
        int tilePx = Math.round(span * ppb);
        int tx0 = (int) Math.floor(left / span);
        int tz0 = (int) Math.floor(top / span);
        int tx1 = (int) Math.floor((left + width / ppb) / span);
        int tz1 = (int) Math.floor((top + height / ppb) / span);
        int ox = (int) Math.floor((tx0 * (double) span - left) * ppb);
        int oy = (int) Math.floor((tz0 * (double) span - top) * ppb);
        for (int tz = tz0; tz <= tz1; tz++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                int x = ox + (tx - tx0) * tilePx;
                int y = oy + (tz - tz0) * tilePx;
                if (htex != null) {
                    // a past day: only the server's history for it, never this client's cache (memory only)
                    Tile ht = hist.tile(lod, tx, tz);
                    if (ht != null) {
                        MapTexture mt = htex.texture(TileKey.tile(lod, tx, tz), ht, hist::tile, ColourTables.current(),
                                raster, rasterVersion);
                        if (mt != null) {
                            blit(g, mt.id, x, y, tilePx, tilePx, Tile.SIZE);
                        }
                    }
                    g.fill(x, y, x + tilePx, y + 1, 0x0F7C8CFF);
                    g.fill(x, y, x + 1, y + tilePx, 0x0F7C8CFF);
                    continue;
                }
                Tile t = store.request(lod, tx, tz);
                if (t == null && dimension == 0) {
                    t = ClientState.INSTANCE.sharedTile(ClientMap.dimensionId(), lod, tx, tz);
                }
                if (t != null) {
                    MapTexture mt = tex.texture(TileKey.tile(lod, tx, tz), t, store, ColourTables.current(), raster,
                            rasterVersion);
                    if (mt != null) {
                        blit(g, mt.id, x, y, tilePx, tilePx, Tile.SIZE);
                    }
                }
                // the survey grid over everything (6 % accent)
                g.fill(x, y, x + tilePx, y + 1, 0x0F7C8CFF);
                g.fill(x, y, x + 1, y + tilePx, 0x0F7C8CFF);
            }
        }
        String dimId = dimensions.isEmpty() ? ClientMap.dimensionId() : dimensions.get(dimension);
        drawField(g, left, top, ppb, dimId);
        overlays(g, left, top, ppb, dimId, mouseX, mouseY);
        serverTraffic(left, top, ppb, lod, dimId);
        // measure line
        if (!Double.isNaN(measureAx)) {
            double bx = Double.isNaN(measureBx) ? worldX(mouseX) : measureBx;
            double bz = Double.isNaN(measureBx) ? worldZ(mouseY) : measureBz;
            int ax = (int) Math.round((measureAx - left) * ppb);
            int az = (int) Math.round((measureAz - top) * ppb);
            int ex = (int) Math.round((bx - left) * ppb);
            int ez = (int) Math.round((bz - top) * ppb);
            int steps = Math.max(1, Math.max(Math.abs(ex - ax), Math.abs(ez - az)) / 2);
            for (int i = 0; i <= steps; i++) {
                int x = ax + (ex - ax) * i / steps;
                int y = az + (ez - az) * i / steps;
                g.fill(x, y, x + 1, y + 1, MapPalette.M_YELLOW);
            }
            double d = Math.sqrt((bx - measureAx) * (bx - measureAx) + (bz - measureAz) * (bz - measureAz));
            g.text(font, Component.translatable("gui.neromaps.worldmap.measure_result", (long) Math.floor(d)).getString(),
                    ex + 6, ez - 4, MapPalette.TEXT);
        }
        // the player last, so no layer, marker or line is ever drawn over it
        drawPlayer(g, player, left, top, ppb);
        // an open marker card's panel, under its buttons (its text is drawn over them in drawOverlay)
        if (card.follow(ClientState.INSTANCE, dimId)) {
            rebuildWidgets(); // its action buttons go with it
        }
        if (card.isOpen()) {
            card.layout(topH, mapRight(), height - 16);
            card.drawBackground(g);
        }
    }

    /**
     * The player's own marker, always shown when the map is of their dimension: the prism with a facing dot, or,
     * once the view has been panned away from them, a marker pinned to the nearest screen edge in their direction
     * so they can always find themselves.
     */
    private void drawPlayer(GuiGraphicsExtractor g, @Nullable LocalPlayer player, double left, double top, float ppb) {
        if (player == null || dimension != 0) {
            return;
        }
        int px = (int) Math.round((player.getX() - left) * ppb);
        int pz = (int) Math.round((player.getZ() - top) * ppb);
        int margin = 8;
        int maxX = Math.max(margin, mapRight() - margin);
        int minZ = topH + margin;
        int maxZ = Math.max(minZ, height - 16 - margin);
        if (px < margin || pz < minZ || px > maxX || pz > maxZ) {
            // off screen: pin to the edge along the line from the centre of the view
            double cx = (margin + maxX) / 2.0;
            double cz = (minZ + maxZ) / 2.0;
            double dx = px - cx;
            double dz = pz - cz;
            double k = Math.min(dx == 0 ? Double.MAX_VALUE : (maxX - cx) / Math.abs(dx),
                    dz == 0 ? Double.MAX_VALUE : (maxZ - cz) / Math.abs(dz));
            int ex = (int) Math.round(cx + dx * k);
            int ez = (int) Math.round(cz + dz * k);
            g.fill(ex - 6, ez - 6, ex + 7, ez + 7, 0xFF1A1D22);
            blit(g, PRISM, ex - 5, ez - 6, 11, 11, 11);
            double len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
            int tx = ex + (int) Math.round(dx / len * 9);
            int tz = ez + (int) Math.round(dz / len * 9);
            g.fill(tx - 1, tz - 1, tx + 2, tz + 2, MapPalette.MAP_ACCENT_BRIGHT);
            return;
        }
        blit(g, PRISM, px - 5, pz - 6, 11, 11, 11);
        double a = Math.toRadians(player.getYRot());
        int nx = px + (int) Math.round(-Math.sin(a) * 9);
        int nz = pz + (int) Math.round(Math.cos(a) * 9);
        g.fill(nx - 1, nz - 1, nx + 2, nz + 2, MapPalette.MAP_ACCENT_BRIGHT);
    }

    private void drawOverlay(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int hv = ClientState.INSTANCE.history().version();
        if (hv != lastHistoryVersion) {
            lastHistoryVersion = hv;
            rebuildWidgets(); // dates arrived, or time-lapse went off: the slider follows
        }
        drawHistoryBanner(g);
        if (chartShown != (StarChartScreen.offered() || StarChartScreen.locked())) {
            rebuildWidgets(); // the chart's answer arrived: its button follows
        }
        int fieldCount = fieldsOffered() ? ClientState.INSTANCE.extras().fields().size() : 0;
        if (fieldCount != lastFieldCount) {
            lastFieldCount = fieldCount;
            if (panel == Panel.LAYERS) {
                rebuildWidgets(); // the field catalogue arrived or changed: the Fields section follows
            }
        }
        int v = ClientState.INSTANCE.version();
        int iv = ClientState.INSTANCE.ink().version();
        if (v != lastStateVersion || iv != lastInkVersion) {
            boolean inkOnly = v == lastStateVersion;
            lastStateVersion = v;
            lastInkVersion = iv;
            if (panel != Panel.NONE && (!inkOnly || panel == Panel.INK)) {
                rebuildWidgets();
            }
        }
        int ev = ClientState.INSTANCE.extras().alertsVersion();
        if (ev != lastExtrasVersion) {
            lastExtrasVersion = ev;
            if (panel == Panel.ALERTS || card.isOpen()) {
                rebuildWidgets(); // the alert list changed, or the card's answer arrived: its buttons follow
            }
        }
        drawOpenTab(g);
        confirmLabels();
        controls.draw(g, font, mouseX, mouseY);
        drawPanel(g);
        drawFloorBar(g, mouseX, mouseY);
        drawFieldLegend(g, drawLegend(g) - 4, mouseX, mouseY);
        card.drawText(g, font);
        if (zoom == 0 && !showingPast() && StarChartScreen.offered()) {
            String hint = Component.translatable("gui.neromaps.worldmap.star_chart.hint").getString();
            int hx = (mapRight() - font.width(hint)) / 2;
            za.co.neroland.neromaps.client.NeroChrome.plate(g, hx - 5, readoutY(), font.width(hint) + 10,
                    za.co.neroland.neromaps.client.NeroChrome.TITLE_H, false);
            g.text(font, hint, hx, readoutY() + 2, MapPalette.TEXT_SECONDARY);
        }
        // the cursor readout: a plate inset inside the frame's bottom-left corner, clear of the bezel and its clamp
        int bx = (int) Math.floor(worldX(mouseX));
        int bz = (int) Math.floor(worldZ(mouseY));
        String line = Component.translatable("gui.neromaps.worldmap.cursor", bx, bz).getString();
        za.co.neroland.neromaps.client.NeroChrome.plate(g, READOUT_X, readoutY(), font.width(line) + 10,
                za.co.neroland.neromaps.client.NeroChrome.TITLE_H, false);
        g.text(font, line, READOUT_X + 5, readoutY() + 2, MapPalette.TEXT);
        drawPanelHint(g, mouseX, mouseY);
        controls.drawHint(g, font, mouseX, mouseY, width, height);
        PerfCounters.textureBytes = Math.max(0, PerfCounters.textureBytes);
    }

    private double worldX(double mouseX) {
        return camX + (mouseX - width / 2.0) / ppb();
    }

    private double worldZ(double mouseY) {
        return camZ + (mouseY - height / 2.0) / ppb();
    }

    private static void blit(GuiGraphicsExtractor g, Identifier id, int x, int y, int w, int h, int tex) {
        //? if >=1.21.2 {
        //? if >=26.4 {
        g.blit(GuiPipeline.TEXTURED, id, x, y, 0f, 0f, w, h, tex, tex, tex, tex);
        //?} else {
        /*g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, w, h, tex, tex, tex, tex);
        *///?}
        //?} else {
        /*g.blit(id, x, y, w, h, 0f, 0f, tex, tex, tex, tex);
        *///?}
    }

    //? if >=26.1 {
    //? if >=26.4 {
    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
    //?} else {
    /*@Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    *///?}
        drawMap(g, mouseX, mouseY);
    }

    //? if >=26.4 {
    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
    //?} else {
    /*@Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    *///?}
        //? if >=26.4 {
        super.extractRenderState(g);
        //?} else {
        /*super.extractRenderState(g, mouseX, mouseY, partialTick);
        *///?}
        drawOverlay(g, mouseX, mouseY);
    }
    //?} else if >=1.20.2 {
    /*@Override
    public void renderBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        drawMap(g, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        drawOverlay(g, mouseX, mouseY);
    }
    *///?} else {
    /*@Override
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        drawMap(g, mouseX, mouseY);
        super.render(g, mouseX, mouseY, partialTick);
        drawOverlay(g, mouseX, mouseY);
    }
    *///?}

    // --- input --------------------------------------------------------------------------------------------

    // Mouse buttons are compared by name, never by number: 26.3 renumbered them (left 0 -> 1, right 1 -> 3), which
    // made a left click open the new-waypoint screen instead of starting a pan.
    private static final int LEFT = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
    private static final int RIGHT = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
    private static final int MIDDLE = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_MIDDLE;
    /** The button the current pan drag started with (left, or right / middle while an ink tool is active). */
    private int panButton = LEFT;

    /** A button came up: ends a pan with that button, or the pen stroke being drawn. */
    private void release(double mx, double my, int button) {
        if (button == panButton) {
            dragging = false;
        }
        if (button == LEFT) {
            inkTools.release(viewedDim(), ppb());
        }
    }

    /** Enter closes a zone being drawn, Escape drops it; true when the key was used. */
    private boolean inkKey(int key) {
        if (key == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN
                || key == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER) {
            return inkTools.confirm(viewedDim());
        }
        if (key == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE && inkTools.zoneInProgress()) {
            inkTools.cancel();
            return true;
        }
        return false;
    }

    private boolean click(double mx, double my, int button) {
        if (card.isOpen()) {
            if (!card.contains(mx, my)) {
                card.close(); // a click away closes the card and does nothing else
                rebuildWidgets();
            }
            return true;
        }
        if (button == LEFT && floorClick(mx, my)) {
            return true;
        }
        if (my < topH) {
            return false; // the top bar is not map
        }
        boolean onMap = panel == Panel.NONE || mx < panelX() - 4;
        if (inkTools.active() && onMap) {
            if (button == RIGHT && inkTools.removeAt(viewedDim(), worldX(mx), worldZ(my), ppb())) {
                return true; // a right click on an item of the selected sheet removes it
            }
            if (button == RIGHT || button == MIDDLE) {
                // with an ink tool selected the left button draws, so the other buttons pan
                dragging = true;
                panButton = button;
                return true;
            }
            if (button == LEFT) {
                inkTools.press(this, viewedDim(), worldX(mx), worldZ(my), ppb());
                return true;
            }
        }
        if (button == RIGHT && (panel == Panel.NONE || mx < panelX() - 4)) {
            int wx = (int) Math.floor(worldX(mx));
            int wz = (int) Math.floor(worldZ(my));
            LocalPlayer p = Minecraft.getInstance().player;
            int wy = p == null ? 64 : p.getBlockY();
            MapStore st = viewed();
            Tile t = st == null ? null : st.get(0, wx >> 8, wz >> 8);
            if (t != null && t.present(Tile.index(wx & 255, wz & 255))) {
                wy = t.height[Tile.index(wx & 255, wz & 255)] + 1;
            }
            newWaypointAt(wx, wy, wz);
            return true;
        }
        if (button == MIDDLE && onMap && dimension == 0) {
            pingAt(mx, my);
            return true;
        }
        if (button != LEFT) {
            return false;
        }
        if (panel != Panel.NONE && mx >= panelX() - 4) {
            return false; // the side panel is not map either
        }
        if (!measuring && (panel == Panel.NONE || mx < panelX() - 4)) {
            String dim = dimensions.isEmpty() ? ClientMap.dimensionId() : dimensions.get(dimension);
            za.co.neroland.neromaps.store.Waypoint hit = null;
            boolean temp = false;
            double best = 7 * 7;
            for (za.co.neroland.neromaps.store.Waypoint w : ClientState.INSTANCE.own()) {
                double d = markerDistSq(w, dim, mx, my);
                if (d < best) {
                    best = d;
                    hit = w;
                    temp = false;
                }
            }
            for (za.co.neroland.neromaps.store.Waypoint w : ClientState.INSTANCE.temporary()) {
                double d = markerDistSq(w, dim, mx, my);
                if (d < best) {
                    best = d;
                    hit = w;
                    temp = true;
                }
            }
            if (hit != null) {
                edit(hit, temp);
                return true;
            }
            if (openCard(dim, mx, my)) {
                return true;
            }
        }
        if (measuring) {
            if (Double.isNaN(measureAx) || !Double.isNaN(measureBx)) {
                measureAx = worldX(mx);
                measureAz = worldZ(my);
                measureBx = Double.NaN;
            } else {
                measureBx = worldX(mx);
                measureBz = worldZ(my);
            }
            return true;
        }
        dragging = true;
        panButton = LEFT;
        return true;
    }

    /** Escape closes an open marker card (and only the card); true when it did. */
    private boolean cardKey(int key) {
        if (key == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE && card.isOpen()) {
            card.close();
            rebuildWidgets();
            return true;
        }
        return false;
    }

    /** Middle click: pings the clicked spot (the player's own dimension only; the server checks it again). */
    private void pingAt(double mx, double my) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !za.co.neroland.neromaps.client.ClientPings.available(p)) {
            return;
        }
        int wx = (int) Math.floor(worldX(mx));
        int wz = (int) Math.floor(worldZ(my));
        int wy = p.getBlockY();
        MapStore st = viewed();
        Tile t = st == null ? null : st.get(0, wx >> 8, wz >> 8);
        if (t != null && t.present(Tile.index(wx & 255, wz & 255))) {
            wy = t.height[Tile.index(wx & 255, wz & 255)] + 1;
        }
        za.co.neroland.neromaps.client.ClientPings.send(p, ClientMap.dimensionId(), wx, wy, wz);
    }

    /** True when the server offers cards and the item has one. */
    private static boolean cardsOn(za.co.neroland.neromaps.network.Payloads.LayerItem it) {
        ClientState st = ClientState.INSTANCE;
        return it.card() && st.extras().serverProtocol() >= 2
                && st.allows(za.co.neroland.neromaps.policy.PolicySnapshot.Feature.MARKER_CARDS);
    }

    /** A layer item's name as the map shows it. */
    private static String itemLabel(za.co.neroland.neromaps.network.Payloads.LayerItem it,
            za.co.neroland.neromaps.network.Payloads.LayerInfo info) {
        return it.label().isEmpty() ? Component.translatable(info.titleKey()).getString()
                : it.literal() ? it.label() : Component.translatable(it.label(), it.args().toArray()).getString();
    }

    /** Left click on a shown marker that has a card: opens it at the click. */
    private boolean openCard(String dim, double mx, double my) {
        ClientState st = ClientState.INSTANCE;
        MinimapSettings s = ClientMap.SETTINGS;
        za.co.neroland.neromaps.network.Payloads.LayerItem best = null;
        double bestD = 7 * 7;
        for (za.co.neroland.neromaps.network.Payloads.LayerItem it : st.items(dim).values()) {
            za.co.neroland.neromaps.network.Payloads.LayerInfo info = st.catalogue().get(it.layer());
            if (it.shape() != 0 || !cardsOn(it) || info == null || !s.layerOnWorld(it.layer(), info.defaultVisible())) {
                continue;
            }
            double sx = (it.x() + 0.5 - camX) * ppb() + width / 2.0;
            double sy = (it.z() + 0.5 - camZ) * ppb() + height / 2.0;
            double d = (sx - mx) * (sx - mx) + (sy - my) * (sy - my);
            if (d < bestD) {
                bestD = d;
                best = it;
            }
        }
        if (best == null) {
            return false;
        }
        za.co.neroland.neromaps.network.Payloads.LayerInfo info = st.catalogue().get(best.layer());
        card.open(best, dim, info == null ? best.id() : itemLabel(best, info), (int) mx, (int) my);
        rebuildWidgets();
        return true;
    }

    /** Squared screen distance from the cursor to a waypoint's marker, or infinity in another dimension. */
    private double markerDistSq(za.co.neroland.neromaps.store.Waypoint w, String dim, double mx, double my) {
        if (!w.dimension().equals(dim)) {
            return Double.POSITIVE_INFINITY;
        }
        double sx = (w.x() + 0.5 - camX) * ppb() + width / 2.0;
        double sy = (w.z() + 0.5 - camZ) * ppb() + height / 2.0;
        return (sx - mx) * (sx - mx) + (sy - my) * (sy - my);
    }

    @Override
    public void tick() {
        super.tick();
        String pending = pendingDimension;
        if (pending != null) {
            pendingDimension = null;
            int index = dimensionIndex(pending);
            if (index > 0) {
                goTo(index, 0, 0);
            }
        }
        MapStore other = foreign;
        if (other != null) {
            // another dimension's store is this screen's alone: nothing else installs its loaded tiles
            other.tick((int) Math.floor(camX) >> 8, (int) Math.floor(camZ) >> 8);
        }
        if (searchChanged) {
            searchChanged = false;
            rebuildWidgets();
            net.minecraft.client.gui.components.EditBox box = searchBox;
            if (box != null) {
                setFocused(box);
                box.setFocused(true);
            }
        }
    }

    private void drag(int button, double dx, double dy) {
        if (!dragging || button != panButton) {
            return;
        }
        follow = false;
        if (followButton != null) {
            followButton.setMessage(followLabel());
        }
        camX -= dx / ppb();
        camZ -= dy / ppb();
    }

    //? if >=1.21.9 {
    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        return click(event.x(), event.y(), event.button());
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        release(event.x(), event.y(), event.button());
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        if (dragging) {
            drag(event.button(), dx, dy);
            return true;
        }
        if (event.button() == LEFT && inkTools.active()) {
            inkTools.dragTo(viewedDim(), worldX(event.x()), worldZ(event.y()), ppb());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (searchBox != null && searchBox.isFocused()) {
            return super.keyPressed(event); // typing in the search field never closes the map
        }
        if (cardKey(event.key()) || inkKey(event.key())) {
            return true;
        }
        if (MapKeys.WORLD_MAP.matches(event)) {
            onClose();
            return true;
        }
        if (MapKeys.STAR_CHART.matches(event) && StarChartScreen.allowed()) {
            openStarChart();
            return true;
        }
        return super.keyPressed(event);
    }
    //?} else {
    /*@Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) {
            return true;
        }
        return click(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        release(mx, my, button);
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            drag(button, dx, dy);
            return true;
        }
        if (button == LEFT && inkTools.active()) {
            inkTools.dragTo(viewedDim(), worldX(mx), worldZ(my), ppb());
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (searchBox != null && searchBox.isFocused()) {
            return super.keyPressed(key, scan, modifiers); // typing in the search field never closes the map
        }
        if (cardKey(key) || inkKey(key)) {
            return true;
        }
        if (MapKeys.WORLD_MAP.matches(key, scan)) {
            onClose();
            return true;
        }
        if (MapKeys.STAR_CHART.matches(key, scan) && StarChartScreen.allowed()) {
            openStarChart();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
    *///?}

    @Override
    //? if >=1.20.2 {
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
    //?} else {
    /*public boolean mouseScrolled(double mx, double my, double scrollY) {
    *///?}
        if (scrollY < 0 && zoom == 0 && !showingPast() && StarChartScreen.offered()) {
            openStarChart(); // one step past the widest zoom
            return true;
        }
        double wx = worldX(mx);
        double wz = worldZ(my);
        int next = Math.max(showingPast() ? HISTORY_MIN_ZOOM : 0,
                Math.min(ZOOMS.length - 1, zoom + (scrollY > 0 ? 1 : scrollY < 0 ? -1 : 0)));
        if (next != zoom) {
            zoom = next;
            // keep the block under the cursor in place
            camX = wx - (mx - width / 2.0) / ppb();
            camZ = wz - (my - height / 2.0) / ppb();
            follow = false;
            if (followButton != null) {
                followButton.setMessage(followLabel());
            }
        }
        return true;
    }
}

package za.co.neroland.neromaps.client.hud;

//? if >=26.1 {
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
//?} else if >=1.21.6 {
/*import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiRenderState;
*///?}
import java.io.InputStream;
import java.util.Optional;

import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.NeroMapsCommon;
import za.co.neroland.neromaps.client.ClientMap;
import za.co.neroland.neromaps.client.ColourTables;
import za.co.neroland.neromaps.client.Lifeline;
import za.co.neroland.neromaps.client.Readouts;
import za.co.neroland.neromaps.client.texture.MapTexture;
import za.co.neroland.neromaps.colour.MapPalette;
import za.co.neroland.neromaps.colour.MapRasterizer;
import za.co.neroland.neromaps.colour.MapStyle;
import za.co.neroland.neromaps.colour.RasterOptions;
import za.co.neroland.neromaps.colour.TileLookup;
import za.co.neroland.neromaps.engine.AlertGeometry;
import za.co.neroland.neromaps.engine.Clipmap;
import za.co.neroland.neromaps.engine.FlowGeometry;
import za.co.neroland.neromaps.engine.MapStore;
import za.co.neroland.neromaps.engine.MinimapFrame;
import za.co.neroland.neromaps.engine.MinimapLayout;
import za.co.neroland.neromaps.engine.NeroFrame;
import za.co.neroland.neromaps.engine.RangeGeometry;
import za.co.neroland.neromaps.engine.Sprites;
import za.co.neroland.neromaps.perf.AllocationMeter;
import za.co.neroland.neromaps.perf.PerfCounters;
import za.co.neroland.neromaps.settings.MinimapSettings;
import za.co.neroland.neromaps.tile.Tile;
import za.co.neroland.neromaps.tile.TileKey;

/**
 * The minimap HUD layer each loader registers. Per frame: at most one upload batch (nearest dirty chunk patches,
 * up to the upload budget), the preallocated CPU path in {@link MinimapFrame}, then one surface batch and one
 * overlay batch. NeroMaps code allocates nothing here in steady state; the readout text and the
 * perf overlay are drawn by vanilla's text renderer.
 *
 * <p>Draw path per line: 26.x and 1.21.6 - 1.21.11 submit two reusable {@link MinimapGuiState}s
 * (the latter through the accessor mixin, falling back to a square blit if the mixin is missing); 1.21.2 - 1.21.5
 * stream into {@code drawSpecial}'s buffer source; 1.21.1 draws immediately through the {@code Tesselator}.
 */
public final class MinimapHud {

    /** Visible span (blocks) above which the clipmap grows from 256 to 512. */
    public static final int SPAN_512 = 224;

    private static final MinimapFrame FRAME = new MinimapFrame();
    private static final MinimapLayout LAYOUT = new MinimapLayout();
    private static final RasterOptions RASTER = new RasterOptions();
    private static final int[] PATCH = new int[256];
    private static final Revisions REVISIONS = new Revisions();
    private static @Nullable Clipmap clipmap;
    private static @Nullable MapTexture terrain;
    private static @Nullable MapTexture sprites;
    private static int lastChunkX = Integer.MIN_VALUE;
    private static int lastChunkZ;
    private static int lastRasterVersion = -1;
    private static long lastTick = -1;

    //? if >=1.21.6 {
    private static final MinimapGuiState SURFACE = new MinimapGuiState();
    private static final MinimapGuiState OVERLAY = new MinimapGuiState();
    //?}

    private MinimapHud() {
    }

    /** Forces a full refill (dimension, cave slice or table change). */
    public static void reset() {
        Clipmap c = clipmap;
        if (c != null) {
            c.invalidate();
        }
        lastChunkX = Integer.MIN_VALUE;
    }

    /** Chunks across the current window. */
    public static int windowChunks() {
        Clipmap c = clipmap;
        return c == null ? 16 : c.slots;
    }

    private static boolean previewing;
    private static int previewX;
    private static int previewY;

    /**
     * The settings screen's live preview: the real minimap, with every current setting, drawn with its frame's
     * top-left at {@code (x, y)} instead of its anchor. Render thread only.
     */
    public static void preview(GuiGraphicsExtractor g, int x, int y) {
        previewing = true;
        previewX = x;
        previewY = y;
        try {
            render(g);
        } finally {
            previewing = false;
        }
    }

    /** HUD layer body. Render thread only. */
    public static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (!previewing) {
            WaypointHud.render(g);
            if (ClientMap.screen(mc) instanceof za.co.neroland.neromaps.client.screen.MapSettingsScreen) {
                return; // the settings screen draws the minimap itself, in its preview well
            }
        }
        LocalPlayer player = mc.player;
        MinimapSettings s = ClientMap.SETTINGS;
        MapStore store = ClientMap.store();
        // the Neroland frame boots once per appearance: after joining a world, and when the minimap is switched back on
        int session = mc.getConnection() == null ? 0 : System.identityHashCode(mc.getConnection());
        if (session != bootSession) {
            bootSession = session;
            bootPending = true;
            FRAME.nero.reset();
        }
        if (!s.enabled) {
            bootPending = true;
        }
        if (!s.enabled || player == null || store == null || mc.level == null
                || !previewing && ClientMap.hudHidden(mc)) {
            return;
        }
        boolean measure = PerfOverlay.enabled;
        long a0 = measure ? AllocationMeter.current() : 0;
        long t0 = System.nanoTime();

        int window = s.size / s.zoom > SPAN_512 ? 512 : 256;
        Clipmap clip = clipmap;
        MapTexture tex = terrain;
        if (clip == null || tex == null || clip.size != window) {
            if (tex != null) {
                tex.close();
            }
            clip = new Clipmap(window);
            tex = new MapTexture("minimap_" + window, window);
            clipmap = clip;
            terrain = tex;
            lastChunkX = Integer.MIN_VALUE;
        } else if (tex.ensureLive() && tex.takeLost()) {
            // the texture manager closed the terrain texture: a fresh, blank one stands in; redraw every slot
            clip = new Clipmap(window);
            clipmap = clip;
            lastChunkX = Integer.MIN_VALUE;
        }
        MapTexture spr = sprites;
        if (spr == null) {
            spr = new MapTexture("sprites", Sprites.SIZE);
            sprites = spr;
            spriteKey = -1;
        }
        boolean hcFrame = s.highContrast || s.style == MapStyle.HIGH_CONTRAST;
        int frameKey = s.shape.ordinal() | MinimapFrame.snapRound(s.size) << 2 | s.border.ordinal() << 12
                | (hcFrame ? 1 << 16 : 0) | ColourTables.current().version() << 17;
        if (spr.ensureLive() && spr.takeLost()) {
            spriteKey = -1;
        }
        if (frameKey != spriteKey) {
            // only when the shape, round size, border or resources change: Fable's frame art for this frame
            spr.uploadAll(spritePixels(mc, s.shape == MinimapSettings.Shape.ROUND, MinimapFrame.snapRound(s.size),
                    s.border, hcFrame));
            spriteKey = frameKey;
        }
        boolean overlays = ClientMap.overlaysAllowed();
        RASTER.set(s.effectiveStyle(), s.chunkBorders && overlays, s.grid && overlays, 63);
        int rasterVersion = RASTER.version * 31 + ColourTables.current().version();
        int pcx = player.getBlockX() >> 4;
        int pcz = player.getBlockZ() >> 4;
        boolean cave = ClientMap.caveActive();
        long tick = mc.level.getGameTime();
        if (pcx != lastChunkX || pcz != lastChunkZ || rasterVersion != lastRasterVersion || tick != lastTick) {
            REVISIONS.store = store;
            REVISIONS.cave = cave;
            // the source (surface or cave slice) is part of what a slot shows: switching it redraws every slot
            clip.retarget(pcx, pcz, REVISIONS, rasterVersion, cave ? 1 : 0);
            lastChunkX = pcx;
            lastChunkZ = pcz;
            lastRasterVersion = rasterVersion;
            lastTick = tick;
        }
        // the frame's single upload batch
        int uploads = 0;
        TileLookup lookup = cave ? store.caveLookup : store;
        while (uploads < s.uploadBudget) {
            long key = clip.pollNearest();
            if (key == Long.MIN_VALUE) {
                break;
            }
            int cx = TileKey.chunkX(key);
            int cz = TileKey.chunkZ(key);
            Tile t = lookup.get(0, cx >> 4, cz >> 4);
            MapRasterizer.chunk(t, cx >> 4, cz >> 4, cx & 15, cz & 15, lookup, ColourTables.current(), RASTER,
                    PATCH, 0, 16);
            tex.upload16(PATCH, 0, 16, clip.texelX(cx), clip.texelZ(cz));
            uploads++;
        }
        PerfCounters.recordUploads(uploads, uploads > 0 ? 1 : 0);

        int readouts = Readouts.count;
        boolean round = s.shape == MinimapSettings.Shape.ROUND;
        boolean hc = s.highContrast || s.style == MapStyle.HIGH_CONTRAST;
        int fw = MinimapFrame.frameWidth(s.border, hc);
        LAYOUT.compute(s, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(),
                s.anchor == MinimapSettings.Anchor.TOP_RIGHT ? ClientMap.effectRows() : 0, readouts, fw,
                MinimapFrame.frameOutset(s.border, hc));
        if (previewing) {
            int dx = previewX + LAYOUT.frame - LAYOUT.left;
            int dy = previewY + LAYOUT.frame - LAYOUT.top;
            LAYOUT.left += dx;
            LAYOUT.top += dy;
            LAYOUT.readoutX += dx;
            LAYOUT.readoutY += dy;
        }
        za.co.neroland.neromaps.client.ClientState st = za.co.neroland.neromaps.client.ClientState.INSTANCE;
        st.refreshMarkers(ClientMap.dimensionId(), s);
        FRAME.clearMarkers();
        for (int i = 0; i < st.markerCount; i++) {
            FRAME.addMarker(st.markerX[i], st.markerZ[i], st.markerColour[i]);
        }
        FRAME.clearInk();
        if (s.showInkOnMinimap && st.allows(za.co.neroland.neromaps.policy.PolicySnapshot.Feature.MAP_INK)) {
            za.co.neroland.neromaps.client.ClientInk ink = st.ink();
            ink.refreshSegments(ClientMap.dimensionId());
            for (int i = 0; i < ink.segments; i++) {
                FRAME.addInk(ink.segX0[i], ink.segZ0[i], ink.segX1[i], ink.segZ1[i], ink.segColour[i],
                        ink.segWidth[i]);
            }
        }
        double seconds = FlowGeometry.seconds(System.nanoTime());
        boolean animate = s.animations();
        fillLines(st, s, player.getX(), player.getZ(), seconds, animate);
        FRAME.clearLifeline();
        za.co.neroland.neromaps.network.Payloads.@Nullable RangeInfo range = Lifeline.active;
        if (range != null) {
            int colour = RangeGeometry.colour(Lifeline.state, range.argb(), seconds, animate);
            if (s.showRangeRing) {
                FRAME.ringBlocks = RangeGeometry.ringRadius(Lifeline.reach);
                FRAME.ringColour = colour;
            }
            if (s.showSafeArrow && Lifeline.hasSafe) {
                FRAME.safeShown = true;
                FRAME.safeX = Lifeline.safeX;
                FRAME.safeZ = Lifeline.safeZ;
                FRAME.safeColour = colour;
            }
        }
        fillAlerts(st, s, seconds, animate);
        fillField(mc, st, s, player.getX(), player.getZ());
        float planBlend = fillPlan();
        neroFrame(st, s, round, seconds, animate, range != null ? Lifeline.state : RangeGeometry.NORMAL, planBlend);
        FRAME.update(LAYOUT, round, s.rotate, player.getYRot(), player.getX(), player.getZ(), s.zoom, window,
                s.border, hc);
        float dark = s.effectiveStyle() == MapStyle.DAY_NIGHT && s.nightDarkening && !ClientMap.roofed() && !cave
                ? MapRasterizer.darkness(Readouts.dayTime(mc.level)) : 0f;
        int alpha = Math.round(s.opacity * 255f) << 24;
        int surfaceColour = alpha | (MapRasterizer.nightTint(dark) & 0xFFFFFF);
        if (planBlend > 0f) {
            surfaceColour = alpha | (dim(surfaceColour, 1f - za.co.neroland.neromaps.engine.FloorPlans.TERRAIN_DIM
                    * planBlend) & 0xFFFFFF);
        }
        emit(g, mc, tex, spr, surfaceColour);
        if (measure) {
            long a1 = AllocationMeter.current();
            PerfCounters.recordHud(System.nanoTime() - t0, a0 < 0 ? -1 : a1 - a0);
        } else {
            PerfCounters.recordHud(System.nanoTime() - t0, 0);
        }
        if (readouts > 0) {
            drawReadouts(g, mc.font, readouts);
        }
        if (measure) {
            PerfOverlay.render(g, mc.font);
        }
    }

    /** The connection the frame last booted for (its identity hash; the connection itself is never held). */
    private static int bootSession;
    private static boolean bootPending = true;
    private static int lastArrivals = Integer.MIN_VALUE;

    /**
     * The Neroland frame's animation for this frame: the boot sweep once per appearance, a ripple per new alert or ping
     * shown on the minimap, and the state colour (the Lifeline first, then the floor plan) unless reactions are off.
     * Allocation-free.
     */
    private static void neroFrame(za.co.neroland.neromaps.client.ClientState st, MinimapSettings s, boolean round,
            double seconds, boolean animate, int lifeline, float planBlend) {
        NeroFrame n = FRAME.nero;
        boolean reactions = s.frameReactions;
        FRAME.reactions = reactions;
        if (bootPending && !previewing) {
            bootPending = false;
            n.boot(seconds);
        }
        int arrivals = st.extras().arrivals();
        if (arrivals != lastArrivals) {
            if (lastArrivals != Integer.MIN_VALUE && reactions && s.showAlertsOnMinimap) {
                n.ripple(seconds);
            }
            lastArrivals = arrivals;
        }
        int state = reactions ? NeroFrame.state(lifeline, planBlend > 0f) : NeroFrame.NORMAL;
        n.update(seconds, NeroFrame.perimeter(round, s.size * 0.5f), state, animate, s.frameGlow);
    }

    /**
     * The selected field's cells around the player (with "Field on minimap" on and the server's field policy), nearest
     * chunk rings first up to {@link MinimapFrame#FIELD_CAPACITY}. Asks for the regions around the player through the
     * same budgeted path as the world map, but not while the world map is open (it may be showing another dimension).
     * Allocation-free in steady state.
     */
    private static void fillField(Minecraft mc, za.co.neroland.neromaps.client.ClientState st, MinimapSettings s,
            double px, double pz) {
        FRAME.clearField();
        if (!s.fieldOnMinimap || st.extras().serverProtocol() < 2
                || !st.allows(za.co.neroland.neromaps.policy.PolicySnapshot.Feature.FIELDS)) {
            return;
        }
        za.co.neroland.neromaps.network.Payloads.@Nullable FieldInfo f = st.extras().fieldInfo(s.selectedField);
        if (f == null) {
            return;
        }
        za.co.neroland.neromaps.engine.FieldRegions regions = st.extras().fieldRegions();
        String dim = ClientMap.dimensionId();
        // half the map's diagonal in blocks, so a rotating map is covered at any angle
        double half = s.size * 0.71 / Math.max(0.0625f, s.zoom);
        if (!(ClientMap.screen(mc) instanceof za.co.neroland.neromaps.client.screen.WorldMapScreen)) {
            regions.select(f.id(), dim);
            za.co.neroland.neromaps.network.Payloads.@Nullable FieldRequest req = regions.next(
                    System.currentTimeMillis(), px - half, pz - half, px + half, pz + half);
            if (req != null) {
                za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(req);
            }
        }
        if (!regions.field().equals(f.id()) || !regions.dimension().equals(dim)) {
            return;
        }
        int pcx = (int) Math.floor(px) >> 4;
        int pcz = (int) Math.floor(pz) >> 4;
        int reach = Math.min(64, (int) Math.ceil(half / 16.0) + 1);
        float opacity = s.fieldOpacity;
        for (int ring = 0; ring <= reach; ring++) {
            for (int dz = -ring; dz <= ring; dz++) {
                boolean edge = dz == -ring || dz == ring;
                int step = edge ? 1 : 2 * ring;
                for (int dx = -ring; dx <= ring; dx += Math.max(1, step)) {
                    float v = regions.value(pcx + dx, pcz + dz);
                    if (Float.isNaN(v)) {
                        continue;
                    }
                    int argb = za.co.neroland.neromaps.colour.FieldRamp.argb(f.ramp(), v, f.min(), f.max(), opacity);
                    if (argb != 0 && !FRAME.addFieldCell(pcx + dx, pcz + dz, argb)) {
                        return;
                    }
                }
            }
        }
    }

    /**
     * The floor plan, when the player is indoors (see {@link za.co.neroland.neromaps.client.FloorPlanView}): the rooms
     * of the current floor go to the frame, filled translucent and outlined brighter in their layer's colour, both
     * faded in by the blend. Other floors are not drawn. Returns the blend (0 = no plan), which also dims the terrain.
     */
    private static float fillPlan() {
        FRAME.clearPlan();
        za.co.neroland.neromaps.engine.FloorPlans.@Nullable Plan plan =
                za.co.neroland.neromaps.client.FloorPlanView.plan();
        float blend = za.co.neroland.neromaps.client.FloorPlanView.blend();
        if (plan == null || blend <= 0f) {
            return 0f;
        }
        for (za.co.neroland.neromaps.engine.FloorPlans.Room r : plan.rooms()) {
            int rgb = r.colour() & 0xFFFFFF;
            int fill = Math.round(0x58 * blend) << 24 | rgb;
            int line = Math.round(0xFF * blend) << 24 | (brighten(r.colour()) & 0xFFFFFF);
            if (!FRAME.addPlanRoom(r.shape(), r.coords(), fill, line)) {
                break;
            }
        }
        return blend;
    }

    /** An RGB colour moved 40 % towards white (the outline of a room). */
    static int brighten(int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        r += (255 - r) * 2 / 5;
        g += (255 - g) * 2 / 5;
        b += (255 - b) * 2 / 5;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** Scales an RGB colour by {@code f} (alpha kept). */
    static int dim(int argb, float f) {
        int r = Math.round(((argb >> 16) & 0xFF) * f);
        int g = Math.round(((argb >> 8) & 0xFF) * f);
        int b = Math.round((argb & 0xFF) * f);
        return (argb & 0xFF000000) | r << 16 | g << 8 | b;
    }

    private static final double[] LINE_KEY = new double[za.co.neroland.neromaps.client.ClientState.MAX_LINES];
    private static final int[] LINE_ORDER = new int[za.co.neroland.neromaps.client.ClientState.MAX_LINES];

    /**
     * Located alerts and pings of the dimension the player is in, in their severity colour with their pulse now. Alerts
     * of other dimensions are never on the minimap (the world map lists them). Reads the shared alert array; no
     * allocation.
     */
    private static void fillAlerts(za.co.neroland.neromaps.client.ClientState st, MinimapSettings s, double seconds,
            boolean animate) {
        FRAME.clearAlerts();
        if (!s.showAlertsOnMinimap) {
            return;
        }
        String dim = ClientMap.dimensionId();
        za.co.neroland.neromaps.client.ClientExtras.Alert[] view = st.extras().alertView(System.currentTimeMillis());
        for (int i = view.length - 1; i >= 0 && FRAME.alertCount() < MinimapFrame.ALERT_CAPACITY; i--) {
            za.co.neroland.neromaps.network.Payloads.LocatedAlert a = view[i].alert();
            if (!a.dimension().equals(dim)) {
                continue;
            }
            boolean ping = view[i].ping();
            FRAME.addAlert(a.x() + 0.5, a.z() + 0.5, AlertGeometry.colour(a.severity(), ping),
                    (float) AlertGeometry.pulse(a.severity(), ping, seconds, animate));
        }
    }

    /**
     * Fills the frame's line pieces: every line of a layer shown on the minimap (and only with "Lines on minimap" on),
     * nearest first, clipped to a box around the player that covers the map at any rotation, dashed and coloured by
     * its flow state, up to {@link FlowGeometry#MINIMAP_CAP} pieces. Allocation-free.
     */
    private static void fillLines(za.co.neroland.neromaps.client.ClientState st, MinimapSettings s, double px,
            double pz, double seconds, boolean animate) {
        FlowGeometry.Pieces out = FRAME.lines;
        out.clear();
        if (!s.showLinesOnMinimap) {
            return;
        }
        st.refreshLines(ClientMap.dimensionId());
        int n = 0;
        for (int i = 0; i < st.lineCount; i++) {
            za.co.neroland.neromaps.network.Payloads.LayerItem it = st.lineItems[i];
            if (it == null) {
                continue;
            }
            za.co.neroland.neromaps.network.Payloads.LayerInfo info = st.layerInfo(it.layer());
            if (info == null || !s.layerOnMinimap(it.layer(), info.defaultOnMinimap())) {
                continue;
            }
            LINE_KEY[i] = FlowGeometry.boxDistanceSq(it.coords(), px, pz);
            LINE_ORDER[n++] = i;
        }
        FlowGeometry.sortByKey(LINE_KEY, LINE_ORDER, n);
        float zoom = s.zoom;
        double half = s.size * 0.5 / zoom * (s.rotate ? 1.4143 : 1.0) + 2;
        double dash = FlowGeometry.DASH_PX / zoom;
        double gap = FlowGeometry.GAP_PX / zoom;
        for (int k = 0; k < n; k++) {
            int i = LINE_ORDER[k];
            if (LINE_KEY[i] > half * half * 2) {
                break; // nearest first: everything after this is off the map too
            }
            za.co.neroland.neromaps.network.Payloads.LayerItem it = st.lineItems[i];
            int flow = it.flow();
            int base = MapPalette.marker(FlowGeometry.base(it.argb(), st.lineLayerColour[i]), s.markerPalette);
            int colour = FlowGeometry.colour(flow, base, seconds, animate);
            boolean dashed = FlowGeometry.dashed(flow);
            double phase = FlowGeometry.phase(flow, seconds, zoom, animate);
            if (!FlowGeometry.emit(it.coords(), px - half, pz - half, px + half, pz + half, dashed ? dash : 0, gap,
                    phase, colour, out)) {
                break;
            }
        }
    }

    private static final String[] AXIS_LABEL = {"X ", "Y ", "Z "};
    private static final int AXIS_GAP = 7;

    /**
     * The readout block: a panel as wide as the frame, edged like it, with each line centred. The coordinates read
     * as {@code X .. Y .. Z ..} with the axis letters in the accent colour (so they are told apart by letter, not by
     * colour alone); the other lines sit under them in the quieter text colour. High contrast is black, white, no tint.
     */
    private static void drawReadouts(GuiGraphicsExtractor g, Font font, int n) {
        MinimapSettings s = ClientMap.SETTINGS;
        boolean hc = s.highContrast || s.style == MapStyle.HIGH_CONTRAST;
        int x = LAYOUT.readoutX - LAYOUT.frame;
        int y = LAYOUT.readoutY;
        int w = LAYOUT.size + LAYOUT.frame * 2;
        int h = MinimapLayout.readoutHeight(n) - MinimapLayout.READOUT_GAP;
        if (MinimapFrame.neroland(s.border, hc)) {
            // the Neroland readout plate: joined under the bezel, chamfered lower corners, a teal underline
            za.co.neroland.neromaps.client.NeroChrome.plate(g, x, y - MinimapLayout.READOUT_GAP, w,
                    h + MinimapLayout.READOUT_GAP, true);
        } else {
            g.fill(x, y, x + w, y + h, hc ? 0xFF000000 : (MapPalette.PANEL & 0xFFFFFF) | 0xD8000000);
        }
        if (!MinimapFrame.neroland(s.border, hc) && (hc || s.border != MinimapSettings.Border.NONE)) {
            int edge = hc ? 0xFFFFFFFF : MapPalette.PANEL_EDGE;
            g.fill(x, y, x + w, y + 1, edge);
            g.fill(x, y + h - 1, x + w, y + h, edge);
            g.fill(x, y + 1, x + 1, y + h - 1, edge);
            g.fill(x + w - 1, y + 1, x + w, y + h - 1, edge);
        }
        int inner = w - 8;
        int ty = y + MinimapLayout.READOUT_PAD;
        for (int i = 0; i < n; i++, ty += MinimapLayout.READOUT_LINE) {
            if (i == 0 && Readouts.coordsFirst && axes(g, font, x, ty, w, inner, hc)) {
                continue;
            }
            String line = Readouts.LINES[i];
            int tw = font.width(line);
            int colour = hc || i == 0 ? MapPalette.TEXT : MapPalette.TEXT_SECONDARY;
            g.text(font, line, tw <= inner ? x + (w - tw) / 2 : x + 4, ty, hc ? 0xFFFFFFFF : colour);
        }
    }

    /** Draws the coordinates as three labelled values, centred; false when they do not fit this map's width. */
    private static boolean axes(GuiGraphicsExtractor g, Font font, int x, int y, int w, int inner, boolean hc) {
        int total = AXIS_GAP * 2;
        for (int k = 0; k < 3; k++) {
            total += font.width(AXIS_LABEL[k]) + font.width(Readouts.AXIS[k]);
        }
        if (total > inner) {
            return false;
        }
        int cx = x + (w - total) / 2;
        for (int k = 0; k < 3; k++) {
            g.text(font, AXIS_LABEL[k], cx, y, hc ? 0xFFFFFFFF : MapPalette.MAP_ACCENT_BRIGHT);
            cx += font.width(AXIS_LABEL[k]);
            g.text(font, Readouts.AXIS[k], cx, y, hc ? 0xFFFFFFFF : MapPalette.TEXT);
            cx += font.width(Readouts.AXIS[k]) + AXIS_GAP;
        }
        return true;
    }

    /**
     * Clipmap revisions: data revision per chunk and its four neighbours (they feed its edge hillshade and fog dither)
     * from the live store or cave slice; negative while the chunk's own data is not in memory.
     */
    private static final class Revisions implements Clipmap.Revisions {
        @Nullable MapStore store;
        boolean cave;

        @Override
        public int revision(int chunkX, int chunkZ) {
            MapStore s = store;
            if (s == null) {
                return -1;
            }
            int own = s.revision(chunkX, chunkZ, cave);
            if (own < 0) {
                return -1;
            }
            // the neighbours feed this chunk's edge (hillshade north and west, the fog dither on every side), so their
            // arrival refreshes it too
            return Clipmap.combine(own, s.revision(chunkX, chunkZ - 1, cave), s.revision(chunkX - 1, chunkZ, cave),
                    s.revision(chunkX + 1, chunkZ, cave), s.revision(chunkX, chunkZ + 1, cave));
        }
    }

    private static int spriteKey = -1;

    /** Reads a PNG from the resource packs as ARGB rows, or null when it is missing or larger than allowed. */
    private static int @Nullable [] png(Minecraft mc, String path, int[] size, int max) {
        try {
            Optional<Resource> r = mc.getResourceManager()
                    .getResource(Identifier.fromNamespaceAndPath("neromaps", "textures/gui/minimap/" + path + ".png"));
            if (r.isEmpty()) {
                return null;
            }
            try (InputStream in = r.get().open(); NativeImage img = NativeImage.read(in)) {
                int w = img.getWidth();
                int h = img.getHeight();
                if (w > max || h > max) {
                    return null;
                }
                int[] out = new int[w * h];
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        //? if >=1.21.2 {
                        out[y * w + x] = img.getPixel(x, y);
                        //?} else {
                        /*out[y * w + x] = za.co.neroland.neromaps.engine.RgbaStaging.toAbgr(img.getPixelRGBA(x, y));
                        *///?}
                    }
                }
                size[0] = w;
                size[1] = h;
                return out;
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static void blitInto(int[] sheet, int[] src, int w, int h, int ox, int oy) {
        for (int y = 0; y < h; y++) {
            System.arraycopy(src, y * w, sheet, (oy + y) * Sprites.SIZE + ox, w);
        }
    }

    /**
     * The sprite sheet for the current frame: the procedural corner, Fable's player arrow, and Fable's frame art
     * (square nine-slice or the round bezel and tick ring for this size, Nero / minimal / high-contrast, and the north
     * tab). Whatever is missing leaves its {@link MinimapFrame.FrameArt} flag off and the geometry frame draws.
     */
    private static int[] spritePixels(Minecraft mc, boolean round, int roundSize, MinimapSettings.Border border,
            boolean hc) {
        int[] p = spritePixels(mc);
        MinimapFrame.FrameArt art = FRAME.art;
        art.clear();
        if (border == MinimapSettings.Border.NONE && !hc) {
            return p;
        }
        int[] size = new int[2];
        if (!hc && border == MinimapSettings.Border.NEROLAND) {
            nerolandArt(mc, p, art, round, roundSize, size);
            return p;
        }
        String style = hc ? "contrast" : border == MinimapSettings.Border.NERO ? "nero" : "minimal";
        if (round) {
            int[] bezel = png(mc, "frame_round_" + style + "_" + roundSize, size, 166);
            if (bezel != null && size[0] == size[1]) {
                blitInto(p, bezel, size[0], size[1], Sprites.BEZEL_X, Sprites.BEZEL_Y);
                art.round = true;
                art.roundSide = size[0];
                if (!hc && border == MinimapSettings.Border.NERO) {
                    int[] ticks = png(mc, "ticks_round_" + roundSize, size, 166);
                    if (ticks != null && size[0] == art.roundSide && size[1] == art.roundSide) {
                        blitInto(p, ticks, size[0], size[1], Sprites.TICKS_X, Sprites.TICKS_Y);
                        art.ticks = true;
                    }
                }
            }
        } else {
            int[] sq = png(mc, "frame_square_" + style, size, 32);
            if (sq != null && size[0] == size[1]) {
                blitInto(p, sq, size[0], size[1], Sprites.SQUARE_X, Sprites.SQUARE_Y);
                art.square = true;
                art.squareSide = size[0];
                art.squareBorder = size[0] >= 32 ? 6 : 2;
            }
        }
        int[] tab = png(mc, "north_tab", size, 9);
        if (tab != null) {
            blitInto(p, tab, size[0], size[1], Sprites.NORTH_X, Sprites.NORTH_Y);
            art.north = true;
        }
        return p;
    }

    /**
     * The Neroland frame's art: the round bezel and glow ring for this size, the square bezel and glow nine-slices
     * (always: the blit fallback is square), and the docking clamp and north prism. Whatever is missing leaves its flag off and the frame draws that piece
     * from plain shapes (the glow is left out without the bezel art).
     */
    private static void nerolandArt(Minecraft mc, int[] p, MinimapFrame.FrameArt art, boolean round, int roundSize,
            int[] size) {
        art.neroland = true;
        if (round) {
            int[] bezel = png(mc, "frame_round_neroland_" + roundSize, size, 168);
            if (bezel != null && size[0] == size[1] && size[0] == roundSize + 2 * NeroFrame.BEZEL) {
                blitInto(p, bezel, size[0], size[1], Sprites.BEZEL_X, Sprites.BEZEL_Y);
                art.round = true;
                art.roundSide = size[0];
            }
            int[] glow = png(mc, "glow_round_" + roundSize, size, 176);
            int glowSide = roundSize + 2 * (NeroFrame.BEZEL + NeroFrame.GLOW);
            if (glow != null && size[0] == glowSide && size[1] == glowSide) {
                blitInto(p, glow, size[0], size[1], Sprites.GLOW_ROUND_X, Sprites.GLOW_ROUND_Y);
                art.glowRound = true;
                art.glowRoundSide = glowSide;
            }
        }
        // the square art is loaded for a round map too: the 1.21.6 - 1.21.11 fallback draws a square map
        {
            int[] sq = png(mc, "frame_square_neroland", size, 32);
            if (sq != null && size[0] == size[1] && size[0] > 2 * NeroFrame.BEZEL) {
                blitInto(p, sq, size[0], size[1], Sprites.SQUARE_X, Sprites.SQUARE_Y);
                art.square = true;
                art.squareSide = size[0];
                art.squareBorder = NeroFrame.BEZEL;
            }
            int[] glow = png(mc, "glow_square", size, 16);
            if (glow != null && size[0] == size[1] && size[0] > 2 * MinimapFrame.GLOW_SQUARE_BORDER) {
                blitInto(p, glow, size[0], size[1], Sprites.GLOW_SQUARE_X, Sprites.GLOW_SQUARE_Y);
                art.glowSquare = true;
                art.glowSquareSide = size[0];
            }
        }
        int[] clamp = png(mc, "clamp", size, Sprites.CLAMP_SIZE);
        if (clamp != null && size[0] == Sprites.CLAMP_SIZE && size[1] == Sprites.CLAMP_SIZE) {
            blitInto(p, clamp, size[0], size[1], Sprites.CLAMP_X, Sprites.CLAMP_Y);
            art.clamp = true;
        }
        int[] prism = png(mc, "north_prism", size, Sprites.PRISM_SIZE);
        if (prism != null && size[0] == Sprites.PRISM_SIZE && size[1] == Sprites.PRISM_SIZE) {
            blitInto(p, prism, size[0], size[1], Sprites.PRISM_X, Sprites.PRISM_Y);
            art.prism = true;
        }
    }

    /** The procedural sprite sheet with Fable's player arrow composited in when the texture is present. */
    private static int[] spritePixels(Minecraft mc) {
        int[] p = Sprites.pixels();
        try {
            Optional<Resource> r = mc.getResourceManager()
                    .getResource(Identifier.fromNamespaceAndPath("neromaps", "textures/gui/minimap/player_arrow.png"));
            if (r.isPresent()) {
                try (InputStream in = r.get().open(); NativeImage img = NativeImage.read(in)) {
                    if (img.getWidth() <= 9 && img.getHeight() <= 9) {
                        int ox = 16 + (9 - img.getWidth()) / 2;
                        for (int y = 0; y < 9; y++) {
                            for (int x = 16; x < 25; x++) {
                                p[y * Sprites.SIZE + x] = 0;
                            }
                        }
                        for (int y = 0; y < img.getHeight(); y++) {
                            for (int x = 0; x < img.getWidth(); x++) {
                                //? if >=1.21.2 {
                                int argb = img.getPixel(x, y);
                                //?} else {
                                /*int argb = za.co.neroland.neromaps.engine.RgbaStaging.toAbgr(img.getPixelRGBA(x, y));
                                *///?}
                                p[y * Sprites.SIZE + ox + x] = argb;
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            NeroMapsCommon.LOGGER.debug("[NeroMaps] player arrow texture unavailable; using the built-in arrow");
        }
        return p;
    }

    private static void emit(GuiGraphicsExtractor g, Minecraft mc, MapTexture tex, MapTexture spr, int surfaceColour) {
        //? if >=26.2 {
        emitState(g, mc.gameRenderer.gameRenderState().guiRenderState, tex, spr, surfaceColour);
        //?} else if >=26.1 {
        /*emitState(g, mc.gameRenderer.getGameRenderState().guiRenderState, tex, spr, surfaceColour);
        *///?} else if >=1.21.6 {
        /*if (!stateFailed) {
            try {
                GuiRenderState state = ((za.co.neroland.neromaps.mixin.GuiGraphicsAccessor) (Object) g)
                        .neromaps$guiRenderState();
                emitState(g, state, tex, spr, surfaceColour);
                return;
            } catch (ClassCastException | LinkageError e) {
                stateFailed = true;
            }
        }
        emitBlit(g, mc, tex, spr);
        *///?} else if >=1.21.2 {
        /*emitDrawSpecial(g, tex, spr, surfaceColour);
        *///?} else {
        /*emitTesselator(g, tex, spr, surfaceColour);
        *///?}
    }

    //? if >=1.21.6 {
    private static void emitState(GuiGraphicsExtractor g, GuiRenderState state, MapTexture tex, MapTexture spr,
            int surfaceColour) {
        if (!SURFACE.hasTexture() || boundTo != tex) {
            boundTo = tex;
            SURFACE.texture(setup(tex));
            OVERLAY.texture(setup(spr));
        }
        var s = FRAME.surface;
        var b = FRAME.overlay;
        int x0 = LAYOUT.left - LAYOUT.frame - LAYOUT.outset - 4;
        int y0 = LAYOUT.top - LAYOUT.frame - LAYOUT.outset - 4;
        int x1 = LAYOUT.right() + LAYOUT.frame + LAYOUT.outset + 4;
        int y1 = LAYOUT.bottom() + LAYOUT.frame + LAYOUT.outset + 4;
        SURFACE.set(g.pose(), s.xy, s.uv, null, surfaceColour, s.quads, x0, y0, x1, y1);
        OVERLAY.set(g.pose(), b.xy, b.uv, b.colour, -1, b.quads, x0, y0, x1, y1);
        //? if >=26.1 {
        state.addGuiElement(SURFACE);
        if (b.quads > 0) {
            state.addGuiElement(OVERLAY);
        }
        //?} else {
        /*state.submitGuiElement(SURFACE);
        if (b.quads > 0) {
            state.submitGuiElement(OVERLAY);
        }
        *///?}
    }

    private static @Nullable MapTexture boundTo;

    private static TextureSetup setup(MapTexture t) {
        //? if >=26.4 {
        return TextureSetup.singleTexture(t.texture().textureView(), t.texture().sampler());
        //?} else if >=1.21.11 {
        /*return TextureSetup.singleTexture(t.texture().getTextureView(), t.texture().getSampler());
        *///?} else {
        /*return TextureSetup.singleTexture(t.texture().getTextureView());
        *///?}
    }
    //?}

    //? if >=1.21.6 && <26.1 {
    /*private static boolean fallbackLogged;
    private static boolean stateFailed;

    private static void emitBlit(GuiGraphicsExtractor g, Minecraft mc, MapTexture tex, MapTexture spr) {
        if (!fallbackLogged) {
            fallbackLogged = true;
            NeroMapsCommon.LOGGER.warn("[NeroMaps] GUI accessor mixin unavailable: the minimap falls back to a square,"
                    + " north-locked blit on this Minecraft line (allocates per quad; an allowed exception to the zero-allocation budget)");
        }
        float[] uv = FRAME.surface.uv;
        g.blit(tex.id, LAYOUT.left, LAYOUT.top, LAYOUT.right(), LAYOUT.bottom(), uv[0], uv[4], uv[1], uv[5]);
        // the frame's static art, so the border is complete here too (no tint: the conduit and lights are left out)
        MinimapFrame.FrameArt art = FRAME.art;
        if (art.square && LAYOUT.frame > 0) {
            int fw = LAYOUT.frame;
            int sb = art.squareBorder;
            int ss = art.squareSide;
            int bx0 = LAYOUT.left - fw;
            int by0 = LAYOUT.top - fw;
            int bx1 = LAYOUT.right() + fw;
            int by1 = LAYOUT.bottom() + fw;
            for (int j = 0; j < 3; j++) {
                for (int i = 0; i < 3; i++) {
                    if (i == 1 && j == 1) {
                        continue;
                    }
                    int px0 = i == 0 ? bx0 : i == 1 ? bx0 + sb : bx1 - sb;
                    int px1 = i == 0 ? bx0 + sb : i == 1 ? bx1 - sb : bx1;
                    int py0 = j == 0 ? by0 : j == 1 ? by0 + sb : by1 - sb;
                    int py1 = j == 0 ? by0 + sb : j == 1 ? by1 - sb : by1;
                    int tu0 = i == 0 ? 0 : i == 1 ? sb : ss - sb;
                    int tu1 = i == 0 ? sb : i == 1 ? ss - sb : ss;
                    int tv0 = j == 0 ? 0 : j == 1 ? sb : ss - sb;
                    int tv1 = j == 0 ? sb : j == 1 ? ss - sb : ss;
                    float n = za.co.neroland.neromaps.engine.Sprites.SIZE;
                    g.blit(spr.id, px0, py0, px1, py1,
                            (za.co.neroland.neromaps.engine.Sprites.SQUARE_X + tu0) / n,
                            (za.co.neroland.neromaps.engine.Sprites.SQUARE_X + tu1) / n,
                            (za.co.neroland.neromaps.engine.Sprites.SQUARE_Y + tv0) / n,
                            (za.co.neroland.neromaps.engine.Sprites.SQUARE_Y + tv1) / n);
                }
            }
        }
        // the player arrow is never left out, even here: centred, turning with the player, on top of the map
        if (mc.player != null) {
            g.pose().pushMatrix();
            g.pose().translate(LAYOUT.left + LAYOUT.size * 0.5f, LAYOUT.top + LAYOUT.size * 0.5f);
            g.pose().rotate((float) Math.toRadians(mc.player.getYRot() + 180.0));
            g.blit(spr.id, -4, -4, 5, 5, za.co.neroland.neromaps.engine.Sprites.ARROW_U0,
                    za.co.neroland.neromaps.engine.Sprites.ARROW_U1, za.co.neroland.neromaps.engine.Sprites.ARROW_V0,
                    za.co.neroland.neromaps.engine.Sprites.ARROW_V1);
            g.pose().popMatrix();
        }
    }
    *///?}

    //? if >=1.21.2 && <1.21.6 {
    /*private static org.joml.Matrix4f legacyPose = new org.joml.Matrix4f();
    private static MapTexture legacyTex;
    private static MapTexture legacySpr;
    private static int legacyColour;
    private static final java.util.function.Consumer<net.minecraft.client.renderer.MultiBufferSource> EMIT =
            MinimapHud::emitInto;

    private static void emitDrawSpecial(GuiGraphicsExtractor g, MapTexture tex, MapTexture spr, int colour) {
        legacyPose = g.pose().last().pose();
        legacyTex = tex;
        legacySpr = spr;
        legacyColour = colour;
        g.drawSpecial(EMIT);
    }

    private static void emitInto(net.minecraft.client.renderer.MultiBufferSource buffers) {
        var s = FRAME.surface;
        var b = FRAME.overlay;
        quads(buffers.getBuffer(net.minecraft.client.renderer.RenderType.guiTextured(legacyTex.id)), legacyPose,
                s.xy, s.uv, null, legacyColour, s.quads);
        quads(buffers.getBuffer(net.minecraft.client.renderer.RenderType.guiTextured(legacySpr.id)), legacyPose,
                b.xy, b.uv, b.colour, -1, b.quads);
    }
    *///?}

    //? if >=1.21 && <1.21.2 {
    /*private static void emitTesselator(GuiGraphicsExtractor g, MapTexture tex, MapTexture spr, int colour) {
        org.joml.Matrix4f pose = g.pose().last().pose();
        var s = FRAME.surface;
        var b = FRAME.overlay;
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexColorShader);
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, tex.id);
        com.mojang.blaze3d.vertex.BufferBuilder bb = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(
                com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        quads(bb, pose, s.xy, s.uv, null, colour, s.quads);
        com.mojang.blaze3d.vertex.MeshData mesh = bb.build();
        if (mesh != null) {
            com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(mesh);
        }
        if (b.quads > 0) {
            com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, spr.id);
            bb = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(
                    com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
            quads(bb, pose, b.xy, b.uv, b.colour, -1, b.quads);
            mesh = bb.build();
            if (mesh != null) {
                com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(mesh);
            }
        }
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }
    *///?} else if <1.21 {
    /*private static void emitTesselator(GuiGraphicsExtractor g, MapTexture tex, MapTexture spr, int colour) {
        var pose = g.pose().last().pose();
        var surface = FRAME.surface;
        var overlay = FRAME.overlay;
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexColorShader);
        try {
            drawLegacyQuads(tex, pose, surface.xy, surface.uv, null, colour, surface.quads);
            drawLegacyQuads(spr, pose, overlay.xy, overlay.uv, overlay.colour, -1, overlay.quads);
        } finally {
            com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        }
    }

    private static void drawLegacyQuads(MapTexture texture, org.joml.Matrix4f pose, float[] xy, float[] uv,
            int @Nullable [] colours, int colour, int count) {
        if (count == 0) {
            return;
        }
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, texture.id);
        var buffer = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        buffer.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,
                com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        quads(buffer, pose, xy, uv, colours, colour, count);
        var mesh = buffer.endOrDiscardIfEmpty();
        if (mesh != null) {
            com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(mesh);
        }
    }
    *///?}

    //? if <1.21.6 {
    /*private static void quads(com.mojang.blaze3d.vertex.VertexConsumer vc, org.joml.Matrix4f pose, float[] xy,
            float[] uv, int @Nullable [] colours, int colour, int quads) {
        for (int q = 0; q < quads; q++) {
            int argb = colours == null ? colour : colours[q];
            int o = q * 8;
            for (int k = 0; k < 8; k += 2) {
                quadVertex(vc, pose, xy[o + k], xy[o + k + 1], uv[o + k], uv[o + k + 1], argb);
            }
        }
    }
    *///?}

    //? if >=1.21 && <1.21.6 {
    /*private static void quadVertex(com.mojang.blaze3d.vertex.VertexConsumer vc, org.joml.Matrix4f pose,
            float x, float y, float u, float v, int argb) {
        vc.addVertex(pose, x, y, 0f).setUv(u, v).setColor(argb);
    }
    *///?} else if <1.21 {
    /*private static void quadVertex(com.mojang.blaze3d.vertex.VertexConsumer vc, org.joml.Matrix4f pose,
            float x, float y, float u, float v, int argb) {
        vc.vertex(pose, x, y, 0f).uv(u, v).color(argb).endVertex();
    }
    *///?}
}

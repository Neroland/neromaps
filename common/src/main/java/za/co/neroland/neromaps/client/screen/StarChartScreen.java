package za.co.neroland.neromaps.client.screen;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.client.ClientMap;
import za.co.neroland.neromaps.client.ClientState;
import za.co.neroland.neromaps.client.MapKeys;
import za.co.neroland.neromaps.colour.MapPalette;
import za.co.neroland.neromaps.engine.FlowGeometry;
import za.co.neroland.neromaps.engine.StarChartLayout;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.policy.PolicySnapshot;

/**
 * The Star Chart: the system other mods describe through Core's map API (stars, planets, moons, stations and the
 * links between them), laid out by {@link StarChartLayout}. Reached by scrolling out past the world map's widest zoom,
 * by the world map's Star Chart button, or by its own key (unbound). Clicking a visited body, or scrolling in over it,
 * opens the world map on that body's dimension when this client has a map of it; bodies not yet visited are dimmed
 * and cannot be entered. The chart is asked for on open and every {@link #REFRESH_MILLIS} while open, and is held in
 * memory only. Client only.
 */
public final class StarChartScreen extends Screen {

    /** How often an open chart is asked for again. */
    public static final long REFRESH_MILLIS = 10_000L;

    private static int seq;
    private static long lastRequest = Long.MIN_VALUE / 2;

    private final InkTools lines = new InkTools();
    private @Nullable StarChartLayout layout;
    private Payloads.@Nullable SystemChart laidOut;
    private double[] pos = new double[0];
    private List<String> mapped = List.of();
    private double camX;
    private double camY;
    private double zoom = 1;
    private boolean fitted;
    private boolean dragging;
    private int hovered = -1;
    private final FlowGeometry.Pieces pieces = new FlowGeometry.Pieces(1024);
    private final int[] segment = new int[4];

    public StarChartScreen() {
        super(Component.translatable("gui.neromaps.starchart.title"));
    }

    /** True when this server can send a chart: protocol 2 and the {@code systemChart} policy on. */
    public static boolean allowed() {
        ClientState st = ClientState.INSTANCE;
        return st.serverHasMod() && st.extras().serverProtocol() >= 2
                && st.allows(PolicySnapshot.Feature.SYSTEM_CHART);
    }

    /** True when the server's policy keeps the chart off (the button shows its lock). */
    public static boolean locked() {
        ClientState st = ClientState.INSTANCE;
        return st.serverHasMod() && st.extras().serverProtocol() >= 2
                && !st.allows(PolicySnapshot.Feature.SYSTEM_CHART);
    }

    /** True when there is a chart to show: allowed, and the last answer had at least one body. */
    public static boolean offered() {
        Payloads.SystemChart c = ClientState.INSTANCE.extras().system();
        return allowed() && c != null && !c.bodies().isEmpty();
    }

    /** Asks for the chart when allowed and the last request is older than {@code minGapMillis}. */
    public static void request(long minGapMillis) {
        long now = System.currentTimeMillis();
        if (!allowed() || now - lastRequest < minGapMillis) {
            return;
        }
        lastRequest = now;
        seq = seq == Integer.MAX_VALUE ? 1 : seq + 1;
        za.co.neroland.neromaps.platform.Services.NETWORK.sendToServer(new Payloads.SystemRequest(seq));
    }

    /** The screen's one button, drawn in the Neroland look. */
    private final za.co.neroland.neromaps.client.NeroChrome.Controls controls =
            new za.co.neroland.neromaps.client.NeroChrome.Controls();

    @Override
    protected void init() {
        mapped = WorldMapScreen.mappedDimensions();
        request(1_000L);
        controls.clear();
        controls.add(addWidget(Button.builder(Component.translatable("gui.neromaps.starchart.world_map"),
                b -> ClientMap.setScreen(Minecraft.getInstance(), new WorldMapScreen()))
                .bounds(4, 4, Math.max(80, font.width(Component.translatable("gui.neromaps.starchart.world_map")) + 12),
                        20).build()));
    }

    @Override
    public void tick() {
        super.tick();
        request(REFRESH_MILLIS);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void relayout() {
        Payloads.SystemChart c = ClientState.INSTANCE.extras().system();
        if (c == laidOut) {
            return;
        }
        laidOut = c;
        if (c == null || c.bodies().isEmpty()) {
            layout = null;
            pos = new double[0];
            return;
        }
        StarChartLayout l = StarChartLayout.of(c.bodies());
        layout = l;
        pos = new double[l.size() * 2];
        if (!fitted) {
            zoom = l.fitZoom(width / 2.0 - 8, height / 2.0 - 30);
            fitted = true;
        }
    }

    private double sx(double x) {
        return width / 2.0 + (x - camX) * zoom;
    }

    private double sy(double y) {
        return height / 2.0 + 12 + (y - camY) * zoom;
    }

    private static String name(Payloads.Body b) {
        Payloads.Label l = b.label();
        if (!l.text().isEmpty()) {
            return l.literal() ? l.text() : Component.translatable(l.text(), l.args().toArray()).getString();
        }
        int c = b.id().indexOf(':');
        return c < 0 ? b.id() : b.id().substring(c + 1);
    }

    private boolean enterable(Payloads.Body b) {
        return StarChartLayout.enterable(b, d -> WorldMapScreen.canShow(mapped, d));
    }

    private void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        drawChart(g, mouseX, mouseY);
        // the Neroland frame, as on the world map: bezel, clamps, the conduit along the top, the title plate
        boolean animate = ClientMap.SETTINGS.animations();
        za.co.neroland.neromaps.client.NeroChrome.bezel(g, 0, 0, width, height);
        za.co.neroland.neromaps.client.NeroChrome.conduitTop(g, 4, width - 4, 3, FlowGeometry.seconds(System.nanoTime()),
                animate, 0);
        za.co.neroland.neromaps.client.NeroChrome.clamps(g, 0, 0, width, height,
                za.co.neroland.neromaps.engine.NeroPalette.CORE);
        za.co.neroland.neromaps.client.NeroChrome.titlePlate(g, font, 4, 28,
                Component.translatable("gui.neromaps.frame.title").getString(), title.getString());
    }

    private void drawChart(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        g.fill(0, 0, width, height, MapPalette.VOID);
        relayout();
        StarChartLayout l = layout;
        if (l == null) {
            Component msg = Component.translatable(ClientState.INSTANCE.extras().system() == null
                    ? "gui.neromaps.starchart.waiting" : "gui.neromaps.starchart.empty");
            g.text(font, msg.getString(), (width - font.width(msg)) / 2, height / 2, MapPalette.TEXT_SECONDARY);
            return;
        }
        boolean animate = ClientMap.SETTINGS.animations();
        double seconds = FlowGeometry.seconds(System.nanoTime());
        l.positions(seconds, animate, pos);
        // orbits, faint
        for (int i = 0; i < l.size(); i++) {
            int p = l.parent(i);
            if (p < 0) {
                continue;
            }
            double r = l.ringRadius(i) * zoom;
            if (r < 3) {
                continue;
            }
            int steps = Math.max(24, Math.min(128, (int) (r / 3)));
            double cx = sx(pos[p * 2]);
            double cy = sy(pos[p * 2 + 1]);
            for (int k = 0; k < steps; k++) {
                double a0 = k * 2 * Math.PI / steps;
                double a1 = (k + 1) * 2 * Math.PI / steps;
                lines.line(g, cx + Math.cos(a0) * r, cy + Math.sin(a0) * r, cx + Math.cos(a1) * r,
                        cy + Math.sin(a1) * r, 1, MapPalette.VOID_EDGE, width, height);
            }
        }
        drawLinks(g, l, seconds, animate);
        // bodies
        double mx = camX + (mouseX - width / 2.0) / zoom;
        double my = camY + (mouseY - height / 2.0 - 12) / zoom;
        hovered = l.hit(pos, mx, my, 3 / zoom);
        int here = l.here(ClientMap.dimensionId());
        for (int i = 0; i < l.size(); i++) {
            Payloads.Body b = l.body(i);
            int colour = StarChartLayout.kindColour(b.kind());
            if (!b.visited()) {
                colour = StarChartLayout.dimmed(colour);
            }
            double r = Math.max(1.5, l.radius(i) * zoom);
            int x = (int) Math.round(sx(pos[i * 2]));
            int y = (int) Math.round(sy(pos[i * 2 + 1]));
            if (b.kind() == StarChartLayout.STATION) {
                diamond(g, x, y, (int) Math.ceil(r) + 1, MapPalette.G_DARK);
                diamond(g, x, y, (int) Math.ceil(r), colour);
            } else {
                disc(g, x, y, r + 1, MapPalette.G_DARK);
                disc(g, x, y, r, colour);
            }
            if (i == hovered && enterable(b)) {
                ring(g, x, y, r + 3, MapPalette.TEXT);
            }
            if (i == here) {
                ring(g, x, y, r + 5, MapPalette.MAP_ACCENT_BRIGHT);
                String you = Component.translatable("gui.neromaps.starchart.here").getString();
                g.text(font, you, x - font.width(you) / 2, (int) (y - r - 16), MapPalette.MAP_ACCENT_BRIGHT);
            }
            if (l.depth(i) <= 1 || zoom >= 1.5 || i == hovered) {
                String n = name(b);
                g.text(font, n, x - font.width(n) / 2, (int) (y + r + 3),
                        b.visited() ? MapPalette.TEXT : MapPalette.TEXT_SECONDARY);
            }
        }
    }

    private void drawLinks(GuiGraphicsExtractor g, StarChartLayout l, double seconds, boolean animate) {
        Payloads.SystemChart c = laidOut;
        if (c == null) {
            return;
        }
        FlowGeometry.Pieces out = pieces;
        out.clear();
        for (Payloads.BodyLink link : c.links()) {
            int a = l.indexOf(link.from());
            int b = l.indexOf(link.to());
            if (a < 0 || b < 0) {
                continue;
            }
            segment[0] = (int) Math.round(sx(pos[a * 2]));
            segment[1] = (int) Math.round(sy(pos[a * 2 + 1]));
            segment[2] = (int) Math.round(sx(pos[b * 2]));
            segment[3] = (int) Math.round(sy(pos[b * 2 + 1]));
            int base = FlowGeometry.base(link.argb(), FlowGeometry.DEFAULT_COLOUR);
            int colour = FlowGeometry.colour(link.flow(), base, seconds, animate);
            double phase = FlowGeometry.phase(link.flow(), seconds, 1.0, animate);
            if (!FlowGeometry.emit(segment, -1, -1, width + 1, height + 1,
                    FlowGeometry.dashed(link.flow()) ? FlowGeometry.DASH_PX : 0, FlowGeometry.GAP_PX, phase, colour,
                    out)) {
                break;
            }
        }
        for (int i = 0; i < out.count; i++) {
            lines.line(g, out.x0[i], out.z0[i], out.x1[i], out.z1[i], 1, out.colour[i], width, height);
        }
    }

    private static void disc(GuiGraphicsExtractor g, int cx, int cy, double r, int argb) {
        int ri = (int) Math.ceil(r);
        for (int dy = -ri; dy <= ri; dy++) {
            double w = Math.sqrt(Math.max(0, r * r - dy * dy));
            int hw = (int) Math.round(w);
            if (hw > 0 || dy == 0) {
                g.fill(cx - hw, cy + dy, cx + hw + 1, cy + dy + 1, argb);
            }
        }
    }

    private static void diamond(GuiGraphicsExtractor g, int cx, int cy, int r, int argb) {
        for (int dy = -r; dy <= r; dy++) {
            int hw = r - Math.abs(dy);
            g.fill(cx - hw, cy + dy, cx + hw + 1, cy + dy + 1, argb);
        }
    }

    private void ring(GuiGraphicsExtractor g, int cx, int cy, double r, int argb) {
        int steps = Math.max(16, (int) (r * 1.5));
        for (int k = 0; k < steps; k++) {
            double a0 = k * 2 * Math.PI / steps;
            double a1 = (k + 1) * 2 * Math.PI / steps;
            lines.line(g, cx + Math.cos(a0) * r, cy + Math.sin(a0) * r, cx + Math.cos(a1) * r, cy + Math.sin(a1) * r,
                    1, argb, width, height);
        }
    }

    private void drawOverlay(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        controls.draw(g, font, mouseX, mouseY);
        String hint = Component.translatable("gui.neromaps.starchart.hint").getString();
        g.fill(2, height - 14, 8 + font.width(hint), height - 2, (MapPalette.PANEL & 0xFFFFFF) | 0xC0000000);
        g.text(font, hint, 5, height - 12, MapPalette.TEXT_SECONDARY);
        StarChartLayout l = layout;
        if (l == null || hovered < 0 || hovered >= l.size()) {
            return;
        }
        Payloads.Body b = l.body(hovered);
        String state;
        if (!b.visited()) {
            state = Component.translatable("gui.neromaps.starchart.unvisited").getString();
        } else if (enterable(b)) {
            state = Component.translatable("gui.neromaps.starchart.enter").getString();
        } else {
            state = Component.translatable("gui.neromaps.starchart.unmapped").getString();
        }
        String line1 = name(b);
        String line2 = Component.translatable(StarChartLayout.kindKey(b.kind())).getString() + " - " + state;
        int w = Math.max(font.width(line1), font.width(line2));
        int x = Math.min(mouseX + 10, width - w - 6);
        int y = Math.max(2, mouseY - 26);
        g.fill(x - 3, y - 3, x + w + 3, y + 22, (MapPalette.PANEL & 0xFFFFFF) | 0xE0000000);
        g.text(font, line1, x, y, MapPalette.TEXT);
        g.text(font, line2, x, y + 11, MapPalette.TEXT_SECONDARY);
    }

    /** Opens the world map on a body's dimension when it can be entered; true when it did. */
    private boolean enter(int i) {
        StarChartLayout l = layout;
        if (l == null || i < 0 || i >= l.size()) {
            return false;
        }
        Payloads.Body b = l.body(i);
        if (!enterable(b)) {
            return false;
        }
        ClientMap.setScreen(Minecraft.getInstance(), new WorldMapScreen(b.dimension()));
        return true;
    }

    private boolean click(int button) {
        if (button != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (enter(hovered)) {
            return true;
        }
        dragging = true;
        return true;
    }

    private void drag(double dx, double dy) {
        StarChartLayout l = layout;
        camX -= dx / zoom;
        camY -= dy / zoom;
        if (l != null) {
            camX = l.clampPan(camX);
            camY = l.clampPan(camY);
        }
    }

    private boolean scroll(double mx, double my, double scrollY) {
        if (scrollY > 0 && enter(hovered)) {
            return true;
        }
        double wx = camX + (mx - width / 2.0) / zoom;
        double wy = camY + (my - height / 2.0 - 12) / zoom;
        double next = StarChartLayout.clampZoom(zoom * (scrollY > 0 ? 1.25 : scrollY < 0 ? 0.8 : 1));
        if (next != zoom) {
            zoom = next;
            camX = wx - (mx - width / 2.0) / zoom;
            camY = wy - (my - height / 2.0 - 12) / zoom;
            StarChartLayout l = layout;
            if (l != null) {
                camX = l.clampPan(camX);
                camY = l.clampPan(camY);
            }
        }
        return true;
    }

    private boolean key(boolean worldMap, boolean starChart) {
        if (worldMap) {
            ClientMap.setScreen(Minecraft.getInstance(), new WorldMapScreen());
            return true;
        }
        if (starChart) {
            onClose();
            return true;
        }
        return false;
    }

    //? if >=26.1 {
    //? if >=26.4 {
    /*@Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
    *///?} else {
    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    //?}
        draw(g, mouseX, mouseY);
    }

    //? if >=26.4 {
    /*@Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
    *///?} else {
    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    //?}
        //? if >=26.4 {
        /*super.extractRenderState(g);
        *///?} else {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        //?}
        drawOverlay(g, mouseX, mouseY);
    }
    //?} else if >=1.20.2 {
    /*@Override
    public void renderBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        draw(g, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        drawOverlay(g, mouseX, mouseY);
    }
    *///?} else {
    /*@Override
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        draw(g, mouseX, mouseY);
        super.render(g, mouseX, mouseY, partialTick);
        drawOverlay(g, mouseX, mouseY);
    }
    *///?}

    //? if >=1.21.9 {
    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        return click(event.button());
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        dragging = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        if (dragging) {
            drag(dx, dy);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (key(MapKeys.WORLD_MAP.matches(event), MapKeys.STAR_CHART.matches(event))) {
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
        return click(button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            drag(dx, dy);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key(MapKeys.WORLD_MAP.matches(key, scan), MapKeys.STAR_CHART.matches(key, scan))) {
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
        return scroll(mx, my, scrollY);
    }
}

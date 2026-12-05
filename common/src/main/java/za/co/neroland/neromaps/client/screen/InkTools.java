package za.co.neroland.neromaps.client.screen;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.client.ClientInk;
import za.co.neroland.neromaps.client.ClientMap;
import za.co.neroland.neromaps.client.ClientState;
import za.co.neroland.neromaps.colour.MapPalette;
import za.co.neroland.neromaps.engine.InkGeometry;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.platform.Services;
import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.InkLimits;
import za.co.neroland.neromaps.store.InkSheet;

/**
 * The world map's ink: draws every visible sheet of the viewed dimension and runs the Pen, Zone, Note and Eraser
 * tools on the selected own sheet (the Eraser removes everything it is dragged over; a right click removes the item
 * under the pointer; Undo removes the last item). A finished stroke is simplified here and sent as one
 * {@code InkAdd}; every removal is one {@code InkEdit}, one in flight at a time. The server validates each and sends
 * the whole sheet back, which is what gets drawn. Drawing reuses preallocated buffers, so a frame allocates nothing.
 * Client only.
 */
final class InkTools {

    /** Raw pen points kept while drawing (simplified to {@link InkLimits#MAX_POINTS} on release). */
    private static final int MAX_RAW = 2048;
    /** Eraser reach and the zone close snap, in GUI pixels. */
    private static final double ERASER_PX = 5;
    private static final double CLOSE_PX = 6;

    private final int[] raw = new int[MAX_RAW * 2];
    private int rawCount;
    private boolean penDown;
    private final int[] zone = new int[InkLimits.MAX_POINTS * 2];
    private int zoneCount;
    /** Scanline crossings for zone fills (one per edge at most). */
    private final double[] crossings = new double[InkLimits.MAX_POINTS];
    /** Line clipping scratch. */
    private final double[] clipP = new double[4];
    private final double[] clipQ = new double[4];
    /** Where the dragged eraser has been; worked off one removal at a time ({@link #pump}). */
    private final za.co.neroland.neromaps.engine.EraseTrail trail = new za.co.neroland.neromaps.engine.EraseTrail();
    private boolean erasing;

    private static ClientInk ink() {
        return ClientState.INSTANCE.ink();
    }

    static boolean allowed() {
        return ClientState.INSTANCE.allows(PolicySnapshot.Feature.MAP_INK);
    }

    /** True while a tool is active (left button draws, right or middle button pans). */
    boolean active() {
        return ink().tool != ClientInk.Tool.NONE && allowed();
    }

    /** The selected own sheet when it belongs to {@code dim}, else null (nothing can be drawn there). */
    static @Nullable InkSheet target(String dim) {
        InkSheet s = ink().selectedSheet();
        return s != null && s.dimension().equals(dim) ? s : null;
    }

    /** Drops any stroke or zone in progress. */
    void cancel() {
        penDown = false;
        rawCount = 0;
        zoneCount = 0;
        erasing = false;
        trail.clear();
    }

    boolean zoneInProgress() {
        return zoneCount > 0;
    }

    // --- input ---------------------------------------------------------------------------------------------------

    /**
     * A left press on the map at world position (wx, wz). Returns true when a tool took it.
     *
     * @param ppb GUI pixels per block
     */
    boolean press(Screen parent, String dim, double wx, double wz, float ppb) {
        if (!active()) {
            return false;
        }
        InkSheet sheet = target(dim);
        if (sheet == null) {
            return true; // a tool is on but nothing to draw on: the panel says why
        }
        int bx = InkLimits.clampCoord((int) Math.floor(wx));
        int bz = InkLimits.clampCoord((int) Math.floor(wz));
        ClientInk in = ink();
        switch (in.tool) {
            case PEN -> {
                penDown = true;
                rawCount = 0;
                addRaw(bx, bz);
            }
            case ZONE -> {
                if (zoneCount >= 3) {
                    double dx = (zone[0] + 0.5 - wx) * ppb;
                    double dz = (zone[1] + 0.5 - wz) * ppb;
                    if (dx * dx + dz * dz <= CLOSE_PX * CLOSE_PX) {
                        finishZone(sheet);
                        return true;
                    }
                }
                if (zoneCount < InkLimits.MAX_POINTS
                        && (zoneCount == 0 || zone[zoneCount * 2 - 2] != bx || zone[zoneCount * 2 - 1] != bz)) {
                    zone[zoneCount * 2] = bx;
                    zone[zoneCount * 2 + 1] = bz;
                    zoneCount++;
                }
            }
            case NOTE -> ClientMap.setScreen(Minecraft.getInstance(),
                    new InkNoteScreen(sheet.id(), 0xFF000000 | in.colour, bx, bz, parent));
            case ERASER -> {
                erasing = true;
                trail.add(wx, wz, ERASER_PX / Math.max(1e-3, ppb));
                pump(dim);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /** The left button moved while held: the pen adds points, the eraser removes every item it passes over. */
    void dragTo(String dim, double wx, double wz, float ppb) {
        if (penDown) {
            addRaw(InkLimits.clampCoord((int) Math.floor(wx)), InkLimits.clampCoord((int) Math.floor(wz)));
        } else if (erasing && ink().tool == ClientInk.Tool.ERASER) {
            trail.add(wx, wz, ERASER_PX / Math.max(1e-3, ppb));
            pump(dim);
        }
    }

    /**
     * Sends the next removal the eraser's trail calls for, when the last one has come back (one in flight, paced under
     * the server's edit limit). Called on input and once a frame, so a drag finishes after the button is up.
     */
    void pump(String dim) {
        if (trail.size() == 0) {
            return;
        }
        InkSheet sheet = target(dim);
        if (sheet == null || !allowed()) {
            trail.clear();
            return;
        }
        ClientInk in = ink();
        long now = System.currentTimeMillis();
        if (!in.mayEdit(now)) {
            return;
        }
        List<InkItem> items = sheet.items();
        int i = trail.next(items);
        if (i >= 0) {
            remove(sheet, i);
            in.edited(now);
        }
    }

    /** Sends the removal of item {@code i} of {@code sheet} (the server checks its hash: a stale index is refused). */
    private static void remove(InkSheet sheet, int i) {
        List<InkItem> items = sheet.items();
        if (i < 0 || i >= items.size()) {
            return;
        }
        Services.NETWORK.sendToServer(new Payloads.InkEdit(Payloads.InkEdit.REMOVE_ITEM, sheet.id(), "", "", 0, true,
                i, items.get(i).contentHash()));
    }

    /**
     * A right click on the map while an ink tool is active: removes the topmost item of the selected sheet under the
     * pointer. Returns true when there was one (otherwise the right button pans).
     */
    boolean removeAt(String dim, double wx, double wz, float ppb) {
        InkSheet sheet = target(dim);
        if (!active() || sheet == null) {
            return false;
        }
        int i = InkGeometry.hitIndex(sheet.items(), wx, wz, ERASER_PX / Math.max(1e-3, ppb));
        if (i < 0) {
            return false;
        }
        ClientInk in = ink();
        long now = System.currentTimeMillis();
        if (in.mayEdit(now)) {
            remove(sheet, i);
            in.edited(now);
        }
        return true;
    }

    /** Undo: removes the last item added to the selected sheet. Returns true when there was one to remove. */
    static boolean undo() {
        ClientInk in = ink();
        InkSheet sheet = in.selectedSheet();
        int i = ClientInk.lastIndex(sheet);
        if (sheet == null || i < 0 || !allowed()) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (in.mayEdit(now)) {
            remove(sheet, i);
            in.edited(now);
        }
        return true;
    }

    /** The left button came up: a pen stroke ends and is sent; the eraser's trail is still worked off. */
    void release(String dim, float ppb) {
        erasing = false;
        if (!penDown) {
            return;
        }
        penDown = false;
        InkSheet sheet = target(dim);
        int n = rawCount;
        rawCount = 0;
        if (sheet == null || n < 2) {
            return;
        }
        int[] pts = InkGeometry.simplifyStroke(java.util.Arrays.copyOf(raw, n * 2), 1.0 / Math.max(1e-3, ppb));
        if (pts.length / 2 < InkLimits.MIN_STROKE_POINTS) {
            return;
        }
        ClientInk in = ink();
        Services.NETWORK.sendToServer(new Payloads.InkAdd(sheet.id(),
                InkItem.stroke(in.colour, in.width, pts)));
    }

    /** Enter: closes the zone in progress. Returns true when there was one. */
    boolean confirm(String dim) {
        InkSheet sheet = target(dim);
        if (zoneCount == 0) {
            return false;
        }
        if (sheet != null && zoneCount >= InkLimits.MIN_ZONE_POINTS) {
            finishZone(sheet);
        } else {
            zoneCount = 0;
        }
        return true;
    }

    private void finishZone(InkSheet sheet) {
        int[] pts = java.util.Arrays.copyOf(zone, zoneCount * 2);
        zoneCount = 0;
        Services.NETWORK.sendToServer(new Payloads.InkAdd(sheet.id(), InkItem.zone(ink().colour, pts)));
    }

    private void addRaw(int bx, int bz) {
        if (rawCount > 0 && raw[rawCount * 2 - 2] == bx && raw[rawCount * 2 - 1] == bz) {
            return;
        }
        if (rawCount < MAX_RAW) {
            raw[rawCount * 2] = bx;
            raw[rawCount * 2 + 1] = bz;
            rawCount++;
        }
    }

    // --- drawing -------------------------------------------------------------------------------------------------

    /** Every visible sheet of {@code dim}, then the stroke or zone in progress. */
    void draw(GuiGraphicsExtractor g, Font font, String dim, double left, double top, float ppb, int width,
            int height, int mouseX, int mouseY) {
        pump(dim);
        List<InkSheet> sheets = ink().visible(dim);
        for (int s = 0; s < sheets.size(); s++) {
            List<InkItem> items = sheets.get(s).items();
            for (int i = 0; i < items.size(); i++) {
                item(g, font, items.get(i), left, top, ppb, width, height);
            }
        }
        if (!allowed()) {
            return;
        }
        int argb = 0xFF000000 | ink().colour;
        if (penDown) {
            for (int i = 0; i + 1 < rawCount; i++) {
                line(g, sx(raw[i * 2], left, ppb), sy(raw[i * 2 + 1], top, ppb), sx(raw[i * 2 + 2], left, ppb),
                        sy(raw[i * 2 + 3], top, ppb), ink().width, argb, width, height);
            }
        }
        if (zoneCount > 0) {
            for (int i = 0; i + 1 < zoneCount; i++) {
                line(g, sx(zone[i * 2], left, ppb), sy(zone[i * 2 + 1], top, ppb), sx(zone[i * 2 + 2], left, ppb),
                        sy(zone[i * 2 + 3], top, ppb), 1, argb, width, height);
            }
            int last = (zoneCount - 1) * 2;
            line(g, sx(zone[last], left, ppb), sy(zone[last + 1], top, ppb), mouseX, mouseY, 1,
                    (argb & 0xFFFFFF) | 0x90000000, width, height);
            double fx = sx(zone[0], left, ppb);
            double fz = sy(zone[1], top, ppb);
            g.fill((int) fx - 2, (int) fz - 2, (int) fx + 3, (int) fz + 3, argb);
        }
    }

    private static double sx(int bx, double left, float ppb) {
        return (bx + 0.5 - left) * ppb;
    }

    private static double sy(int bz, double top, float ppb) {
        return (bz + 0.5 - top) * ppb;
    }

    private void item(GuiGraphicsExtractor g, Font font, InkItem it, double left, double top, float ppb, int width,
            int height) {
        int n = it.pointCount();
        if (n <= 0) {
            return; // never sent by the server; guarded so one bad item cannot break the map's frame
        }
        int argb = 0xFF000000 | it.colour();
        // cull by bounds first
        double x0 = (it.minX() - left) * ppb;
        double z0 = (it.minZ() - top) * ppb;
        double x1 = (it.maxX() + 1 - left) * ppb;
        double z1 = (it.maxZ() + 1 - top) * ppb;
        if (x1 < -64 || z1 < -16 || x0 > width + 4 || z0 > height + 4) {
            return;
        }
        switch (it.kind()) {
            case STROKE -> {
                for (int i = 0; i + 1 < n; i++) {
                    line(g, sx(it.x(i), left, ppb), sy(it.z(i), top, ppb), sx(it.x(i + 1), left, ppb),
                            sy(it.z(i + 1), top, ppb), it.width(), argb, width, height);
                }
            }
            case ZONE -> {
                if (n < 3) {
                    return;
                }
                fillZone(g, it, left, top, ppb, (argb & 0xFFFFFF) | (InkLimits.ZONE_FILL_ALPHA << 24), height);
                for (int i = 0; i < n; i++) {
                    int j = (i + 1) % n;
                    line(g, sx(it.x(i), left, ppb), sy(it.z(i), top, ppb), sx(it.x(j), left, ppb),
                            sy(it.z(j), top, ppb), 1, argb, width, height);
                }
            }
            case NOTE -> {
                int x = (int) Math.round(sx(it.x(0), left, ppb));
                int y = (int) Math.round(sy(it.z(0), top, ppb));
                g.fill(x - 2, y - 2, x + 3, y + 3, 0xFF1A1D22);
                g.fill(x - 1, y - 1, x + 2, y + 2, argb);
                if (!it.text().isEmpty()) {
                    int tw = font.width(it.text());
                    g.fill(x + 4, y - 5, x + 8 + tw, y + 6, (MapPalette.PANEL & 0xFFFFFF) | 0xB0000000);
                    g.text(font, it.text(), x + 6, y - 3, MapPalette.TEXT);
                }
            }
            default -> { }
        }
    }

    /**
     * A line of {@code w} GUI pixels from (ax, ay) to (bx, by), clipped to the screen first. The world map's one line
     * routine: ink, flow lines and the Lifeline ring all draw through it.
     */
    void line(GuiGraphicsExtractor g, double ax, double ay, double bx, double by, int w, int argb,
            int width, int height) {
        // Liang-Barsky against the screen (plus the pen's width), so an off-screen segment costs nothing
        double t0 = 0;
        double t1 = 1;
        double dx = bx - ax;
        double dy = by - ay;
        double[] p = clipP;
        double[] q = clipQ;
        p[0] = -dx;
        p[1] = dx;
        p[2] = -dy;
        p[3] = dy;
        q[0] = ax + w;
        q[1] = width + w - ax;
        q[2] = ay + w;
        q[3] = height + w - ay;
        for (int k = 0; k < 4; k++) {
            if (p[k] == 0) {
                if (q[k] < 0) {
                    return;
                }
            } else {
                double r = q[k] / p[k];
                if (p[k] < 0) {
                    t0 = Math.max(t0, r);
                } else {
                    t1 = Math.min(t1, r);
                }
            }
        }
        if (t0 > t1) {
            return;
        }
        double sx0 = ax + dx * t0;
        double sy0 = ay + dy * t0;
        double sx1 = ax + dx * t1;
        double sy1 = ay + dy * t1;
        int steps = (int) Math.max(1, Math.ceil(Math.max(Math.abs(sx1 - sx0), Math.abs(sy1 - sy0))));
        int half = (w - 1) / 2;
        for (int i = 0; i <= steps; i++) {
            int x = (int) Math.floor(sx0 + (sx1 - sx0) * i / steps) - half;
            int y = (int) Math.floor(sy0 + (sy1 - sy0) * i / steps) - half;
            g.fill(x, y, x + w, y + w, argb);
        }
    }

    /** Even-odd scanline fill of a zone, one {@code fill} per span, clipped to the screen rows. */
    private void fillZone(GuiGraphicsExtractor g, InkItem it, double left, double top, float ppb, int argb,
            int height) {
        int n = it.pointCount();
        int yMin = Math.max(0, (int) Math.floor((it.minZ() + 0.5 - top) * ppb));
        int yMax = Math.min(height, (int) Math.ceil((it.maxZ() + 0.5 - top) * ppb));
        for (int y = yMin; y < yMax; y++) {
            double wz = top + (y + 0.5) / ppb;
            int c = 0;
            for (int i = 0, j = n - 1; i < n; j = i++) {
                double zi = it.z(i) + 0.5;
                double zj = it.z(j) + 0.5;
                if ((zi > wz) != (zj > wz)) {
                    double xi = it.x(i) + 0.5;
                    double xj = it.x(j) + 0.5;
                    double wx = xi + (wz - zi) * (xj - xi) / (zj - zi);
                    if (c < crossings.length) {
                        crossings[c++] = (wx - left) * ppb;
                    }
                }
            }
            // insertion sort: at most one crossing per edge, and few edges
            for (int a = 1; a < c; a++) {
                double v = crossings[a];
                int b = a - 1;
                while (b >= 0 && crossings[b] > v) {
                    crossings[b + 1] = crossings[b];
                    b--;
                }
                crossings[b + 1] = v;
            }
            for (int k = 0; k + 1 < c; k += 2) {
                int xa = (int) Math.round(crossings[k]);
                int xb = (int) Math.round(crossings[k + 1]);
                if (xb > xa) {
                    g.fill(xa, y, xb, y + 1, argb);
                }
            }
        }
    }
}

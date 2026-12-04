package za.co.neroland.neromaps.engine;

import za.co.neroland.neromaps.colour.MapPalette;
import za.co.neroland.neromaps.settings.MinimapSettings.Border;

/**
 * The minimap's whole per-frame CPU path: the surface geometry (one quad or a 64-wedge fan) and the overlay batch
 * (frame, north mark, flow lines, ink, the Lifeline ring and safe-point mark, markers, player arrow). Preallocated;
 * {@link #update} allocates nothing. Markers are world positions added by layer code (none beyond the player at this
 * level); they are projected, rotated with the map and culled to the shape. Flow-line pieces (layer lines, already
 * dashed by {@link FlowGeometry}) and ink segments (map ink strokes and zone outlines) are projected the same way,
 * clipped to the shape and drawn under the markers, never taking the room the Lifeline, the markers and the arrow
 * need. The Lifeline ring is centred on the player, so it is built in screen space by {@link RangeGeometry}.
 */
public final class MinimapFrame {

    public static final int MARKER_CAPACITY = 256;
    public static final int OVERLAY_CAPACITY = 2048;
    /** Quads kept free for the Lifeline (ring and safe-point mark) whatever the lines and ink take. */
    static final int LIFELINE_RESERVE = RangeGeometry.RING_SEGMENTS + 2;

    public final MinimapGeometry surface = new MinimapGeometry();
    public final QuadBatch overlay = new QuadBatch(OVERLAY_CAPACITY);

    private final double[] markerX = new double[MARKER_CAPACITY];
    private final double[] markerZ = new double[MARKER_CAPACITY];
    private final int[] markerColour = new int[MARKER_CAPACITY];
    private int markers;

    public float markerHalf = 3f;

    public static final int INK_CAPACITY = 768;
    private final double[] inkX0 = new double[INK_CAPACITY];
    private final double[] inkZ0 = new double[INK_CAPACITY];
    private final double[] inkX1 = new double[INK_CAPACITY];
    private final double[] inkZ1 = new double[INK_CAPACITY];
    private final int[] inkColour = new int[INK_CAPACITY];
    private final float[] inkWidth = new float[INK_CAPACITY];
    private int inkSegments;
    /** Clipping results (screen offsets from the centre). */
    private float clipAx;
    private float clipAy;
    private float clipBx;
    private float clipBy;
    private final float[] clipEdges = new float[8];

    /** Layer-line pieces this frame (block coordinates, already dashed and coloured), at most the minimap's cap. */
    public final FlowGeometry.Pieces lines = new FlowGeometry.Pieces(FlowGeometry.MINIMAP_CAP);
    /** Line width in GUI pixels. */
    public float lineWidth = 1.5f;

    /** The Lifeline ring's radius in blocks (0 = no ring) and colour. */
    public double ringBlocks;
    public int ringColour;
    /** The nearest safe point (block coordinates) and its mark's colour, when {@link #safeShown}. */
    public boolean safeShown;
    public int safeX;
    public int safeZ;
    public int safeColour;
    private final float[] ringOut = new float[RangeGeometry.RING_SEGMENTS * RangeGeometry.RING_STRIDE];
    private final float[] markOut = new float[4];

    /** Most located alerts and pings drawn on the minimap at once. */
    public static final int ALERT_CAPACITY = 16;
    /** Quads one alert may take (halo and diamond, or outline and arrow). */
    static final int ALERT_QUADS = 2;
    private final double[] alertX = new double[ALERT_CAPACITY];
    private final double[] alertZ = new double[ALERT_CAPACITY];
    private final int[] alertColour = new int[ALERT_CAPACITY];
    private final float[] alertPulse = new float[ALERT_CAPACITY];
    private int alerts;
    private final float[] alertOut = new float[4];

    /** Most field (heat map) cells drawn on the minimap, nearest the player first. */
    public static final int FIELD_CAPACITY = 256;
    private final int[] fieldCx = new int[FIELD_CAPACITY];
    private final int[] fieldCz = new int[FIELD_CAPACITY];
    private final int[] fieldColour = new int[FIELD_CAPACITY];
    private int fieldCells;

    public void clearField() {
        fieldCells = 0;
    }

    /** Adds one chunk's field cell (ARGB, alpha already the field opacity); false once full. */
    public boolean addFieldCell(int chunkX, int chunkZ, int argb) {
        if (fieldCells >= FIELD_CAPACITY) {
            return false;
        }
        fieldCx[fieldCells] = chunkX;
        fieldCz[fieldCells] = chunkZ;
        fieldColour[fieldCells] = argb;
        fieldCells++;
        return true;
    }

    public int fieldCount() {
        return fieldCells;
    }

    /**
     * The field cells under everything else: each chunk as one quad, rotated with the map, drawn only when all four
     * corners are inside the map's shape (a cell cut by the rim is left out rather than spilling over the frame).
     */
    private void field(QuadBatch b, boolean round, float cx, float cy, float radius, double px, double pz,
            float zoom, float sin, float cos, int keep) {
        float r = radius - 0.5f;
        float rSq = r * r;
        for (int i = 0; i < fieldCells && b.quads < b.capacity - keep; i++) {
            float x0 = (float) (fieldCx[i] * 16.0 - px) * zoom;
            float z0 = (float) (fieldCz[i] * 16.0 - pz) * zoom;
            float x1 = x0 + 16f * zoom;
            float z1 = z0 + 16f * zoom;
            float ax = x0 * cos + z0 * sin;
            float ay = -x0 * sin + z0 * cos;
            float bx = x0 * cos + z1 * sin;
            float by = -x0 * sin + z1 * cos;
            float qx = x1 * cos + z1 * sin;
            float qy = -x1 * sin + z1 * cos;
            float dx = x1 * cos + z0 * sin;
            float dy = -x1 * sin + z0 * cos;
            if (!inside(ax, ay, round, r, rSq) || !inside(bx, by, round, r, rSq) || !inside(qx, qy, round, r, rSq)
                    || !inside(dx, dy, round, r, rSq)) {
                continue;
            }
            b.quad(cx + ax, cy + ay, cx + bx, cy + by, cx + qx, cy + qy, cx + dx, cy + dy, Sprites.WHITE_U0,
                    Sprites.WHITE_V0, Sprites.WHITE_U0, Sprites.WHITE_V1, Sprites.WHITE_U1, Sprites.WHITE_V1,
                    Sprites.WHITE_U1, Sprites.WHITE_V0, fieldColour[i]);
        }
    }

    // --- floor plans -------------------------------------------------------------------------------------------

    /** Most rooms of one floor drawn on the minimap (nearest first, as {@link FloorPlans} hands them over). */
    public static final int PLAN_CAPACITY = 64;
    /** Most quads the floor plan may use, fills and outlines together. */
    public static final int PLAN_QUADS = 768;
    /** Screen pixels per fill cell (a room is filled in strips of cells this tall). */
    static final float PLAN_CELL_PX = 4f;
    private final int[] planShape = new int[PLAN_CAPACITY];
    private final int[][] planCoords = new int[PLAN_CAPACITY][];
    private final int[] planFill = new int[PLAN_CAPACITY];
    private final int[] planLine = new int[PLAN_CAPACITY];
    private int planRooms;

    public void clearPlan() {
        planRooms = 0;
    }

    /** Adds one room of the current floor (Core area shape and coordinates); false once full. */
    public boolean addPlanRoom(int shape, int[] coords, int fill, int line) {
        if (planRooms >= PLAN_CAPACITY || coords == null) {
            return false;
        }
        planShape[planRooms] = shape;
        planCoords[planRooms] = coords;
        planFill[planRooms] = fill;
        planLine[planRooms] = line;
        planRooms++;
        return true;
    }

    public int planCount() {
        return planRooms;
    }

    /**
     * The floor plan's rooms: each room filled in horizontal strips (one quad per run of covered cells, a run cut back
     * until its four corners are inside the map's shape, so nothing spills over the frame), then its outline as clipped
     * segments. Under the lines, ink, markers and the player arrow; at most {@link #PLAN_QUADS} quads.
     */
    private void plan(QuadBatch b, boolean round, float cx, float cy, float radius, double px, double pz,
            float zoom, float sin, float cos, int keep) {
        if (planRooms == 0) {
            return;
        }
        int budget = Math.min(b.capacity - keep, b.quads + PLAN_QUADS);
        float r = radius - 0.5f;
        float rSq = r * r;
        double cell = Math.max(1.0, Math.ceil(PLAN_CELL_PX / zoom));
        double reach = radius / zoom * 1.4143;
        for (int i = 0; i < planRooms && b.quads < budget; i++) {
            int[] c = planCoords[i];
            int shape = planShape[i];
            int[] box = FloorPlans.box(shape, c);
            if (box == null) {
                continue;
            }
            double minX = Math.max(box[0], px - reach);
            double minZ = Math.max(box[1], pz - reach);
            double maxX = Math.min(box[2] + 1.0, px + reach);
            double maxZ = Math.min(box[3] + 1.0, pz + reach);
            if (minX >= maxX || minZ >= maxZ) {
                continue;
            }
            for (double z0 = minZ; z0 < maxZ && b.quads < budget; z0 += cell) {
                double z1 = Math.min(maxZ, z0 + cell);
                double zc = (z0 + z1) * 0.5;
                double runStart = Double.NaN;
                for (double x0 = minX; x0 <= maxX && b.quads < budget; x0 += cell) {
                    double x1 = Math.min(maxX, x0 + cell);
                    boolean in = x0 < maxX && FloorPlans.inside(shape, c, (x0 + x1) * 0.5, zc);
                    if (in && Double.isNaN(runStart)) {
                        runStart = x0;
                    } else if (!in && !Double.isNaN(runStart)) {
                        strip(b, round, r, rSq, cx, cy, px, pz, zoom, sin, cos, runStart, Math.min(maxX, x0), z0, z1,
                                cell, planFill[i]);
                        runStart = Double.NaN;
                    }
                }
                if (!Double.isNaN(runStart)) {
                    strip(b, round, r, rSq, cx, cy, px, pz, zoom, sin, cos, runStart, maxX, z0, z1, cell, planFill[i]);
                }
            }
        }
        float limit = radius - 1f;
        for (int i = 0; i < planRooms && b.quads < budget; i++) {
            outline(b, round, limit, cx, cy, px, pz, zoom, sin, cos, planShape[i], planCoords[i], planLine[i], budget);
        }
    }

    /** One strip of a room's fill, trimmed cell by cell from both ends until it lies wholly inside the map. */
    private void strip(QuadBatch b, boolean round, float r, float rSq, float cx, float cy, double px, double pz,
            float zoom, float sin, float cos, double xa, double xb, double z0, double z1, double cell, int argb) {
        while (xb - xa > 1e-6) {
            float ax = (float) (xa - px) * zoom;
            float bx = (float) (xb - px) * zoom;
            float az = (float) (z0 - pz) * zoom;
            float bz = (float) (z1 - pz) * zoom;
            float p0x = ax * cos + az * sin;
            float p0y = -ax * sin + az * cos;
            float p1x = ax * cos + bz * sin;
            float p1y = -ax * sin + bz * cos;
            float p2x = bx * cos + bz * sin;
            float p2y = -bx * sin + bz * cos;
            float p3x = bx * cos + az * sin;
            float p3y = -bx * sin + az * cos;
            boolean aIn = inside(p0x, p0y, round, r, rSq) && inside(p1x, p1y, round, r, rSq);
            boolean bIn = inside(p2x, p2y, round, r, rSq) && inside(p3x, p3y, round, r, rSq);
            if (aIn && bIn) {
                b.quad(cx + p0x, cy + p0y, cx + p1x, cy + p1y, cx + p2x, cy + p2y, cx + p3x, cy + p3y,
                        Sprites.WHITE_U0, Sprites.WHITE_V0, Sprites.WHITE_U0, Sprites.WHITE_V1, Sprites.WHITE_U1,
                        Sprites.WHITE_V1, Sprites.WHITE_U1, Sprites.WHITE_V0, argb);
                return;
            }
            if (!aIn) {
                xa = Math.min(xb, xa + cell);
            }
            if (!bIn) {
                xb = Math.max(xa, xb - cell);
            }
        }
    }

    /** A room's outline (rectangle, circle as 32 sides, polygon, or the outer edges of a chunk set), clipped. */
    private void outline(QuadBatch b, boolean round, float limit, float cx, float cy, double px, double pz, float zoom,
            float sin, float cos, int shape, int[] c, int argb, int budget) {
        switch (shape) {
            case FloorPlans.RECT -> {
                if (c.length < 4) {
                    return;
                }
                double x0 = c[0];
                double z0 = c[1];
                double x1 = c[2] + 1.0;
                double z1 = c[3] + 1.0;
                edge(b, round, limit, cx, cy, px, pz, zoom, sin, cos, x0, z0, x1, z0, argb, budget);
                edge(b, round, limit, cx, cy, px, pz, zoom, sin, cos, x1, z0, x1, z1, argb, budget);
                edge(b, round, limit, cx, cy, px, pz, zoom, sin, cos, x1, z1, x0, z1, argb, budget);
                edge(b, round, limit, cx, cy, px, pz, zoom, sin, cos, x0, z1, x0, z0, argb, budget);
            }
            case FloorPlans.CIRCLE -> {
                if (c.length < 3) {
                    return;
                }
                double ox = c[0] + 0.5;
                double oz = c[1] + 0.5;
                int n = 32;
                for (int k = 0; k < n; k++) {
                    double a0 = Math.PI * 2 * k / n;
                    double a1 = Math.PI * 2 * (k + 1) / n;
                    edge(b, round, limit, cx, cy, px, pz, zoom, sin, cos, ox + Math.cos(a0) * c[2],
                            oz + Math.sin(a0) * c[2], ox + Math.cos(a1) * c[2], oz + Math.sin(a1) * c[2], argb, budget);
                }
            }
            case FloorPlans.POLYGON -> {
                int n = c.length / 2;
                for (int k = 0; k < n; k++) {
                    int m = (k + 1) % n;
                    edge(b, round, limit, cx, cy, px, pz, zoom, sin, cos, c[k * 2], c[k * 2 + 1], c[m * 2],
                            c[m * 2 + 1], argb, budget);
                }
            }
            case FloorPlans.CHUNKS -> {
                int n = c.length / 2;
                for (int k = 0; k < n; k++) {
                    int qx = c[k * 2];
                    int qz = c[k * 2 + 1];
                    double x0 = qx * 16.0;
                    double z0 = qz * 16.0;
                    if (!hasChunk(c, qx, qz - 1)) {
                        edge(b, round, limit, cx, cy, px, pz, zoom, sin, cos, x0, z0, x0 + 16, z0, argb, budget);
                    }
                    if (!hasChunk(c, qx + 1, qz)) {
                        edge(b, round, limit, cx, cy, px, pz, zoom, sin, cos, x0 + 16, z0, x0 + 16, z0 + 16, argb,
                                budget);
                    }
                    if (!hasChunk(c, qx, qz + 1)) {
                        edge(b, round, limit, cx, cy, px, pz, zoom, sin, cos, x0, z0 + 16, x0 + 16, z0 + 16, argb,
                                budget);
                    }
                    if (!hasChunk(c, qx - 1, qz)) {
                        edge(b, round, limit, cx, cy, px, pz, zoom, sin, cos, x0, z0, x0, z0 + 16, argb, budget);
                    }
                }
            }
            default -> { }
        }
    }

    private static boolean hasChunk(int[] c, int x, int z) {
        for (int k = 0; k + 1 < c.length; k += 2) {
            if (c[k] == x && c[k + 1] == z) {
                return true;
            }
        }
        return false;
    }

    private void edge(QuadBatch b, boolean round, float limit, float cx, float cy, double px, double pz, float zoom,
            float sin, float cos, double x0, double z0, double x1, double z1, int argb, int budget) {
        if (b.quads >= budget) {
            return;
        }
        float ax = (float) (x0 - px) * zoom;
        float az = (float) (z0 - pz) * zoom;
        float bx = (float) (x1 - px) * zoom;
        float bz = (float) (z1 - pz) * zoom;
        if (clip(ax * cos + az * sin, -ax * sin + az * cos, bx * cos + bz * sin, -bx * sin + bz * cos, round, limit)) {
            segment(b, cx + clipAx, cy + clipAy, cx + clipBx, cy + clipBy, 1f, argb);
        }
    }

    /** True when a screen offset from the centre is inside the map's shape. */
    static boolean inside(float x, float y, boolean round, float r, float rSq) {
        return round ? x * x + y * y <= rSq : Math.abs(x) <= r && Math.abs(y) <= r;
    }

    public void clearAlerts() {
        alerts = 0;
    }

    /**
     * One located alert or ping at a world position (blocks), in its severity colour, with its pulse factor now
     * ({@code 1} steady). Alerts of other dimensions are never added.
     */
    public void addAlert(double x, double z, int argb, float pulse) {
        if (alerts < ALERT_CAPACITY) {
            alertX[alerts] = x;
            alertZ[alerts] = z;
            alertColour[alerts] = argb;
            alertPulse[alerts] = pulse;
            alerts++;
        }
    }

    public int alertCount() {
        return alerts;
    }

    /** No Lifeline this frame. */
    public void clearLifeline() {
        ringBlocks = 0;
        safeShown = false;
    }

    public void clearInk() {
        inkSegments = 0;
    }

    /** One ink segment between two world positions (blocks), {@code width} GUI pixels wide. */
    public void addInk(double x0, double z0, double x1, double z1, int argb, float width) {
        if (inkSegments < INK_CAPACITY) {
            inkX0[inkSegments] = x0;
            inkZ0[inkSegments] = z0;
            inkX1[inkSegments] = x1;
            inkZ1[inkSegments] = z1;
            inkColour[inkSegments] = argb;
            inkWidth[inkSegments] = width;
            inkSegments++;
        }
    }

    public int inkCount() {
        return inkSegments;
    }

    public void clearMarkers() {
        markers = 0;
    }

    public void addMarker(double x, double z, int argb) {
        if (markers < MARKER_CAPACITY) {
            markerX[markers] = x;
            markerZ[markers] = z;
            markerColour[markers] = argb;
            markers++;
        }
    }

    public int markerCount() {
        return markers;
    }

    /**
     * Which of Fable's frame textures are in the sprite sheet right now (filled by {@code MinimapHud}). When a piece
     * is missing the frame falls back to the procedural geometry, so a resource pack can never break the minimap.
     */
    public static final class FrameArt {
        /** Square nine-slice present: image side and nine-slice border (texels = GUI pixels). */
        public boolean square;
        public int squareSide;
        public int squareBorder;
        /** Round bezel present: image side (map size + 6). */
        public boolean round;
        public int roundSide;
        /** Round tick ring present (Nero border only). */
        public boolean ticks;
        /** The 9 x 9 north tab. */
        public boolean north;

        public void clear() {
            square = false;
            round = false;
            ticks = false;
            north = false;
        }
    }

    public final FrameArt art = new FrameArt();

    /** Round maps come in the sizes the round frame art is drawn for. */
    public static final int[] ROUND_SIZES = {64, 96, 128, 160};

    /** The nearest round size to {@code size}. */
    public static int snapRound(int size) {
        int best = ROUND_SIZES[0];
        for (int r : ROUND_SIZES) {
            if (Math.abs(r - size) < Math.abs(best - size)) {
                best = r;
            }
        }
        return best;
    }

    /** Frame thickness for a border style. */
    public static int frameWidth(Border border, boolean highContrast) {
        if (highContrast) {
            return 2;
        }
        return border == Border.NERO ? 3 : border == Border.MINIMAL ? 2 : 0;
    }

    /**
     * @param texture   clipmap size N (texels)
     * @param zoom      GUI pixels per block
     * @param yawDeg    player yaw (Minecraft: 0 = south)
     * @param px        player x, {@code pz} player z (blocks)
     */
    public void update(MinimapLayout l, boolean round, boolean rotate, float yawDeg, double px, double pz,
            float zoom, int texture, Border border, boolean highContrast) {
        float radius = l.size * 0.5f;
        float cx = l.left + radius;
        float cy = l.top + radius;
        float sin = 0f;
        float cos = 1f;
        if (rotate) {
            double a = Math.toRadians(yawDeg + 180.0);
            sin = (float) Math.sin(a);
            cos = (float) Math.cos(a);
        }
        float cu = (float) (wrap(px, texture) / texture);
        float cv = (float) (wrap(pz, texture) / texture);
        surface.build(round, cx, cy, radius, cu, cv, 1f / (zoom * texture), sin, cos);

        QuadBatch b = overlay;
        b.clear();
        if (!artFrame(b, round, cx, cy, radius, l.frame, border, highContrast, sin, cos)) {
            frame(b, round, cx, cy, radius, l.frame, border, highContrast, sin, cos);
        }
        // layer lines under the ink, leaving room for the Lifeline, every marker and the arrow
        float inkLimit = radius - 1f;
        int keep = 1 + markers + LIFELINE_RESERVE + alerts * ALERT_QUADS;
        // the selected field's cells first, under every line, ink stroke and marker, leaving room for the lines too
        field(b, round, cx, cy, radius, px, pz, zoom, sin, cos, keep + lines.count);
        // the floor plan's rooms over the field, under the lines, ink, markers and the player arrow
        plan(b, round, cx, cy, radius, px, pz, zoom, sin, cos, keep + lines.count);
        FlowGeometry.Pieces ln = lines;
        for (int i = 0; i < ln.count && b.quads < b.capacity - keep; i++) {
            float ax = (float) (ln.x0[i] - px) * zoom;
            float az = (float) (ln.z0[i] - pz) * zoom;
            float bx = (float) (ln.x1[i] - px) * zoom;
            float bz = (float) (ln.z1[i] - pz) * zoom;
            if (!clip(ax * cos + az * sin, -ax * sin + az * cos, bx * cos + bz * sin, -bx * sin + bz * cos, round,
                    inkLimit)) {
                continue;
            }
            segment(b, cx + clipAx, cy + clipAy, cx + clipBx, cy + clipBy, lineWidth, ln.colour[i]);
        }
        // ink, leaving room for the Lifeline, every marker and the arrow
        for (int i = 0; i < inkSegments && b.quads < b.capacity - keep; i++) {
            float ax = (float) (inkX0[i] - px) * zoom;
            float az = (float) (inkZ0[i] - pz) * zoom;
            float bx = (float) (inkX1[i] - px) * zoom;
            float bz = (float) (inkZ1[i] - pz) * zoom;
            if (!clip(ax * cos + az * sin, -ax * sin + az * cos, bx * cos + bz * sin, -bx * sin + bz * cos, round,
                    inkLimit)) {
                continue;
            }
            segment(b, cx + clipAx, cy + clipAy, cx + clipBx, cy + clipBy, inkWidth[i], inkColour[i]);
        }
        lifeline(b, round, cx, cy, radius, px, pz, zoom, sin, cos);
        // markers
        float limit = radius - markerHalf;
        float limitSq = limit * limit;
        // the last slot is kept for the player arrow, so a full batch can never drop it
        int tail = 1 + alerts * ALERT_QUADS;
        for (int i = 0; i < markers && b.quads < b.capacity - tail; i++) {
            float dx = (float) (markerX[i] - px) * zoom;
            float dz = (float) (markerZ[i] - pz) * zoom;
            float sx = dx * cos + dz * sin;
            float sy = -dx * sin + dz * cos;
            if (round ? sx * sx + sy * sy > limitSq : Math.abs(sx) > limit || Math.abs(sy) > limit) {
                continue;
            }
            b.rect(cx + sx - markerHalf, cy + sy - markerHalf, cx + sx + markerHalf, cy + sy + markerHalf,
                    Sprites.DOT_U0, Sprites.DOT_V0, Sprites.DOT_U1, Sprites.DOT_V1, markerColour[i]);
        }
        alerts(b, round, cx, cy, radius, px, pz, zoom, sin, cos);
        // the player, last so it sits on top of every marker: on a rotating map the arrow points up, on a
        // north-locked map it turns. Always drawn, whatever the zoom, mode or data under it.
        float arrowSin = 0f;
        float arrowCos = 1f;
        if (!rotate) {
            double a = Math.toRadians(yawDeg + 180.0);
            arrowSin = (float) Math.sin(a);
            arrowCos = (float) Math.cos(a);
        }
        b.rotated(cx, cy, 9f, 9f, arrowSin, arrowCos, Sprites.ARROW_U0, Sprites.ARROW_V0, Sprites.ARROW_U1,
                Sprites.ARROW_V1, 0xFFFFFFFF);
    }

    /**
     * The Lifeline: the ring around the player (half the reach: there and back), clipped to the map's shape, and the
     * nearest safe point as a small diamond where it is on the map or an arrow on the rim pointing towards it.
     */
    private void lifeline(QuadBatch b, boolean round, float cx, float cy, float radius, double px, double pz,
            float zoom, float sin, float cos) {
        if (ringBlocks > 0) {
            int n = RangeGeometry.ring((float) (ringBlocks * zoom), radius - 1f, round, ringOut);
            float[] o = ringOut;
            for (int i = 0; i < n && b.quads < b.capacity - 1 - markers - 2 - alerts * ALERT_QUADS; i++) {
                int k = i * RangeGeometry.RING_STRIDE;
                segment(b, cx + o[k], cy + o[k + 1], cx + o[k + 2], cy + o[k + 3], 1.5f, ringColour);
            }
        }
        if (!safeShown || b.quads > b.capacity - 3 - markers - alerts * ALERT_QUADS) {
            return;
        }
        float dx = (float) (safeX + 0.5 - px) * zoom;
        float dz = (float) (safeZ + 0.5 - pz) * zoom;
        float sx = dx * cos + dz * sin;
        float sy = -dx * sin + dz * cos;
        float[] m = markOut;
        if (RangeGeometry.safeMark(sx, sy, radius - 4f, round, m) == RangeGeometry.MARK_INSIDE) {
            // a small diamond on the point itself, outlined for contrast
            float d = 0.70710677f;
            b.rotated(cx + m[0], cy + m[1], 6f, 6f, d, d, Sprites.WHITE_U0, Sprites.WHITE_V0, Sprites.WHITE_U1,
                    Sprites.WHITE_V1, MapPalette.G_DARK);
            b.rotated(cx + m[0], cy + m[1], 4f, 4f, d, d, Sprites.WHITE_U0, Sprites.WHITE_V0, Sprites.WHITE_U1,
                    Sprites.WHITE_V1, safeColour);
            return;
        }
        // an arrow just inside the rim, pointing out towards the safe point
        float ux = m[2];
        float uy = m[3];
        float mx = cx + m[0];
        float my = cy + m[1];
        triangle(b, mx + ux * 3.5f, my + uy * 3.5f, mx - ux * 2.5f - uy * 3.5f, my - uy * 2.5f + ux * 3.5f,
                mx - ux * 2.5f + uy * 3.5f, my - uy * 2.5f - ux * 3.5f, MapPalette.G_DARK);
        triangle(b, mx + ux * 2.5f, my + uy * 2.5f, mx - ux * 1.5f - uy * 2.5f, my - uy * 1.5f + ux * 2.5f,
                mx - ux * 1.5f + uy * 2.5f, my - uy * 1.5f - ux * 2.5f, safeColour);
    }

    /**
     * Located alerts and pings, over the markers: a pulsing halo and a diamond on the spot when it is on the map, or a
     * pulsing arrow just inside the rim pointing towards it (the Lifeline's rule, {@link AlertGeometry#minimapMark}).
     */
    private void alerts(QuadBatch b, boolean round, float cx, float cy, float radius, double px, double pz,
            float zoom, float sin, float cos) {
        float[] m = alertOut;
        float d = 0.70710677f;
        for (int i = 0; i < alerts && b.quads <= b.capacity - 1 - ALERT_QUADS; i++) {
            float dx = (float) (alertX[i] - px) * zoom;
            float dz = (float) (alertZ[i] - pz) * zoom;
            float sx = dx * cos + dz * sin;
            float sy = -dx * sin + dz * cos;
            int colour = alertColour[i];
            float pulse = alertPulse[i];
            int pulsed = FlowGeometry.alpha(colour, pulse);
            if (AlertGeometry.minimapMark(sx, sy, radius - 5f, round, m) == AlertGeometry.MARK_INSIDE) {
                float halo = markerHalf + 1.5f + 2.5f * pulse;
                b.rect(cx + m[0] - halo, cy + m[1] - halo, cx + m[0] + halo, cy + m[1] + halo, Sprites.DOT_U0,
                        Sprites.DOT_V0, Sprites.DOT_U1, Sprites.DOT_V1, FlowGeometry.alpha(colour, 0.45 * pulse));
                b.rotated(cx + m[0], cy + m[1], 5f, 5f, d, d, Sprites.WHITE_U0, Sprites.WHITE_V0, Sprites.WHITE_U1,
                        Sprites.WHITE_V1, colour);
                continue;
            }
            float ux = m[2];
            float uy = m[3];
            float mx = cx + m[0];
            float my = cy + m[1];
            triangle(b, mx + ux * 4f, my + uy * 4f, mx - ux * 3f - uy * 4f, my - uy * 3f + ux * 4f,
                    mx - ux * 3f + uy * 4f, my - uy * 3f - ux * 4f, MapPalette.G_DARK);
            triangle(b, mx + ux * 3f, my + uy * 3f, mx - ux * 2f - uy * 3f, my - uy * 2f + ux * 3f,
                    mx - ux * 2f + uy * 3f, my - uy * 2f - ux * 3f, pulsed);
        }
    }

    /** A filled triangle as a quad with its last vertex doubled, wound like {@link QuadBatch#rect}. */
    static void triangle(QuadBatch b, float x0, float y0, float x1, float y1, float x2, float y2, int argb) {
        float cross = (x1 - x0) * (y2 - y1) - (y1 - y0) * (x2 - x1);
        if (cross > 0f) {
            float tx = x1;
            float ty = y1;
            x1 = x2;
            y1 = y2;
            x2 = tx;
            y2 = ty;
        }
        b.quad(x0, y0, x1, y1, x2, y2, x2, y2, Sprites.WHITE_U0, Sprites.WHITE_V0, Sprites.WHITE_U0, Sprites.WHITE_V1,
                Sprites.WHITE_U1, Sprites.WHITE_V1, Sprites.WHITE_U1, Sprites.WHITE_V1, argb);
    }

    /**
     * Clips the segment A-B (screen offsets from the centre) to the map's shape: a circle of radius {@code r} or a
     * square of half-side {@code r}. The kept part lands in {@code clipAx..clipBy}; false when nothing is left.
     */
    boolean clip(float ax, float ay, float bx, float by, boolean round, float r) {
        float dx = bx - ax;
        float dy = by - ay;
        float t0 = 0f;
        float t1 = 1f;
        if (round) {
            float a = dx * dx + dy * dy;
            float c = ax * ax + ay * ay - r * r;
            if (a < 1e-6f) {
                if (c > 0f) {
                    return false;
                }
            } else {
                float half = ax * dx + ay * dy;
                float disc = half * half - a * c;
                if (disc < 0f) {
                    return false;
                }
                float sq = (float) Math.sqrt(disc);
                t0 = Math.max(0f, (-half - sq) / a);
                t1 = Math.min(1f, (-half + sq) / a);
            }
        } else {
            // Liang-Barsky against [-r, r] on both axes
            float[] e = clipEdges;
            e[0] = -dx;
            e[1] = ax + r;
            e[2] = dx;
            e[3] = r - ax;
            e[4] = -dy;
            e[5] = ay + r;
            e[6] = dy;
            e[7] = r - ay;
            for (int k = 0; k < 8; k += 2) {
                float p = e[k];
                float q = e[k + 1];
                if (p == 0f) {
                    if (q < 0f) {
                        return false;
                    }
                } else {
                    float t = q / p;
                    if (p < 0f) {
                        t0 = Math.max(t0, t);
                    } else {
                        t1 = Math.min(t1, t);
                    }
                }
            }
        }
        if (t0 > t1) {
            return false;
        }
        clipAx = ax + dx * t0;
        clipAy = ay + dy * t0;
        clipBx = ax + dx * t1;
        clipBy = ay + dy * t1;
        return true;
    }

    float clipAx() {
        return clipAx;
    }

    float clipAy() {
        return clipAy;
    }

    float clipBx() {
        return clipBx;
    }

    float clipBy() {
        return clipBy;
    }

    /** A thick line as one quad, wound like {@link QuadBatch#rect} whatever its direction. */
    private static void segment(QuadBatch b, float ax, float ay, float bx, float by, float w, int argb) {
        float dx = bx - ax;
        float dy = by - ay;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-3f) {
            // a zero-length piece: a dot of the line's width
            float h = Math.max(0.5f, w * 0.5f);
            b.rect(ax - h, ay - h, ax + h, ay + h, Sprites.WHITE_U0, Sprites.WHITE_V0, Sprites.WHITE_U1,
                    Sprites.WHITE_V1, argb);
            return;
        }
        float h = Math.max(0.5f, w * 0.5f);
        float nx = -dy / len * h;
        float ny = dx / len * h;
        b.quad(ax - nx, ay - ny, ax + nx, ay + ny, bx + nx, by + ny, bx - nx, by - ny, Sprites.WHITE_U0,
                Sprites.WHITE_V0, Sprites.WHITE_U0, Sprites.WHITE_V1, Sprites.WHITE_U1, Sprites.WHITE_V1,
                Sprites.WHITE_U1, Sprites.WHITE_V0, argb);
    }

    private static float u(int texel) {
        return texel / (float) Sprites.SIZE;
    }

    /**
     * Fable's frame textures: the square bezel as a nine-slice, the round bezel as one
     * static quad, the tick ring as one quad that turns with the map, and the north tab. Returns false (and draws
     * nothing) when the art for this frame is not in the sheet, so the geometry frame is used instead.
     */
    private boolean artFrame(QuadBatch b, boolean round, float cx, float cy, float r, int fw, Border border, boolean hc,
            float sin, float cos) {
        FrameArt a = art;
        if (fw == 0 || (round ? !a.round : !a.square)) {
            return false;
        }
        float nx = -sin;
        float ny = -cos;
        int white = 0xFFFFFFFF;
        if (round) {
            float half = r + 3f;
            float u0 = u(Sprites.BEZEL_X);
            float v0 = u(Sprites.BEZEL_Y);
            float u1 = u(Sprites.BEZEL_X + a.roundSide);
            float v1 = u(Sprites.BEZEL_Y + a.roundSide);
            b.rect(cx - half, cy - half, cx + half, cy + half, u0, v0, u1, v1, white);
            if (a.ticks) {
                b.rotated(cx, cy, half * 2f, half * 2f, sin, cos, u(Sprites.TICKS_X), u(Sprites.TICKS_Y),
                        u(Sprites.TICKS_X + a.roundSide), u(Sprites.TICKS_Y + a.roundSide), white);
            }
            if (a.north) {
                tab(b, cx + nx * (r + 1.5f), cy + ny * (r + 1.5f));
            }
            return true;
        }
        float x0 = cx - r - fw;
        float y0 = cy - r - fw;
        float x1 = cx + r + fw;
        float y1 = cy + r + fw;
        int sb = a.squareBorder;
        int ss = a.squareSide;
        float[] xs = {x0, x0 + sb, x1 - sb, x1};
        float[] ys = {y0, y0 + sb, y1 - sb, y1};
        int[] us = {0, sb, ss - sb, ss};
        for (int j = 0; j < 3; j++) {
            for (int i = 0; i < 3; i++) {
                if (i == 1 && j == 1) {
                    continue; // the centre is the map
                }
                b.rect(xs[i], ys[j], xs[i + 1], ys[j + 1], u(Sprites.SQUARE_X + us[i]), u(Sprites.SQUARE_Y + us[j]),
                        u(Sprites.SQUARE_X + us[i + 1]), u(Sprites.SQUARE_Y + us[j + 1]), white);
            }
        }
        if (a.north) {
            float m = Math.max(Math.abs(nx), Math.abs(ny));
            float d = (r + fw) / Math.max(1e-3f, m);
            // centred on the north side, overlapping the frame by 2
            tab(b, cx + nx * (d + 2.5f), cy + ny * (d + 2.5f));
        }
        return true;
    }

    private static void tab(QuadBatch b, float x, float y) {
        b.rect(x - 4.5f, y - 4.5f, x + 4.5f, y + 4.5f, u(Sprites.NORTH_X), u(Sprites.NORTH_Y), u(Sprites.NORTH_X + 9),
                u(Sprites.NORTH_Y + 9), 0xFFFFFFFF);
    }

    private static void frame(QuadBatch b, boolean round, float cx, float cy, float r, int fw, Border border,
            boolean hc, float sin, float cos) {
        // north on screen: the world's -Z after the map rotation
        float nx = -sin;
        float ny = -cos;
        if (fw == 0) {
            north(b, round, cx, cy, r, nx, ny, hc);
            return;
        }
        if (round) {
            if (hc) {
                ring(b, cx, cy, r, r + 2, 0xFFFFFFFF);
            } else if (border == Border.NERO) {
                ring(b, cx, cy, r, r + 1, MapPalette.GLASS);
                ring(b, cx, cy, r + 1, r + 2, MapPalette.STEEL);
                ring(b, cx, cy, r + 2, r + 3, MapPalette.G_DARK);
                // minor ticks every 45 degrees, rotating with the map
                for (int k = 0; k < 8; k++) {
                    double a = Math.PI * k / 4;
                    float tx = (float) (nx * Math.cos(a) - ny * Math.sin(a));
                    float ty = (float) (nx * Math.sin(a) + ny * Math.cos(a));
                    float d = r + 1.5f;
                    float half = k == 0 ? 1.5f : 1f;
                    b.rect(cx + tx * d - half, cy + ty * d - half, cx + tx * d + half, cy + ty * d + half,
                            Sprites.WHITE_U0, Sprites.WHITE_V0, Sprites.WHITE_U1, Sprites.WHITE_V1,
                            k == 0 ? MapPalette.MAP_ACCENT_BRIGHT : MapPalette.MAP_ACCENT);
                }
            } else {
                ring(b, cx, cy, r, r + 1, MapPalette.TRIM);
                ring(b, cx, cy, r + 1, r + 2, MapPalette.G_DARK);
            }
        } else {
            float x0 = cx - r;
            float y0 = cy - r;
            float x1 = cx + r;
            float y1 = cy + r;
            if (hc) {
                box(b, x0, y0, x1, y1, 2, 0xFFFFFFFF);
            } else if (border == Border.NERO) {
                box(b, x0, y0, x1, y1, 1, MapPalette.GLASS);
                box(b, x0 - 1, y0 - 1, x1 + 1, y1 + 1, 1, MapPalette.STEEL);
                box(b, x0 - 2, y0 - 2, x1 + 2, y1 + 2, 1, MapPalette.G_DARK);
                // periwinkle L-brackets, 5 px arms
                bracket(b, x0 - 1, y0 - 1, 1, 1);
                bracket(b, x1 + 1, y0 - 1, -1, 1);
                bracket(b, x0 - 1, y1 + 1, 1, -1);
                bracket(b, x1 + 1, y1 + 1, -1, -1);
            } else {
                box(b, x0, y0, x1, y1, 1, MapPalette.TRIM);
                box(b, x0 - 1, y0 - 1, x1 + 1, y1 + 1, 1, MapPalette.G_DARK);
            }
        }
        north(b, round, cx, cy, r + fw, nx, ny, hc);
    }

    /** The north mark: a small accent square on the rim in the north direction. */
    private static void north(QuadBatch b, boolean round, float cx, float cy, float r, float nx, float ny,
            boolean hc) {
        float d = r;
        if (!round) {
            float m = Math.max(Math.abs(nx), Math.abs(ny));
            d = r / Math.max(1e-3f, m);
        }
        float x = cx + nx * d;
        float y = cy + ny * d;
        b.rect(x - 2f, y - 2f, x + 2f, y + 2f, Sprites.WHITE_U0, Sprites.WHITE_V0, Sprites.WHITE_U1,
                Sprites.WHITE_V1, hc ? 0xFFFFFFFF : MapPalette.MAP_ACCENT_BRIGHT);
    }

    private static void ring(QuadBatch b, float cx, float cy, float r0, float r1, int argb) {
        float[] c = MinimapGeometry.COS;
        float[] s = MinimapGeometry.SIN;
        for (int i = 0; i < MinimapGeometry.SEGMENTS; i++) {
            b.quad(cx + c[i] * r0, cy + s[i] * r0, cx + c[i] * r1, cy + s[i] * r1, cx + c[i + 1] * r1,
                    cy + s[i + 1] * r1, cx + c[i + 1] * r0, cy + s[i + 1] * r0, Sprites.WHITE_U0, Sprites.WHITE_V0,
                    Sprites.WHITE_U0, Sprites.WHITE_V1, Sprites.WHITE_U1, Sprites.WHITE_V1, Sprites.WHITE_U1,
                    Sprites.WHITE_V0, argb);
        }
    }

    /** A {@code w}-wide outline just outside {@code (x0,y0)-(x1,y1)}. */
    private static void box(QuadBatch b, float x0, float y0, float x1, float y1, float w, int argb) {
        solid(b, x0 - w, y0 - w, x1 + w, y0, argb);
        solid(b, x0 - w, y1, x1 + w, y1 + w, argb);
        solid(b, x0 - w, y0, x0, y1, argb);
        solid(b, x1, y0, x1 + w, y1, argb);
    }

    /** An L-bracket with its corner at (x, y), 5 px arms pointing along +sx and +sy. */
    private static void bracket(QuadBatch b, float x, float y, int sx, int sy) {
        float hx0 = Math.min(x, x + sx * 5);
        float hx1 = Math.max(x, x + sx * 5);
        float vy0 = Math.min(y, y + sy * 5);
        float vy1 = Math.max(y, y + sy * 5);
        float hy0 = sy > 0 ? y - 1 : y;
        float vx0 = sx > 0 ? x - 1 : x;
        solid(b, hx0, hy0, hx1, hy0 + 1, MapPalette.MAP_ACCENT);
        solid(b, vx0, vy0, vx0 + 1, vy1, MapPalette.MAP_ACCENT);
    }

    private static void solid(QuadBatch b, float x0, float y0, float x1, float y1, int argb) {
        b.rect(x0, y0, x1, y1, Sprites.WHITE_U0, Sprites.WHITE_V0, Sprites.WHITE_U1, Sprites.WHITE_V1, argb);
    }

    static double wrap(double v, int n) {
        double m = v % n;
        return m < 0 ? m + n : m;
    }
}

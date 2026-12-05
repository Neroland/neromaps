package za.co.neroland.neromaps.store;

/**
 * Every cap on map ink, in one place, checked on the server, in the codec and on the client. Pure: no game classes.
 * Past a cap the server refuses the change; the codec truncates what it reads (it never fails a load).
 */
public final class InkLimits {

    /** Most sheets one player keeps. */
    public static final int MAX_SHEETS = 16;
    /** Most items (strokes, zones and notes) on one sheet. */
    public static final int MAX_ITEMS = 256;
    /** Most points in one stroke or zone. */
    public static final int MAX_POINTS = 64;
    /**
     * Most points on one sheet, all items together. Keeps one sheet's payload near 32 KiB; a sheet of
     * {@link #MAX_ITEMS} items of {@link #MAX_POINTS} points would be four times that.
     */
    public static final int MAX_SHEET_POINTS = 4096;
    /** Fewest points a stroke needs. */
    public static final int MIN_STROKE_POINTS = 2;
    /** Fewest points a zone needs. */
    public static final int MIN_ZONE_POINTS = 3;
    public static final int MIN_WIDTH = 1;
    public static final int MAX_WIDTH = 3;
    /** The fixed fill alpha of a zone (0..255); the outline is drawn opaque. */
    public static final int ZONE_FILL_ALPHA = 0x50;
    /** Longest sheet name and note text, as for waypoint names. */
    public static final int MAX_TEXT = 32;
    /** No ink coordinate lies further than this from 0 (the world border's limit). */
    public static final int MAX_COORD = 30_000_000;
    /** Most points copied onto one wall-map panel by a print (keeps the block's update packet small). */
    public static final int MAX_PANEL_POINTS = 1024;
    /** Most items copied onto one wall-map panel by a print. */
    public static final int MAX_PANEL_ITEMS = 128;

    private InkLimits() {
    }

    /** True when {@code v} is a usable block coordinate for ink. */
    public static boolean coordOk(int v) {
        return v >= -MAX_COORD && v <= MAX_COORD;
    }

    public static int clampCoord(int v) {
        return Math.max(-MAX_COORD, Math.min(MAX_COORD, v));
    }

    public static int clampWidth(int w) {
        return Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, w));
    }

    /** The point count range of a kind: {min, max}. */
    public static int minPoints(InkItem.Kind kind) {
        return switch (kind) {
            case STROKE -> MIN_STROKE_POINTS;
            case ZONE -> MIN_ZONE_POINTS;
            case NOTE -> 1;
        };
    }

    public static int maxPoints(InkItem.Kind kind) {
        return kind == InkItem.Kind.NOTE ? 1 : MAX_POINTS;
    }

    /** True when another sheet fits beside {@code sheets} existing ones. */
    public static boolean sheetFits(int sheets) {
        return sheets < MAX_SHEETS;
    }

    /** True when an item of {@code points} points fits on a sheet holding {@code items} items and {@code total} points. */
    public static boolean itemFits(int items, int total, int points) {
        return items < MAX_ITEMS && total + points <= MAX_SHEET_POINTS;
    }
}

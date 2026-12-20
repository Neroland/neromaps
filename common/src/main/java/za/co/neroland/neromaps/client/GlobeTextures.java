package za.co.neroland.neromaps.client;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.client.texture.MapTexture;
import za.co.neroland.neromaps.colour.MapRasterizer;
import za.co.neroland.neromaps.engine.GlobeGeometry;
import za.co.neroland.neromaps.tile.Tile;

/**
 * Planet Globe skins: a pool of at most {@value #CAP} {@value GlobeGeometry#TEX_SIZE}-pixel textures, one per
 * (dimension, skin centre), built from the Wall Map tile feed ({@link WallTiles}, the coarsest LOD) and so under
 * exactly the same fog rules as a Wall Map: a chunk the viewer may not see never arrives and is drawn in the neutral
 * {@link GlobeGeometry#UNKNOWN} colour. A skin is rebuilt at most every {@value #REFRESH_MS} ms; while some of its
 * tiles have not arrived yet it is rebuilt when more arrive, at most once a second. CLIENT-ONLY, memory only.
 */
public final class GlobeTextures {

    public static final int CAP = 8;
    public static final long REFRESH_MS = 30_000L;
    public static final long FILL_MS = 1_000L;

    private static final class Entry {
        final MapTexture texture;
        long builtAt = Long.MIN_VALUE;
        int tilesSeen = -1;

        Entry(MapTexture texture) {
            this.texture = texture;
        }
    }

    private static final LinkedHashMap<String, Entry> SKINS = new LinkedHashMap<>(16, 0.75f, true);
    private static final int[] PIXELS = new int[GlobeGeometry.TEX_SIZE * GlobeGeometry.TEX_SIZE];
    private static final int[] PATCH = new int[16 * 16];
    private static int names;

    private GlobeTextures() {
    }

    /** The skin for a dimension centred on {@code (centreX, centreZ)}, or null before it could be made. */
    public static @Nullable MapTexture skin(String dim, int centreX, int centreZ) {
        int[] tiles = GlobeGeometry.tiles(centreX, centreZ);
        int present = 0;
        for (int tz = tiles[1]; tz <= tiles[3]; tz++) {
            for (int tx = tiles[0]; tx <= tiles[2]; tx++) {
                WallTiles.want(dim, GlobeGeometry.LOD, tx, tz);
                if (WallTiles.get(dim, GlobeGeometry.LOD, tx, tz) != null) {
                    present++;
                }
            }
        }
        String key = dim + '|' + centreX + '|' + centreZ;
        Entry e = SKINS.get(key);
        if (e == null) {
            MapTexture t;
            if (SKINS.size() >= CAP) {
                String eldest = SKINS.keySet().iterator().next();
                t = SKINS.remove(eldest).texture;
            } else {
                t = new MapTexture("globe_" + names++, GlobeGeometry.TEX_SIZE);
            }
            e = new Entry(t);
            SKINS.put(key, e);
        }
        long now = System.currentTimeMillis();
        if (e.texture.ensureLive() && e.texture.takeLost()) {
            e.builtAt = Long.MIN_VALUE; // the texture manager closed it: redraw into the fresh one
        }
        boolean due = e.builtAt == Long.MIN_VALUE || now - e.builtAt >= REFRESH_MS
                || (present > e.tilesSeen && now - e.builtAt >= FILL_MS);
        if (due) {
            build(dim, centreX, centreZ);
            e.texture.uploadAll(PIXELS);
            e.builtAt = now;
            e.tilesSeen = present;
        }
        return e.texture;
    }

    /** Samples the skin into {@link #PIXELS} (top half; the bottom half stays unknown and is never drawn). */
    private static void build(String dim, int centreX, int centreZ) {
        java.util.Arrays.fill(PIXELS, GlobeGeometry.UNKNOWN);
        Map<String, int[]> chunks = new HashMap<>();
        int lod = GlobeGeometry.LOD;
        for (int row = 0; row < GlobeGeometry.TEX_H; row++) {
            int wz = GlobeGeometry.sampleZ(centreZ, row);
            int tz = GlobeGeometry.tileOf(wz);
            int pz = GlobeGeometry.pixelInTile(wz);
            for (int col = 0; col < GlobeGeometry.TEX_W; col++) {
                int wx = GlobeGeometry.sampleX(centreX, col);
                int tx = GlobeGeometry.tileOf(wx);
                int px = GlobeGeometry.pixelInTile(wx);
                Tile t = WallTiles.get(dim, lod, tx, tz);
                if (t == null || !t.present(pz * Tile.SIZE + px)) {
                    continue;
                }
                int cx = px >> 4;
                int cz = pz >> 4;
                String ck = tx + "," + tz + "," + cx + "," + cz;
                int[] patch = chunks.get(ck);
                if (patch == null) {
                    MapRasterizer.chunk(t, tx, tz, cx, cz, WallTiles.lookup(dim), ColourTables.current(),
                            WallTiles.raster(), PATCH, 0, 16);
                    patch = PATCH.clone();
                    chunks.put(ck, patch);
                }
                PIXELS[row * GlobeGeometry.TEX_SIZE + col] = 0xFF000000 | patch[(pz & 15) * 16 + (px & 15)];
            }
        }
    }

    /** Leaving a server: every skin goes. */
    public static void clear() {
        for (Entry e : SKINS.values()) {
            e.texture.close();
        }
        SKINS.clear();
    }
}

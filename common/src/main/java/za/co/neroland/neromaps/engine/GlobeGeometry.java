package za.co.neroland.neromaps.engine;

/**
 * The Planet Globe's maths (pure; unit-tested): which world area its skin shows, where each skin texel samples the
 * server's tiles, and the sphere mesh it is drawn on.
 *
 * <p><b>The skin.</b> A {@value #TEX_W} x {@value #TEX_H} equirect-style texture over a {@value #AREA_W} x
 * {@value #AREA_H} block area: x runs round the globe (longitude), z from pole to pole (latitude), one texel per
 * {@value #BLOCKS_PER_TEXEL} blocks. The area is centred on the globe's own position, snapped to the
 * {@value #TILE_BLOCKS}-block tile grid of LOD {@value #LOD} so that exactly four tiles feed it and globes standing
 * near each other share one texture. In another dimension than the one it stands in, the globe is centred on that
 * dimension's origin. The skin is stored in the top half of a 64 x 64 texture (v from 0 to 0.5).
 *
 * <p><b>The mesh.</b> A latitude/longitude sphere of {@value #SEGMENTS} x {@value #RINGS} quads (one degenerate
 * triangle row at each pole), unit radius, centred on the origin: {@value #QUADS} quads, {@value #VERTICES} vertices.
 */
public final class GlobeGeometry {

    public static final int TEX_W = 64;
    public static final int TEX_H = 32;
    /** The texture the skin lives in (square; the skin is its top half). */
    public static final int TEX_SIZE = 64;
    /** The tile LOD the globe reads (the coarsest the server answers). */
    public static final int LOD = 2;
    /** Blocks along one side of a tile at {@link #LOD}. */
    public static final int TILE_BLOCKS = 256 << LOD;
    public static final int BLOCKS_PER_TEXEL = 32;
    public static final int AREA_W = TEX_W * BLOCKS_PER_TEXEL;
    public static final int AREA_H = TEX_H * BLOCKS_PER_TEXEL;
    /** Columns of quads round the sphere. */
    public static final int SEGMENTS = 16;
    /** Rows of quads from pole to pole. */
    public static final int RINGS = 8;
    public static final int QUADS = SEGMENTS * RINGS;
    public static final int VERTICES = QUADS * 4;
    /** The neutral colour of ground with no tile data (opaque ARGB). */
    public static final int UNKNOWN = 0xFF3A3F47;

    private GlobeGeometry() {
    }

    /** The skin's centre for a block coordinate: the nearest tile-grid line. */
    public static int centre(int block) {
        return Math.floorDiv(block + TILE_BLOCKS / 2, TILE_BLOCKS) * TILE_BLOCKS;
    }

    /** The world x a skin column samples (its texel centre). */
    public static int sampleX(int centreX, int column) {
        return centreX - AREA_W / 2 + column * BLOCKS_PER_TEXEL + BLOCKS_PER_TEXEL / 2;
    }

    /** The world z a skin row samples (its texel centre). */
    public static int sampleZ(int centreZ, int row) {
        return centreZ - AREA_H / 2 + row * BLOCKS_PER_TEXEL + BLOCKS_PER_TEXEL / 2;
    }

    /** The LOD-{@value #LOD} tile holding a world coordinate. */
    public static int tileOf(int block) {
        return Math.floorDiv(block, TILE_BLOCKS);
    }

    /** The pixel (0..255) inside its LOD-{@value #LOD} tile that holds a world coordinate. */
    public static int pixelInTile(int block) {
        return Math.floorMod(block, TILE_BLOCKS) >> LOD;
    }

    /**
     * The tiles the skin centred on {@code (centreX, centreZ)} reads, as {tx0, tz0, tx1, tz1} (inclusive). With a
     * snapped centre this is always 2 x 2 tiles.
     */
    public static int[] tiles(int centreX, int centreZ) {
        return new int[] {tileOf(sampleX(centreX, 0)), tileOf(sampleZ(centreZ, 0)),
            tileOf(sampleX(centreX, TEX_W - 1)), tileOf(sampleZ(centreZ, TEX_H - 1))};
    }

    /**
     * The sphere mesh: per quad four vertices, each {@code x, y, z, u, v} (position on the unit sphere, which is also
     * its normal, and the skin texture coordinate, v in 0..0.5). Quads wind counter-clockwise seen from outside.
     */
    public static float[] sphere() {
        float[] out = new float[VERTICES * 5];
        int o = 0;
        for (int r = 0; r < RINGS; r++) {
            for (int sgm = 0; sgm < SEGMENTS; sgm++) {
                int[][] corners = {{sgm, r}, {sgm, r + 1}, {sgm + 1, r + 1}, {sgm + 1, r}};
                for (int[] c : corners) {
                    double lon = 2 * Math.PI * c[0] / SEGMENTS;
                    double lat = Math.PI * c[1] / RINGS; // 0 = north pole, PI = south pole
                    double ring = Math.sin(lat);
                    out[o++] = (float) (ring * Math.sin(lon));
                    out[o++] = (float) Math.cos(lat);
                    out[o++] = (float) (ring * Math.cos(lon));
                    out[o++] = (float) c[0] / SEGMENTS;
                    out[o++] = (float) c[1] / RINGS * TEX_H / TEX_SIZE;
                }
            }
        }
        return out;
    }

    /**
     * The atmosphere ring: {@code segments} flat quads round the equator between radii {@code inner} and
     * {@code outer}, each vertex {@code x, y, z}.
     */
    public static float[] ring(int segments, float inner, float outer) {
        float[] out = new float[segments * 4 * 3];
        int o = 0;
        for (int k = 0; k < segments; k++) {
            double a0 = 2 * Math.PI * k / segments;
            double a1 = 2 * Math.PI * (k + 1) / segments;
            double[][] pts = {{inner, a0}, {outer, a0}, {outer, a1}, {inner, a1}};
            for (double[] p : pts) {
                out[o++] = (float) (p[0] * Math.sin(p[1]));
                out[o++] = 0f;
                out[o++] = (float) (p[0] * Math.cos(p[1]));
            }
        }
        return out;
    }

    /** The globe's spin in degrees at a game time (ticks plus partial tick): one turn a minute. */
    public static float spin(long gameTime, float partialTick) {
        return (float) (((gameTime % 1200L) + partialTick) * 360.0 / 1200.0);
    }
}

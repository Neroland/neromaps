package za.co.neroland.neromaps.client.render;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;

import za.co.neroland.neromaps.client.ColourTables;
import za.co.neroland.neromaps.client.WallTiles;
import za.co.neroland.neromaps.client.texture.MapTexture;
import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.tile.Tile;
import za.co.neroland.neromaps.tile.TileKey;

/**
 * Shared drawing for the wall map and the map table: works out which server tiles cover a block's world rectangle,
 * asks {@link WallTiles} for any it lacks, and turns the tiles it has into textured rectangles. Only fog-checked
 * tiles ever reach {@link WallTiles}, so nothing outside the viewer's own fog of war can be drawn. A wall map also
 * draws the ink printed on it: strokes, zone outlines and note dots, as thin coloured quads just in front of the
 * terrain (note text and zone fill are drawn on the world map only). CLIENT-ONLY.
 */
final class MapSurfaces {

    static final int FULL_BRIGHT = 0x00F000F0;
    /** The map plane of a north-facing wall panel (glass at z 15, 0.02 in front of it). */
    static final float WALL_Z = 15f / 16f - 0.02f;
    /** The map plane of the table (its top at y 11, just above). */
    static final float TABLE_Y = 11f / 16f + 0.01f;

    private static final Map<Identifier, RenderType> TYPES = new HashMap<>();
    /** A plain white texture the ink quads are tinted from. */
    static final Identifier INK = Identifier.fromNamespaceAndPath("neromaps", "textures/misc/ink_white.png");
    /** How far the ink sits in front of the terrain plane. */
    private static final float INK_LIFT = 0.004f;
    /** Clipping scratch (render thread only). */
    private static final float[] CLIP = new float[4];

    private MapSurfaces() {
    }

    static RenderType type(Identifier id) {
        RenderType t = TYPES.get(id);
        if (t == null) {
            if (TYPES.size() > 64) {
                TYPES.clear();
            }
            t = RenderTypes.entityTranslucentEmissive(id);
            TYPES.put(id, t);
        }
        return t;
    }

    static int quarterTurns(Direction facing) {
        return switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    /**
     * Fills {@code s} for the world rectangle {@code [wx0, wx0+span) x [wz0, wz0+span)} shown on the face area
     * {@code [h0, h1] x [v0, v1]} (which maps linearly onto the whole rectangle {@code [0,1]}).
     */
    static void fill(MapSurfaceRenderState s, String dim, int lod, int wx0, int wz0, int span, float h0, float h1,
            float v0, float v1) {
        fill(s, WallTiles.NO_WALL, 0, dim, lod, wx0, wz0, span, h0, h1, v0, v1);
    }

    /**
     * {@link #fill} for a wall with pooled charts ({@code wall} = its anchor panel, {@code pooled} its pooled chunk
     * count): the tiles come from that wall's own answers, masked to the viewer's own visibility or the wall's pool.
     */
    static void fill(MapSurfaceRenderState s, long wall, int pooled, String dim, int lod, int wx0, int wz0, int span,
            float h0, float h1, float v0, float v1) {
        s.draws = 0;
        int tileBlocks = Tile.SIZE << lod;
        // the visible world rectangle
        double vx0 = wx0 + h0 * span;
        double vx1 = wx0 + h1 * span;
        double vz0 = wz0 + v0 * span;
        double vz1 = wz0 + v1 * span;
        int tx0 = Math.floorDiv((int) Math.floor(vx0), tileBlocks);
        int tx1 = Math.floorDiv((int) Math.ceil(vx1) - 1, tileBlocks);
        int tz0 = Math.floorDiv((int) Math.floor(vz0), tileBlocks);
        int tz1 = Math.floorDiv((int) Math.ceil(vz1) - 1, tileBlocks);
        for (int tz = tz0; tz <= tz1; tz++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                Tile t = WallTiles.get(wall, dim, lod, tx, tz);
                WallTiles.want(wall, pooled, dim, lod, tx, tz);
                if (t == null || s.draws >= MapSurfaceRenderState.MAX) {
                    continue;
                }
                MapTexture mt = WallTiles.textures(wall).texture(TileKey.tile(lod, tx, tz), t, WallTiles.lookup(wall, dim),
                        ColourTables.current(), WallTiles.raster(), WallTiles.raster().version);
                if (mt == null) {
                    continue;
                }
                double ax0 = Math.max(vx0, (double) tx * tileBlocks);
                double ax1 = Math.min(vx1, (double) (tx + 1) * tileBlocks);
                double az0 = Math.max(vz0, (double) tz * tileBlocks);
                double az1 = Math.min(vz1, (double) (tz + 1) * tileBlocks);
                if (ax1 <= ax0 || az1 <= az0) {
                    continue;
                }
                int o = s.draws * 8;
                s.texture[s.draws] = mt.id;
                s.geo[o] = (float) ((ax0 - wx0) / span);
                s.geo[o + 1] = (float) ((ax1 - wx0) / span);
                s.geo[o + 2] = (float) ((az0 - wz0) / span);
                s.geo[o + 3] = (float) ((az1 - wz0) / span);
                s.geo[o + 4] = (float) ((ax0 - (double) tx * tileBlocks) / tileBlocks);
                s.geo[o + 5] = (float) ((ax1 - (double) tx * tileBlocks) / tileBlocks);
                s.geo[o + 6] = (float) ((az0 - (double) tz * tileBlocks) / tileBlocks);
                s.geo[o + 7] = (float) ((az1 - (double) tz * tileBlocks) / tileBlocks);
                s.draws++;
            }
        }
    }

    /**
     * Fills the ink quads of {@code s} from the items printed on this panel: world rectangle as in {@link #fill},
     * each piece clipped to the visible face area {@code [h0, h1] x [v0, v1]}.
     */
    static void fillInk(MapSurfaceRenderState s, List<InkItem> ink, int wx0, int wz0, int span, float h0, float h1,
            float v0, float v1) {
        s.inkQuads = 0;
        if (span <= 0) {
            return;
        }
        float scale = 1f / span;
        for (int k = 0; k < ink.size(); k++) {
            InkItem it = ink.get(k);
            int argb = 0xFF000000 | it.colour();
            int n = it.pointCount();
            switch (it.kind()) {
                case STROKE, ZONE -> {
                    float w = it.kind() == InkItem.Kind.ZONE ? 1.5f / 64f : (0.5f + it.width()) / 64f;
                    int segments = it.kind() == InkItem.Kind.ZONE ? n : n - 1;
                    for (int i = 0; i < segments; i++) {
                        int j = (i + 1) % n;
                        float ah = (it.x(i) + 0.5f - wx0) * scale;
                        float av = (it.z(i) + 0.5f - wz0) * scale;
                        float bh = (it.x(j) + 0.5f - wx0) * scale;
                        float bv = (it.z(j) + 0.5f - wz0) * scale;
                        if (clip(ah, av, bh, bv, h0, h1, v0, v1)) {
                            segment(s, CLIP[0], CLIP[1], CLIP[2], CLIP[3], w, argb);
                        }
                    }
                }
                case NOTE -> {
                    float h = (it.x(0) + 0.5f - wx0) * scale;
                    float v = (it.z(0) + 0.5f - wz0) * scale;
                    float r = 1.5f / 64f;
                    if (h - r >= h0 && h + r <= h1 && v - r >= v0 && v + r <= v1) {
                        put(s, h - r, v - r, h - r, v + r, h + r, v + r, h + r, v - r, argb);
                    }
                }
                default -> { }
            }
        }
    }

    /** Liang-Barsky: clips A-B to the face area; the kept part goes to {@link #CLIP}. */
    private static boolean clip(float ax, float ay, float bx, float by, float h0, float h1, float v0, float v1) {
        float dx = bx - ax;
        float dy = by - ay;
        float t0 = 0f;
        float t1 = 1f;
        for (int k = 0; k < 4; k++) {
            float p = k == 0 ? -dx : k == 1 ? dx : k == 2 ? -dy : dy;
            float q = k == 0 ? ax - h0 : k == 1 ? h1 - ax : k == 2 ? ay - v0 : v1 - ay;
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
        if (t0 > t1) {
            return false;
        }
        CLIP[0] = ax + dx * t0;
        CLIP[1] = ay + dy * t0;
        CLIP[2] = ax + dx * t1;
        CLIP[3] = ay + dy * t1;
        return true;
    }

    private static void segment(MapSurfaceRenderState s, float ax, float ay, float bx, float by, float w, int argb) {
        float dx = bx - ax;
        float dy = by - ay;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        float h = w * 0.5f;
        if (len < 1e-6f) {
            put(s, ax - h, ay - h, ax - h, ay + h, ax + h, ay + h, ax + h, ay - h, argb);
            return;
        }
        float nx = -dy / len * h;
        float ny = dx / len * h;
        put(s, ax - nx, ay - ny, ax + nx, ay + ny, bx + nx, by + ny, bx - nx, by - ny, argb);
    }

    private static void put(MapSurfaceRenderState s, float x0, float y0, float x1, float y1, float x2, float y2,
            float x3, float y3, int argb) {
        if (s.inkQuads >= MapSurfaceRenderState.INK_MAX) {
            return;
        }
        int o = s.inkQuads * 8;
        s.inkGeo[o] = x0;
        s.inkGeo[o + 1] = y0;
        s.inkGeo[o + 2] = x1;
        s.inkGeo[o + 3] = y1;
        s.inkGeo[o + 4] = x2;
        s.inkGeo[o + 5] = y2;
        s.inkGeo[o + 6] = x3;
        s.inkGeo[o + 7] = y3;
        s.inkColour[s.inkQuads] = argb;
        s.inkQuads++;
    }

    /** Submits the ink quads of {@code s} (after the terrain). */
    static void submitInk(MapSurfaceRenderState s, PoseStack poseStack, SubmitNodeCollector collector) {
        int quads = s.inkQuads;
        if (quads <= 0) {
            return;
        }
        float[] g = java.util.Arrays.copyOf(s.inkGeo, quads * 8);
        int[] colours = java.util.Arrays.copyOf(s.inkColour, quads);
        boolean table = s.table;
        int q = s.quarterTurns;
        collector.order(2).submitCustomGeometry(poseStack, type(INK), (pose, c) -> {
            float[] n = normal(table, q);
            float[] m = {-n[0], -n[1], -n[2]};
            for (int i = 0; i < quads; i++) {
                int o = i * 8;
                int argb = colours[i];
                for (int k = 0; k < 4; k++) {
                    colourVertex(c, pose, point(table, q, g[o + k * 2], g[o + k * 2 + 1], INK_LIFT), argb, n);
                }
                for (int k = 3; k >= 0; k--) {
                    colourVertex(c, pose, point(table, q, g[o + k * 2], g[o + k * 2 + 1], INK_LIFT), argb, m);
                }
            }
        });
    }

    static void submit(MapSurfaceRenderState s, PoseStack poseStack, SubmitNodeCollector collector) {
        for (int i = 0; i < s.draws; i++) {
            Identifier tex = s.texture[i];
            if (tex == null) {
                continue;
            }
            float[] g = new float[8];
            System.arraycopy(s.geo, i * 8, g, 0, 8);
            boolean table = s.table;
            int q = s.quarterTurns;
            collector.order(1).submitCustomGeometry(poseStack, type(tex), (pose, c) -> quad(c, pose, table, q, g));
        }
    }

    /** One double-sided rectangle on the face. */
    private static void quad(VertexConsumer c, PoseStack.Pose pose, boolean table, int q, float[] g) {
        float[][] p = {
            point(table, q, g[0], g[2]), point(table, q, g[1], g[2]), point(table, q, g[1], g[3]),
            point(table, q, g[0], g[3])
        };
        float[] uv = {g[4], g[6], g[5], g[6], g[5], g[7], g[4], g[7]};
        float[] n = normal(table, q);
        for (int i = 0; i < 4; i++) {
            vertex(c, pose, p[i], uv[i * 2], uv[i * 2 + 1], n);
        }
        float[] m = {-n[0], -n[1], -n[2]};
        for (int i = 3; i >= 0; i--) {
            vertex(c, pose, p[i], uv[i * 2], uv[i * 2 + 1], m);
        }
    }

    /** Face point {@code (h, v)} (0..1 from the viewer's top-left) in block space. */
    static float[] point(boolean table, int q, float h, float v) {
        return point(table, q, h, v, 0f);
    }

    /** {@link #point(boolean, int, float, float)} moved {@code lift} towards the viewer. */
    static float[] point(boolean table, int q, float h, float v, float lift) {
        if (table) {
            return new float[] {h, TABLE_Y + lift, v};
        }
        float x = 1f - h;
        float y = 1f - v;
        float z = WALL_Z - lift;
        return switch (Math.floorMod(q, 4)) {
            case 1 -> new float[] {1f - z, y, x};
            case 2 -> new float[] {1f - x, y, 1f - z};
            case 3 -> new float[] {z, y, 1f - x};
            default -> new float[] {x, y, z};
        };
    }

    private static float[] normal(boolean table, int q) {
        if (table) {
            return new float[] {0f, 1f, 0f};
        }
        return switch (Math.floorMod(q, 4)) {
            case 1 -> new float[] {1f, 0f, 0f};
            case 2 -> new float[] {0f, 0f, 1f};
            case 3 -> new float[] {-1f, 0f, 0f};
            default -> new float[] {0f, 0f, -1f};
        };
    }

    /** One tinted vertex on the white ink texture. */
    private static void colourVertex(VertexConsumer c, PoseStack.Pose pose, float[] p, int argb, float[] n) {
        int a = argb >>> 24;
        int r = (argb >> 16) & 0xFF;
        int gr = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        //? if >=1.21 {
        c.addVertex(pose, p[0], p[1], p[2])
                .setColor(r, gr, b, a)
                .setUv(0.5f, 0.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(pose, n[0], n[1], n[2]);
        //?} else {
        /*c.vertex(pose, p[0], p[1], p[2])
                .color(r, gr, b, a)
                .uv(0.5f, 0.5f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(FULL_BRIGHT)
                .normal(pose, n[0], n[1], n[2])
                .endVertex();
        *///?}
    }

    private static void vertex(VertexConsumer c, PoseStack.Pose pose, float[] p, float u, float v, float[] n) {
        //? if >=1.21 {
        c.addVertex(pose, p[0], p[1], p[2])
                .setColor(255, 255, 255, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(pose, n[0], n[1], n[2]);
        //?} else {
        /*c.vertex(pose, p[0], p[1], p[2])
                .color(255, 255, 255, 255)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(FULL_BRIGHT)
                .normal(pose, n[0], n[1], n[2])
                .endVertex();
        *///?}
    }
}

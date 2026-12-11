package za.co.neroland.neromaps.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import za.co.neroland.neromaps.block.PlanetGlobeBlockEntity;
import za.co.neroland.neromaps.client.ClientMap;
import za.co.neroland.neromaps.client.GlobeTextures;
import za.co.neroland.neromaps.client.texture.MapTexture;
import za.co.neroland.neromaps.engine.GlobeGeometry;

/**
 * Draws a Planet Globe: a {@value GlobeGeometry#SEGMENTS} x {@value GlobeGeometry#RINGS} sphere, baked once, skinned
 * from {@link GlobeTextures} (the Wall Map tile feed, so the same fog rules: unknown ground is a neutral grey), tilted
 * like a desk globe. With animations on (the client's {@code animations} setting) it turns once a minute and wears a
 * faint pulsing ring; with them off it stands still and plain.
 *
 * <p><b>Culling — never blanket true:</b> only within {@value #RANGE} blocks of the globe; NeoForge also
 * frustum-tests {@link #getRenderBoundingBox}. CLIENT-ONLY.
 */
public class PlanetGlobeRenderer implements BlockEntityRenderer<PlanetGlobeBlockEntity, PlanetGlobeRenderState> {

    public static final int RANGE = 48;
    private static final float[] SPHERE = GlobeGeometry.sphere();
    private static final float RADIUS = 4.5f / 16f;
    private static final float CENTRE_Y = 10f / 16f;
    private static final float TILT = 23.5f;
    private static final int HALO_SEGMENTS = 24;
    private static final float[] HALO = GlobeGeometry.ring(HALO_SEGMENTS, 1.12f, 1.32f);
    private static final int HALO_RGB = 0x5FD4FF;

    @Override
    public PlanetGlobeRenderState createRenderState() {
        return new PlanetGlobeRenderState();
    }

    @Override
    public int getViewDistance() {
        return RANGE;
    }

    /** NeoForge frustum hook (IBlockEntityRendererExtension); inert on Fabric/Forge, so no {@code @Override}. */
    public AABB getRenderBoundingBox(PlanetGlobeBlockEntity be) {
        return new AABB(be.getBlockPos());
    }

    @Override
    public boolean shouldRender(PlanetGlobeBlockEntity be, Vec3 cameraPos) {
        BlockPos pos = be.getBlockPos();
        double dx = cameraPos.x - (pos.getX() + 0.5);
        double dy = cameraPos.y - (pos.getY() + CENTRE_Y);
        double dz = cameraPos.z - (pos.getZ() + 0.5);
        return dx * dx + dy * dy + dz * dz <= (double) RANGE * RANGE;
    }

    @Override
    public void extractRenderState(PlanetGlobeBlockEntity be, PlanetGlobeRenderState s, float partialTick,
            Vec3 cameraPos, ModelFeatureRenderer.CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, s, partialTick, cameraPos, breakProgress);
        s.skin = null;
        Level level = be.getLevel();
        if (level == null) {
            return;
        }
        String shown = be.shownDimension();
        String here = level.dimension().identifier().toString();
        BlockPos pos = be.getBlockPos();
        int cx = shown.equals(here) ? GlobeGeometry.centre(pos.getX()) : 0;
        int cz = shown.equals(here) ? GlobeGeometry.centre(pos.getZ()) : 0;
        MapTexture t = GlobeTextures.skin(shown, cx, cz);
        s.skin = t == null ? null : t.id;
        boolean animate = ClientMap.SETTINGS.animations();
        s.spin = animate ? GlobeGeometry.spin(level.getGameTime(), partialTick) : 0f;
        s.halo = animate;
        s.haloPulse = animate
                ? 0.5f + 0.5f * (float) Math.sin(((level.getGameTime() % 80L) + partialTick) * Math.PI * 2 / 80.0)
                : 0f;
    }

    @Override
    public void submit(PlanetGlobeRenderState s, PoseStack poseStack, SubmitNodeCollector collector,
            CameraRenderState camera) {
        Identifier skin = s.skin;
        if (skin == null) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(0.5f, CENTRE_Y, 0.5f);
        //? if >=26.3 {
        poseStack.rotate(Axis.ZP.rotationDegrees(TILT));
        poseStack.rotate(Axis.YP.rotationDegrees(s.spin));
        //?} else {
        /*poseStack.mulPose(Axis.ZP.rotationDegrees(TILT));
        poseStack.mulPose(Axis.YP.rotationDegrees(s.spin));
        *///?}
        poseStack.scale(RADIUS, RADIUS, RADIUS);
        collector.order(1).submitCustomGeometry(poseStack, MapSurfaces.type(skin), (pose, c) -> {
            for (int i = 0; i < GlobeGeometry.VERTICES; i++) {
                int o = i * 5;
                vertex(c, pose, SPHERE[o], SPHERE[o + 1], SPHERE[o + 2], SPHERE[o + 3], SPHERE[o + 4], 0xFFFFFFFF);
            }
        });
        if (s.halo) {
            int alpha = 40 + Math.round(50 * s.haloPulse);
            int argb = (alpha << 24) | HALO_RGB;
            collector.order(2).submitCustomGeometry(poseStack, MapSurfaces.type(MapSurfaces.INK), (pose, c) -> {
                for (int k = 0; k < HALO_SEGMENTS; k++) {
                    int o = k * 12;
                    for (int v = 0; v < 4; v++) {
                        vertex(c, pose, HALO[o + v * 3], HALO[o + v * 3 + 1], HALO[o + v * 3 + 2], 0.5f, 0.5f, argb);
                    }
                    for (int v = 3; v >= 0; v--) {
                        vertex(c, pose, HALO[o + v * 3], HALO[o + v * 3 + 1], HALO[o + v * 3 + 2], 0.5f, 0.5f, argb);
                    }
                }
            });
        }
        poseStack.popPose();
    }

    /** One vertex; the sphere's position doubles as its normal (the halo is flat and lit the same). */
    private static void vertex(VertexConsumer c, PoseStack.Pose pose, float x, float y, float z, float u, float v,
            int argb) {
        int a = argb >>> 24;
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        float len = (float) Math.sqrt(x * x + y * y + z * z);
        float nx = len < 1e-4f ? 0f : x / len;
        float ny = len < 1e-4f ? 1f : y / len;
        float nz = len < 1e-4f ? 0f : z / len;
        //? if >=1.21 {
        c.addVertex(pose, x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(MapSurfaces.FULL_BRIGHT)
                .setNormal(pose, nx, ny, nz);
        //?} else {
        /*c.vertex(pose, x, y, z)
                .color(r, g, b, a)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(MapSurfaces.FULL_BRIGHT)
                .normal(pose, nx, ny, nz)
                .endVertex();
        *///?}
    }
}

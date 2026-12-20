package za.co.neroland.neromaps.client.texture;

import java.nio.ByteBuffer;

import com.mojang.blaze3d.platform.NativeImage;
//? if >=1.21.5 {
import com.mojang.blaze3d.systems.RenderSystem;
//?}

import net.minecraft.client.Minecraft;
//? if >=26.4 {
import net.minecraft.client.renderer.texture.TextureResources;
//?} else {
/*import net.minecraft.client.renderer.texture.DynamicTexture;
*///?}
import net.minecraft.resources.Identifier;

import za.co.neroland.neromaps.engine.RgbaStaging;
import za.co.neroland.neromaps.perf.PerfCounters;

/**
 * One square RGBA texture created once and updated by sub-rectangle, never reallocated. Every
 * {@code //?} of the upload path lives here:
 * <ul>
 *   <li>26.2+: {@code writeToTexture(GpuTexture, ByteBuffer, mip, layer, x, y, w, h)} from one reused direct
 *       staging buffer;</li>
 *   <li>1.21.8 - 26.1.2: the 10-argument {@code writeToTexture} from the texture's own {@code NativeImage};</li>
 *   <li>1.21.5: the same without the layer argument;</li>
 *   <li>1.21.1 - 1.21.4: bind, then {@code NativeImage.upload}.</li>
 * </ul>
 * Backed by a {@code DynamicTexture} on every line, which keeps a CPU copy: memory is charged twice (GPU + CPU),
 * exactly as the texture budget accounts for the fallback. Render thread only.
 *
 * <p>Below 26.4 the texture manager owns the {@code DynamicTexture} and may close it behind our back (a texture
 * registered under the same id, or the manager closing its textures); a closed {@code DynamicTexture} has no pixels.
 * {@link #ensureLive()} notices that and builds a fresh texture under the same id, so an upload never touches a
 * closed image.
 */
public final class MapTexture {

    public final Identifier id;
    public final int size;
    //? if >=26.4 {
    // 26.4 has no DynamicTexture: a GPU texture plus a CPU image, registered through an external texture provider.
    private final TextureResources texture;
    private final NativeImage pixels;
    //?} else {
    /*private DynamicTexture texture;
    *///?}
    private final String label;
    private final ByteBuffer staging;
    private boolean closed;
    private boolean lost;

    public MapTexture(String name, int size) {
        this.id = Identifier.fromNamespaceAndPath("neromaps", "dynamic/" + name);
        this.size = size;
        this.label = "neromaps " + name;
        //? if >=26.4 {
        pixels = new NativeImage(size, size, true);
        com.mojang.renderpearl.api.device.GpuDevice device = RenderSystem.getDevice();
        com.mojang.renderpearl.api.textures.GpuTexture gpu = device.createTexture(label,
                com.mojang.renderpearl.api.textures.GpuTexture.USAGE_COPY_DST
                        | com.mojang.renderpearl.api.textures.GpuTexture.USAGE_TEXTURE_BINDING,
                com.mojang.renderpearl.api.GpuFormat.RGBA8_UNORM, size, size, 1, 1);
        texture = new TextureResources(gpu, device.createTextureView(gpu),
                RenderSystem.getSamplerCache().getRepeat(com.mojang.renderpearl.api.textures.FilterMode.NEAREST));
        pixels.writeToGpuTexture(device.createCommandEncoder(), gpu);
        Minecraft.getInstance().getTextureManager().registerProvider(id,
                new net.minecraft.client.renderer.texture.ExternalTextureProvider(texture));
        //?} else {
        /*texture = newTexture(label, size);
        Minecraft.getInstance().getTextureManager().register(id, texture);
        *///?}
        staging = RgbaStaging.allocate(16, 16);
        PerfCounters.textureBytes += bytes();
    }

    //? if <26.4 && >=1.21.5 {
    /*private static DynamicTexture newTexture(String debugName, int size) {
        return new DynamicTexture(debugName, size, size, true);
    }
    *///?} else if <1.21.5 {
    /*private static DynamicTexture newTexture(String debugName, int size) {
        return new DynamicTexture(size, size, true);
    }
    *///?}

    /**
     * True when this texture can take an upload now. Below 26.4, if the texture manager closed the backing
     * {@code DynamicTexture}, a fresh one is built and registered under the same id; the content is then blank, and
     * {@link #takeLost()} answers true once so the owner can redraw it. False only after {@link #close()}.
     */
    public boolean ensureLive() {
        if (closed) {
            return false;
        }
        //? if <26.4 {
        /*if (texture.getPixels() == null) {
            texture = newTexture(label, size);
            Minecraft.getInstance().getTextureManager().register(id, texture);
            lost = true;
        }
        *///?}
        return true;
    }

    /** True once after {@link #ensureLive()} rebuilt a closed texture (its content is blank). */
    public boolean takeLost() {
        boolean l = lost;
        lost = false;
        return l;
    }

    /** Bytes charged to the texture budget: GPU texture plus the CPU-side copy. */
    public long bytes() {
        return (long) size * size * 4L * 2L;
    }

    //? if >=26.4 {
    public TextureResources texture() {
        return texture;
    }
    //?} else {
    /*public DynamicTexture texture() {
        return texture;
    }
    *///?}

    /** Uploads a 16 x 16 patch {@code argb[off..]} (row stride {@code stride}) to texel {@code (x, y)}. */
    public void upload16(int[] argb, int off, int stride, int x, int y) {
        if (!ensureLive()) {
            return;
        }
        //? if >=26.4 {
        RgbaStaging.copy(argb, off, stride, 16, 16, staging);
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.texture(), staging, 0, 0, x, y, 16, 16);
        //?} else if >=26.2 {
        /*RgbaStaging.copy(argb, off, stride, 16, 16, staging);
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getTexture(), staging, 0, 0, x, y, 16, 16);
        *///?} else if >=1.21.8 {
        /*copyToImage(argb, off, stride, x, y);
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getTexture(), texture.getPixels(), 0, 0, x, y, 16, 16, x, y);
        *///?} else if >=1.21.5 {
        /*copyToImage(argb, off, stride, x, y);
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getTexture(), texture.getPixels(), 0, x, y, 16, 16, x, y);
        *///?} else if >=1.21.4 {
        /*copyToImage(argb, off, stride, x, y);
        texture.bind();
        texture.getPixels().upload(0, x, y, x, y, 16, 16, false);
        *///?} else {
        /*copyToImage(argb, off, stride, x, y);
        texture.bind();
        texture.getPixels().upload(0, x, y, x, y, 16, 16, false, false);
        *///?}
    }

    /** Writes the whole image from {@code argb} (size x size) and uploads it (small sprite sheets only). */
    public void uploadAll(int[] argb) {
        if (!ensureLive()) {
            return;
        }
        //? if >=26.4 {
        NativeImage image = pixels;
        //?} else {
        /*NativeImage image = texture.getPixels();
        *///?}
        if (image == null) {
            return;
        }
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                //? if >=1.21.2 {
                image.setPixel(x, y, argb[y * size + x]);
                //?} else {
                /*image.setPixelRGBA(x, y, RgbaStaging.toAbgr(argb[y * size + x]));
                *///?}
            }
        }
        //? if >=26.4 {
        image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture.texture());
        //?} else {
        /*texture.upload();
        *///?}
    }

    //? if >=1.21.2 && <26.2 {
    /*private void copyToImage(int[] argb, int off, int stride, int x0, int y0) {
        NativeImage image = texture.getPixels();
        if (image == null) {
            return;
        }
        for (int y = 0; y < 16; y++) {
            int row = off + y * stride;
            for (int x = 0; x < 16; x++) {
                image.setPixel(x0 + x, y0 + y, argb[row + x]);
            }
        }
    }
    *///?} else if <1.21.2 {
    /*private void copyToImage(int[] argb, int off, int stride, int x0, int y0) {
        NativeImage image = texture.getPixels();
        if (image == null) {
            return;
        }
        for (int y = 0; y < 16; y++) {
            int row = off + y * stride;
            for (int x = 0; x < 16; x++) {
                image.setPixelRGBA(x0 + x, y0 + y, RgbaStaging.toAbgr(argb[row + x]));
            }
        }
    }
    *///?}

    public void close() {
        if (!closed) {
            closed = true;
            Minecraft.getInstance().getTextureManager().release(id);
            //? if >=26.4 {
            texture.close();
            pixels.close();
            //?}
            PerfCounters.textureBytes -= bytes();
        }
    }
}

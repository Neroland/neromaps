package za.co.neroland.neromaps.client.texture;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.engine.FieldRegions;

/**
 * The world map's field heat-map textures: one {@link FieldRegions#REGION_CHUNKS}-texel square texture per visible
 * region (one texel per chunk), least recently used out past {@link #CAPACITY}, re-uploaded only when the region's
 * answer, the field or the opacity changes, at most {@link #UPLOADS_PER_FRAME} uploads a frame. Released when the
 * screen closes. Render thread only.
 */
public final class FieldTextures {

    /** Most textures held (each 32 x 32, so about 8 KiB with its CPU copy). */
    public static final int CAPACITY = FieldRegions.MAX_VISIBLE + 16;
    /** Most uploads per frame. */
    public static final int UPLOADS_PER_FRAME = 8;

    private static int names;

    private static final class Entry {
        final MapTexture texture;
        long stamp = Long.MIN_VALUE;
        long lastUse;

        Entry(MapTexture t) {
            texture = t;
        }
    }

    private final Map<Long, Entry> entries = new HashMap<>();
    private final int[] pixels = new int[FieldRegions.CELLS];
    private long frame;
    private int budget;

    public void beginFrame() {
        frame++;
        budget = UPLOADS_PER_FRAME;
    }

    /**
     * The texture for a region drawn with a ramp, range and opacity, or null when none is ready this frame.
     * {@code look} identifies the field and opacity: a change re-uploads.
     */
    public @Nullable MapTexture texture(FieldRegions.Region r, int ramp, float min, float max, float opacity,
            int look) {
        long key = FieldRegions.key(r.rx(), r.rz());
        Entry e = entries.get(key);
        long stamp = ((long) look << 32) | (r.version() & 0xFFFFFFFFL);
        if (e == null) {
            if (budget <= 0) {
                return null;
            }
            if (entries.size() >= CAPACITY) {
                evict();
            }
            e = new Entry(new MapTexture("field_" + names++, FieldRegions.REGION_CHUNKS));
            entries.put(key, e);
        }
        e.lastUse = frame;
        if (e.texture.ensureLive() && e.texture.takeLost()) {
            e.stamp = Long.MIN_VALUE; // the texture manager closed it: redraw into the fresh one
        }
        if (e.stamp != stamp) {
            if (budget <= 0) {
                return e.stamp == Long.MIN_VALUE ? null : e.texture; // stale for a frame or two
            }
            budget--;
            FieldRegions.pack(r, ramp, min, max, opacity, pixels);
            e.texture.uploadAll(pixels);
            e.stamp = stamp;
        }
        return e.texture;
    }

    private void evict() {
        Long oldest = null;
        long use = Long.MAX_VALUE;
        for (Map.Entry<Long, Entry> en : entries.entrySet()) {
            if (en.getValue().lastUse < use) {
                use = en.getValue().lastUse;
                oldest = en.getKey();
            }
        }
        if (oldest != null) {
            entries.remove(oldest).texture.close();
        }
    }

    /** Releases every texture. */
    public void close() {
        List<Entry> all = new ArrayList<>(entries.values());
        entries.clear();
        for (Iterator<Entry> it = all.iterator(); it.hasNext();) {
            it.next().texture.close();
        }
    }
}

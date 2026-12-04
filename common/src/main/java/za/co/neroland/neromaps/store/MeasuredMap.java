package za.co.neroland.neromaps.store;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.mojang.serialization.Codec;

/**
 * Where one player has measured each measured-only field (a Geiger counter's radiation, a probe's pollution): per field
 * id, an {@link ExploredMap} of chunks, nothing else. No value, no timestamp, no order: the readings themselves stay
 * with the mod that owns the field and are asked again each time the map is drawn. At most {@link #MAX_FIELDS} field
 * ids per player and {@link #MAX_REGIONS} regions per field and dimension; past either cap new marks are not recorded.
 */
public final class MeasuredMap {

    /** Most field ids kept per player. */
    public static final int MAX_FIELDS = 16;
    /** Most 32 x 32-chunk regions kept per field and dimension. */
    public static final int MAX_REGIONS = 1024;
    /** Longest field id kept (a namespaced id). */
    public static final int MAX_ID_LENGTH = 128;

    public static final Codec<MeasuredMap> CODEC = Codec.unboundedMap(Codec.STRING, ExploredMap.CODEC)
            .xmap(MeasuredMap::new, m -> m.fields);

    private final Map<String, ExploredMap> fields;

    public MeasuredMap() {
        this.fields = new LinkedHashMap<>();
    }

    private MeasuredMap(Map<String, ExploredMap> stored) {
        this.fields = new LinkedHashMap<>();
        for (Map.Entry<String, ExploredMap> e : stored.entrySet()) {
            if (fields.size() >= MAX_FIELDS) {
                break;
            }
            if (validId(e.getKey()) && !e.getValue().isEmpty()) {
                fields.put(e.getKey(), e.getValue());
            }
        }
    }

    static boolean validId(String id) {
        return id != null && !id.isEmpty() && id.length() <= MAX_ID_LENGTH && id.indexOf(':') > 0;
    }

    /**
     * Marks every chunk within {@code radius} chunks (a square, clamped to 0..8) of {@code (chunkX, chunkZ)} as
     * measured for {@code field} in {@code dimension}. Returns true when anything new was recorded. A new field id past
     * {@link #MAX_FIELDS} is refused.
     */
    public boolean mark(String field, String dimension, int chunkX, int chunkZ, int radius) {
        if (!validId(field) || dimension == null || dimension.isEmpty()) {
            return false;
        }
        ExploredMap m = fields.get(field);
        if (m == null) {
            if (fields.size() >= MAX_FIELDS) {
                return false;
            }
            m = new ExploredMap();
            fields.put(field, m);
        }
        int r = Math.max(0, Math.min(8, radius));
        boolean changed = false;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                changed |= m.mark(dimension, chunkX + dx, chunkZ + dz, MAX_REGIONS);
            }
        }
        if (m.isEmpty()) {
            fields.remove(field); // the region cap refused everything: keep no empty entry
        }
        return changed;
    }

    public boolean isMeasured(String field, String dimension, int chunkX, int chunkZ) {
        ExploredMap m = fields.get(field);
        return m != null && m.isExplored(dimension, chunkX, chunkZ);
    }

    /** The measured chunks of one field, or null when the player measured none. */
    public @org.jetbrains.annotations.Nullable ExploredMap field(String field) {
        return fields.get(field);
    }

    public Set<String> fieldIds() {
        return java.util.Collections.unmodifiableSet(fields.keySet());
    }

    public int size() {
        return fields.size();
    }

    /** Forgets one field (its mod is gone, or the player asked). */
    public boolean forget(String field) {
        return fields.remove(field) != null;
    }

    public boolean isEmpty() {
        for (ExploredMap m : fields.values()) {
            if (!m.isEmpty()) {
                return false;
            }
        }
        return true;
    }
}

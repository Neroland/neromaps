package za.co.neroland.neromaps.server.layers;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.fog.Visibility;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.store.ExploredMap;
import za.co.neroland.neromaps.store.MapPlayerState;
import za.co.neroland.neromaps.store.PlayerRecord;

/**
 * The privacy cut of a field answer (pure, tested): of the chunks a provider returned, keep only those the viewer may
 * see ({@code visible}: their fog of war, or everything on a public map) and, for a measured-only field, only those
 * they measured themselves ({@code measured}). Non-finite values are dropped; at most {@code max} chunks are kept.
 */
public final class FieldCut {

    /** A yes/no question about one chunk. */
    @FunctionalInterface
    public interface ChunkTest {
        boolean test(int chunkX, int chunkZ);
    }

    /** What survives: packed chunks ({@link Payloads.FieldData#pack}), their values, and whether it was cut short. */
    public record Cut(long[] chunks, float[] values, boolean truncated) {
    }

    private FieldCut() {
    }

    /**
     * Whether a field answer is cut to the viewer's own measured chunks: only a measured-only field, and only while the
     * operator has not made fields public ({@code fieldsPublic}). Fog of war applies either way.
     */
    public static boolean measuredCut(boolean measuredOnly, boolean fieldsPublic) {
        return measuredOnly && !fieldsPublic;
    }

    /**
     * Cuts parallel arrays {@code xs}, {@code zs}, {@code values} (the provider's answer). {@code measured} null means
     * the field is not measured-only.
     */
    public static Cut cut(int[] xs, int[] zs, float[] values, ChunkTest visible, @Nullable ChunkTest measured,
            int max, boolean truncatedBefore) {
        int n = Math.min(xs.length, Math.min(zs.length, values.length));
        long[] c = new long[Math.min(n, Math.max(0, max))];
        float[] v = new float[c.length];
        int k = 0;
        boolean truncated = truncatedBefore;
        for (int i = 0; i < n; i++) {
            float value = values[i];
            if (!Float.isFinite(value)) {
                continue;
            }
            int x = xs[i];
            int z = zs[i];
            if (!visible.test(x, z) || (measured != null && !measured.test(x, z))) {
                continue;
            }
            if (k >= c.length) {
                truncated = true;
                break;
            }
            c[k] = Payloads.FieldData.pack(x, z);
            v[k] = value;
            k++;
        }
        return new Cut(java.util.Arrays.copyOf(c, k), java.util.Arrays.copyOf(v, k), truncated);
    }

    /**
     * The whole viewer cut of one field answer: fog of war ({@link Visibility}, own explored map plus live map grants,
     * or everything on a public map) and, for a measured-only field while fields are not public, the viewer's own
     * measured chunks of that field. The one rule the in-game field request and the link module's {@code fields}
     * section both apply.
     */
    public static Cut forViewer(MapPlayerState state, UUID viewer, String field, String dimension, boolean measuredOnly,
            boolean publicMap, boolean fieldsPublic, int[] xs, int[] zs, float[] values, int max,
            boolean truncatedBefore) {
        Visibility v = Visibility.of(state, viewer, dimension, publicMap);
        ChunkTest measured = null;
        if (measuredCut(measuredOnly, fieldsPublic)) {
            ExploredMap m = state.find(viewer).map(PlayerRecord::measured).map(mm -> mm.field(field)).orElse(null);
            measured = m == null ? (x, z) -> false : (x, z) -> m.isExplored(dimension, x, z);
        }
        return cut(xs, zs, values, v::chunk, measured, max, truncatedBefore);
    }
}

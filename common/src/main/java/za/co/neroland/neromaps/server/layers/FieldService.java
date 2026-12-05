package za.co.neroland.neromaps.server.layers;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.nerolandcore.map.MapBounds;
import za.co.neroland.nerolandcore.map.MapEvents;
import za.co.neroland.nerolandcore.map.MapFieldInfo;
import za.co.neroland.nerolandcore.map.MapFieldResult;
import za.co.neroland.nerolandcore.map.MapLayerRegistry;
import za.co.neroland.nerolandcore.map.MapViewer;

import za.co.neroland.neromaps.network.MapNetwork;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.server.MapServer;
import za.co.neroland.neromaps.store.MapPlayerState;
import za.co.neroland.neromaps.store.PlayerStore;

/**
 * Fields (Core 1.27.0 heat maps: pollution, radiation, growth). The catalogue goes to every protocol-2 client; a
 * viewer asks for one field over the bounds they look at ({@link Payloads.FieldRequest}, rate-limited by
 * {@code ServerHandlers}) and gets the guarded {@link MapLayerRegistry#queryField} answer, timed against the provider's
 * budget, then cut ({@link FieldCut}) to the chunks they may see: their fog of war (everything on a public map) and,
 * for a measured-only field, the chunks they measured themselves.
 *
 * <p>Measuring is Core's {@code MapEvents.FieldMeasured}: a mod reports that a player took a reading, and NeroMaps
 * records which chunks that covered in the player's own record ({@code MeasuredMap}: chunks only, no value, no time).
 * The listener only queues; the server second drains the queue into the store. NeroMaps' own Survey Kit writes the same
 * record directly ({@link #survey}). With the {@code fieldsPublic} policy on, measured-only fields are cut to fog of
 * war only ({@link FieldCut#measuredCut}). Nothing here is logged.
 */
public final class FieldService {

    /** Widest field request, in blocks per axis (64 x 64 chunks). */
    public static final int MAX_SPAN_BLOCKS = 1024;
    /** Most queued readings (a burst beyond it is dropped). */
    public static final int MAX_QUEUED = 4096;
    /** Most readings written per second. */
    public static final int DRAIN_PER_SECOND = 512;

    private static final ConcurrentLinkedQueue<MapEvents.FieldMeasured> MEASURED = new ConcurrentLinkedQueue<>();
    private static final AtomicBoolean LISTENING = new AtomicBoolean();
    private static long requests;
    private static long chunksSent;

    private FieldService() {
    }

    /** Subscribes to Core's readings once (common init). The listener only queues. */
    public static void init() {
        if (LISTENING.compareAndSet(false, true)) {
            MapEvents.onFieldMeasured(e -> {
                if (MEASURED.size() < MAX_QUEUED) {
                    MEASURED.add(e);
                }
            });
        }
    }

    public static void reset() {
        MEASURED.clear();
    }

    /** Erasure: readings still queued for this player are dropped, so none can write after the erasure. */
    public static void forget(UUID id) {
        MEASURED.removeIf(e -> e.viewer().equals(id));
    }

    /** The wire form of one field. */
    public static Payloads.FieldInfo of(MapFieldInfo f) {
        return new Payloads.FieldInfo(f.id().toString(), f.titleKey(), f.unitKey() == null ? "" : f.unitKey(), f.min(),
                f.max(), f.ramp().ordinal(), f.measuredOnly(), f.schema());
    }

    /** The registered fields (empty while the {@code fields} policy is off), capped. */
    public static List<Payloads.FieldInfo> catalogue(boolean policyOn) {
        List<Payloads.FieldInfo> out = new ArrayList<>();
        if (!policyOn) {
            return out;
        }
        for (MapFieldInfo f : MapLayerRegistry.fields()) {
            if (out.size() >= Payloads.MAX_FIELDS) {
                break;
            }
            out.add(of(f));
        }
        return out;
    }

    /** Sends the catalogue to a protocol-2 client (on its {@code ClientHello}). */
    public static void sendCatalogue(ServerPlayer p) {
        if (LayerService.protocol(p.getUUID()) >= 2) {
            MapNetwork.send(p, new Payloads.FieldCatalogue(catalogue(MapServer.policy().fields())));
        }
    }

    private static @Nullable MapFieldInfo field(String id) {
        for (MapFieldInfo f : MapLayerRegistry.fields()) {
            if (f.id().toString().equals(id)) {
                return f;
            }
        }
        return null;
    }

    /** Clamps request bounds to {@link #MAX_SPAN_BLOCKS} per axis about their centre (pure, tested). */
    public static int[] clamp(int minX, int minZ, int maxX, int maxZ) {
        long x0 = Math.min(minX, maxX);
        long x1 = Math.max(minX, maxX);
        long z0 = Math.min(minZ, maxZ);
        long z1 = Math.max(minZ, maxZ);
        int half = MAX_SPAN_BLOCKS / 2;
        if (x1 - x0 > MAX_SPAN_BLOCKS) {
            long c = (x0 + x1) / 2;
            x0 = c - half;
            x1 = c + half - 1;
        }
        if (z1 - z0 > MAX_SPAN_BLOCKS) {
            long c = (z0 + z1) / 2;
            z0 = c - half;
            z1 = c + half - 1;
        }
        return new int[] {(int) x0, (int) z0, (int) x1, (int) z1};
    }

    /** A provider's raw answer to one field query, before the viewer's cut ({@link FieldCut#forViewer}). */
    public record Raw(boolean measuredOnly, boolean failed, int[] xs, int[] zs, float[] values, boolean truncated) {
    }

    /** The server level of {@code dimension}, or null: nothing is ever queried for a made-up dimension. */
    public static @Nullable ResourceKey<Level> levelKey(MinecraftServer s, String dimension) {
        for (ServerLevel l : s.getAllLevels()) {
            if (l.dimension().identifier().toString().equals(dimension)) {
                return l.dimension();
            }
        }
        return null;
    }

    /**
     * Asks a field's provider, through the guarded {@link MapLayerRegistry#queryField} as {@code viewer}, over the
     * clamped bounds, and accounts the time against the provider's budget. Null when the field or the dimension is
     * unknown or the provider is skipped for being over budget. The one query both the in-game request and the link
     * module's {@code fields} section use; the caller checks the policy and applies {@link FieldCut#forViewer}.
     */
    public static @Nullable Raw query(MinecraftServer s, MapViewer viewer, String fieldId, String dimension, int minX,
            int minZ, int maxX, int maxZ) {
        MapFieldInfo info = field(fieldId);
        if (info == null) {
            return null;
        }
        String mod = info.modId();
        if (LayerService.skipping(mod)) {
            return null; // over budget: the client keeps what it had and asks again later
        }
        ResourceKey<Level> dim = levelKey(s, dimension);
        if (dim == null) {
            return null;
        }
        int[] b = clamp(minX, minZ, maxX, maxZ);
        MapFieldResult r = MapLayerRegistry.queryField(mod, viewer, info.id(), dim, new MapBounds(b[0], b[1], b[2],
                b[3]));
        LayerService.timed(mod, r.elapsedNanos());
        requests++;
        if (r.failed()) {
            return new Raw(info.measuredOnly(), true, new int[0], new int[0], new float[0], false);
        }
        int n = r.size();
        int[] xs = new int[n];
        int[] zs = new int[n];
        float[] values = new float[n];
        for (int i = 0; i < n; i++) {
            xs[i] = r.chunkX(i);
            zs[i] = r.chunkZ(i);
            values[i] = r.value(i);
        }
        return new Raw(info.measuredOnly(), false, xs, zs, values, r.truncated());
    }

    /** A field request (server thread; already rate-limited and checked for the sender). */
    public static void request(ServerPlayer p, Payloads.FieldRequest msg) {
        if (!MapServer.policy().fields()) {
            return;
        }
        MinecraftServer s = MapServer.server();
        if (s == null) {
            return;
        }
        Raw raw = query(s, MapViewer.of(p), msg.field(), msg.dimension(), msg.minX(), msg.minZ(), msg.maxX(),
                msg.maxZ());
        if (raw == null) {
            return;
        }
        if (raw.failed()) {
            MapNetwork.send(p, new Payloads.FieldData(msg.seq(), msg.field(), msg.dimension(), new long[0],
                    new float[0], false));
            return;
        }
        FieldCut.Cut cut = FieldCut.forViewer(PlayerStore.get(s), p.getUUID(), msg.field(), msg.dimension(),
                raw.measuredOnly(), MapServer.policy().publicMap(), MapServer.policy().fieldsPublic(), raw.xs(),
                raw.zs(), raw.values(), Payloads.MAX_FIELD_CHUNKS, raw.truncated());
        chunksSent += cut.chunks().length;
        MapNetwork.send(p, new Payloads.FieldData(msg.seq(), msg.field(), msg.dimension(), cut.chunks(),
                cut.values(), cut.truncated()));
    }

    /**
     * Writes queued readings into the store (server second): only for a registered measured-only field, only while
     * the {@code fields} policy is on. A reading for any other field records nothing.
     */
    public static void drainMeasured(MinecraftServer s) {
        if (MEASURED.isEmpty()) {
            return;
        }
        if (!MapServer.policy().fields()) {
            MEASURED.clear();
            return;
        }
        MapPlayerState state = PlayerStore.get(s);
        MapEvents.FieldMeasured e;
        int budget = DRAIN_PER_SECOND;
        while (budget-- > 0 && (e = MEASURED.poll()) != null) {
            MapFieldInfo info = MapLayerRegistry.field(e.field()).orElse(null);
            if (info == null || !info.measuredOnly()) {
                continue;
            }
            state.markMeasured(e.viewer(), info.id().toString(), e.dimension().identifier().toString(), e.chunkX(),
                    e.chunkZ(), e.radiusChunks());
            za.co.neroland.neromaps.link.MapsLinkEvents.fields(e.viewer());
        }
    }

    /**
     * The Survey Kit (server thread): measures every registered measured-only field around the player's chunk in the
     * dimension they stand in, straight into their own record (the same store write as a Core reading; NeroMaps never
     * fires Core's event as if it were the field's provider). Chunks only, no value, no time.
     */
    public static za.co.neroland.neromaps.item.SurveyRules.Plan survey(ServerPlayer p) {
        List<za.co.neroland.neromaps.item.SurveyRules.Field> registered = new ArrayList<>();
        for (MapFieldInfo f : MapLayerRegistry.fields()) {
            registered.add(new za.co.neroland.neromaps.item.SurveyRules.Field(f.id().toString(), f.measuredOnly()));
        }
        za.co.neroland.neromaps.item.SurveyRules.Plan plan =
                za.co.neroland.neromaps.item.SurveyRules.plan(MapServer.policy().fields(), registered);
        MinecraftServer s = MapServer.server();
        if (s == null || plan.fields().isEmpty()) {
            return plan;
        }
        MapPlayerState state = PlayerStore.get(s);
        String dim = MapServer.dimension(p);
        int cx = p.blockPosition().getX() >> 4;
        int cz = p.blockPosition().getZ() >> 4;
        for (String field : plan.fields()) {
            state.markMeasured(p.getUUID(), field, dim, cx, cz, za.co.neroland.neromaps.item.SurveyRules.RADIUS);
        }
        za.co.neroland.neromaps.link.MapsLinkEvents.fields(p.getUUID());
        return plan;
    }

    public static List<String> perfLines() {
        return List.of("field requests " + requests + ", field chunks sent " + chunksSent + ", readings queued "
                + MEASURED.size());
    }
}

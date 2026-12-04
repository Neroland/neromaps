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

import za.co.neroland.neromaps.fog.Visibility;
import za.co.neroland.neromaps.network.MapNetwork;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.server.MapServer;
import za.co.neroland.neromaps.store.ExploredMap;
import za.co.neroland.neromaps.store.MapPlayerState;
import za.co.neroland.neromaps.store.PlayerRecord;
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

    /** A field request (server thread; already rate-limited and checked for the sender). */
    public static void request(ServerPlayer p, Payloads.FieldRequest msg) {
        if (!MapServer.policy().fields()) {
            return;
        }
        MinecraftServer s = MapServer.server();
        if (s == null) {
            return;
        }
        MapFieldInfo info = field(msg.field());
        if (info == null) {
            return;
        }
        String mod = info.modId();
        if (LayerService.skipping(mod)) {
            return; // over budget: the client keeps what it had and asks again later
        }
        ResourceKey<Level> dim = null;
        for (ServerLevel l : s.getAllLevels()) {
            if (l.dimension().identifier().toString().equals(msg.dimension())) {
                dim = l.dimension();
                break;
            }
        }
        if (dim == null) {
            return; // never queries a made-up dimension
        }
        int[] b = clamp(msg.minX(), msg.minZ(), msg.maxX(), msg.maxZ());
        MapViewer viewer = MapViewer.of(p);
        MapFieldResult r = MapLayerRegistry.queryField(mod, viewer, info.id(), dim, new MapBounds(b[0], b[1], b[2],
                b[3]));
        LayerService.timed(mod, r.elapsedNanos());
        requests++;
        if (r.failed()) {
            MapNetwork.send(p, new Payloads.FieldData(msg.seq(), msg.field(), msg.dimension(), new long[0],
                    new float[0], false));
            return;
        }
        UUID id = p.getUUID();
        MapPlayerState state = PlayerStore.get(s);
        Visibility v = Visibility.of(state, id, msg.dimension(), MapServer.policy().publicMap());
        FieldCut.ChunkTest measured = null;
        if (FieldCut.measuredCut(info.measuredOnly(), MapServer.policy().fieldsPublic())) {
            ExploredMap m = state.find(id).map(PlayerRecord::measured).map(mm -> mm.field(msg.field())).orElse(null);
            String d = msg.dimension();
            measured = m == null ? (x, z) -> false : (x, z) -> m.isExplored(d, x, z);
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
        FieldCut.Cut cut = FieldCut.cut(xs, zs, values, v::chunk, measured, Payloads.MAX_FIELD_CHUNKS,
                r.truncated());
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
        return plan;
    }

    public static List<String> perfLines() {
        return List.of("field requests " + requests + ", field chunks sent " + chunksSent + ", readings queued "
                + MEASURED.size());
    }
}

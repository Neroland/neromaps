package za.co.neroland.neromaps.server.layers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;

import za.co.neroland.nerolandcore.map.MapLayerProvider;
import za.co.neroland.nerolandcore.map.MapLayerRegistry;
import za.co.neroland.nerolandcore.map.MapRange;
import za.co.neroland.nerolandcore.map.MapViewer;

import za.co.neroland.neromaps.network.MapNetwork;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.server.MapServer;

/**
 * Travel ranges (Core 1.27.0 {@link MapRange}): every {@link RangeCadence#POLL_TICKS} ticks, each online protocol-2
 * viewer's own ranges from every provider (the guarded {@link MapLayerRegistry#ranges}), timed against the same
 * per-provider budget as layer queries, and sent by {@link RangeCadence}'s rule: a range that appears or disappears at
 * once, a changed value at most once a second, nothing when nothing changed. The client centres them on the player; no
 * position travels. Never stored or logged, and sent to nobody but their viewer: the last list sent (and when) lives
 * here for the session only, keyed by the viewer, and goes on logout, dimension change and erasure.
 */
public final class RangeService {

    /** What one viewer was last sent, and the server tick it went out on. Session memory only. */
    private record Sent(List<Payloads.RangeInfo> ranges, long tick) {
    }

    private static final Map<UUID, Sent> LAST = new HashMap<>();

    private RangeService() {
    }

    public static void reset() {
        LAST.clear();
    }

    public static void forget(UUID id) {
        LAST.remove(id);
    }

    /** The wire form of one range. */
    public static Payloads.RangeInfo of(MapRange r) {
        int[] safe = new int[Math.min(Payloads.MAX_SAFE_POINTS, r.safePoints().size()) * 2];
        for (int i = 0; i < safe.length / 2; i++) {
            safe[i * 2] = r.safePoints().get(i).x();
            safe[i * 2 + 1] = r.safePoints().get(i).z();
        }
        return new Payloads.RangeInfo(r.id().toString(), r.dimension().identifier().toString(), r.reachBlocks(),
                r.warnBlocks(), r.icon().toString(), LayerItems.label(r.label()), r.argb(), safe);
    }

    /** One viewer's ranges from every provider, and whether a provider was skipped for its time budget. */
    public record Collected(List<Payloads.RangeInfo> ranges, boolean skipped) {
    }

    /**
     * The ranges {@code viewer} may see, from every provider through the guarded {@link MapLayerRegistry#ranges}, timed
     * against the per-provider budget and capped at {@link Payloads#MAX_RANGES}. The one path both the in-game poll and
     * the link module's {@code ranges} section use (the link asks only for an online viewer).
     */
    public static Collected collect(MapViewer viewer) {
        List<Payloads.RangeInfo> out = new ArrayList<>();
        boolean skipped = false;
        for (MapLayerProvider provider : MapLayerRegistry.providers()) {
            String mod = provider.modId();
            if (LayerService.skipping(mod)) {
                skipped = true;
                continue;
            }
            long t0 = System.nanoTime();
            List<MapRange> ranges = MapLayerRegistry.ranges(mod, viewer);
            LayerService.timed(mod, System.nanoTime() - t0);
            for (MapRange r : ranges) {
                if (out.size() >= Payloads.MAX_RANGES) {
                    break;
                }
                out.add(of(r));
            }
        }
        return new Collected(out, skipped);
    }

    /** Every {@link RangeCadence#POLL_TICKS} server ticks (server thread); {@code tick} is the server's tick count. */
    public static void poll(List<ServerPlayer> players, long tick) {
        if (!MapServer.policy().ranges()) {
            LAST.clear();
            return;
        }
        if (MapLayerRegistry.providers().isEmpty()) {
            return;
        }
        for (ServerPlayer p : players) {
            UUID id = p.getUUID();
            if (LayerService.protocol(id) < 2) {
                continue;
            }
            Collected c = collect(MapViewer.of(p));
            List<Payloads.RangeInfo> out = c.ranges();
            boolean skipped = c.skipped();
            Sent last = LAST.get(id);
            if (skipped && last != null) {
                continue; // a skipped provider's ranges are not dropped from the client meanwhile
            }
            switch (RangeCadence.decide(last == null ? null : last.ranges(), out,
                    last == null ? Long.MAX_VALUE : tick - last.tick())) {
                case SEND -> {
                    LAST.put(id, new Sent(List.copyOf(out), tick));
                    MapNetwork.send(p, new Payloads.Ranges(out));
                }
                case NONE -> {
                    if (last == null) {
                        LAST.put(id, new Sent(List.of(), tick));
                    }
                }
                default -> {
                    // HOLD: changed but sent within the last second; a later poll sends it
                }
            }
        }
    }
}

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
 * Travel ranges (Core 1.27.0 {@link MapRange}): once a second, each online protocol-2 viewer's own ranges from every
 * provider (the guarded {@link MapLayerRegistry#ranges}), timed against the same per-provider budget as layer queries,
 * sent only when they changed. The client centres them on the player; no position travels. Never stored: the last
 * list sent lives here for the session only, keyed by the viewer, and goes on logout.
 */
public final class RangeService {

    private static final Map<UUID, List<Payloads.RangeInfo>> LAST = new HashMap<>();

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

    /** Once a second (server thread), after the layer refreshes. */
    public static void second(List<ServerPlayer> players) {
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
            MapViewer viewer = MapViewer.of(p);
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
            List<Payloads.RangeInfo> last = LAST.get(id);
            if (skipped && last != null) {
                continue; // a skipped provider's ranges are not dropped from the client meanwhile
            }
            if (last == null ? !out.isEmpty() : !last.equals(out)) {
                LAST.put(id, out);
                MapNetwork.send(p, new Payloads.Ranges(out));
            } else if (last == null) {
                LAST.put(id, out);
            }
        }
    }
}

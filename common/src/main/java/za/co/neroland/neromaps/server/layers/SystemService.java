package za.co.neroland.neromaps.server.layers;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.server.level.ServerPlayer;

import za.co.neroland.nerolandcore.map.MapBody;
import za.co.neroland.nerolandcore.map.MapBodyLink;
import za.co.neroland.nerolandcore.map.MapLayerProvider;
import za.co.neroland.nerolandcore.map.MapLayerRegistry;
import za.co.neroland.nerolandcore.map.MapSystem;
import za.co.neroland.nerolandcore.map.MapViewer;

import za.co.neroland.neromaps.network.MapNetwork;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.server.MapServer;

/**
 * The system chart (Core 1.27.0 {@link MapSystem}): on a viewer's request, every provider's chart for that viewer (the
 * guarded {@link MapLayerRegistry#system}), timed against the per-provider budget and merged: bodies deduplicated by
 * id, links by provider and id, links to an unknown body dropped, capped at {@link Payloads#MAX_BODIES} and
 * {@link Payloads#MAX_BODY_LINKS}. Never stored.
 */
public final class SystemService {

    private SystemService() {
    }

    /** Merges per-provider charts (pure, tested). */
    public static Payloads.SystemChart merge(List<MapSystem> charts) {
        List<Payloads.Body> bodies = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (MapSystem s : charts) {
            for (MapBody b : s.bodies()) {
                if (bodies.size() >= Payloads.MAX_BODIES) {
                    break;
                }
                String id = b.id().toString();
                if (!ids.add(id)) {
                    continue;
                }
                bodies.add(new Payloads.Body(id, b.dimension() == null ? "" : b.dimension().identifier().toString(),
                        b.parent() == null ? "" : b.parent().toString(), b.orbit(), b.size(), b.kind().ordinal(),
                        b.icon().toString(), LayerItems.label(b.label()), b.visited()));
            }
        }
        List<Payloads.BodyLink> links = new ArrayList<>();
        Set<String> linkIds = new HashSet<>();
        for (int i = 0; i < charts.size(); i++) {
            for (MapBodyLink l : charts.get(i).links()) {
                if (links.size() >= Payloads.MAX_BODY_LINKS) {
                    break;
                }
                String from = l.from().toString();
                String to = l.to().toString();
                if (!ids.contains(from) || !ids.contains(to) || !linkIds.add(i + "|" + l.id())) {
                    continue;
                }
                links.add(new Payloads.BodyLink(l.id(), from, to, l.flow().ordinal(), l.directed(),
                        LayerItems.label(l.label()), l.argb()));
            }
        }
        return new Payloads.SystemChart(bodies, links);
    }

    /** A system-chart request (server thread; already rate-limited). */
    public static void request(ServerPlayer p) {
        if (!MapServer.policy().systemChart()) {
            return;
        }
        MapNetwork.send(p, chart(MapViewer.of(p)));
    }

    /**
     * The merged chart {@code viewer} may see (the guarded per-provider query, timed against the budget). The one path
     * both the in-game request and the link module's {@code system} section use; the caller checks the policy.
     */
    public static Payloads.SystemChart chart(MapViewer viewer) {
        List<MapSystem> charts = new ArrayList<>();
        for (MapLayerProvider provider : MapLayerRegistry.providers()) {
            String mod = provider.modId();
            if (LayerService.skipping(mod)) {
                continue;
            }
            long t0 = System.nanoTime();
            MapSystem s = MapLayerRegistry.system(mod, viewer);
            LayerService.timed(mod, System.nanoTime() - t0);
            if (!s.isEmpty()) {
                charts.add(s);
            }
        }
        return merge(charts);
    }
}

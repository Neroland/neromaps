package za.co.neroland.neromaps.server.tiles;

import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.fog.TileMask;
import za.co.neroland.neromaps.fog.Visibility;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.server.MapServer;
import za.co.neroland.neromaps.server.layers.LayerService;
import za.co.neroland.neromaps.store.PlayerStore;
import za.co.neroland.neromaps.store.Waypoint;
import za.co.neroland.neromaps.tile.TileCorruptException;
import za.co.neroland.neromaps.tile.TileKey;

/**
 * Serves time-lapse ({@link TileHistory}) to the world map. Fog of war is an access control here exactly as on the live
 * path ({@link TileService}): each tile is checked on the server thread against the viewer's explored map <em>today</em>
 * (own plus live grants, or the public map), a tile they cannot see is never answered, and a partly visible one is
 * masked on the worker through {@link TileService#answer}, the same code the live answer goes through. So nobody sees,
 * in the past, a column they could not see live now. History requests share the live path's per-viewer budget, its
 * answer generation (a revocation drops answers in flight) and its outbox. Nothing is answered while the
 * {@code timelapse} policy is off, and only to protocol-2 clients. Server thread, apart from the worker jobs.
 */
public final class HistoryService {

    private HistoryService() {
    }

    private static @Nullable String dimension(MinecraftServer s, String raw) {
        String dim = Waypoint.cleanId(raw, "");
        return TileService.knownDimension(s, dim) ? dim : null;
    }

    /** {@code HistoryDatesRequest}: the snapshot days of one dimension. */
    public static void dates(ServerPlayer p, Payloads.HistoryDatesRequest msg) {
        ServerLevel level = p.level();
        MinecraftServer s = level.getServer();
        if (!MapServer.policy().timelapse() || LayerService.protocol(p.getUUID()) < 2) {
            return;
        }
        String dim = dimension(s, msg.dimension());
        if (dim == null) {
            return; // never builds a directory or an index entry for a made-up dimension
        }
        UUID viewer = p.getUUID();
        if (TileService.BUDGET.overBudget(viewer, System.currentTimeMillis()) || !TileService.BUDGET.tryReserve(viewer)) {
            return;
        }
        CaptureService.ensureRunning(s);
        int gen = TileService.generation(viewer);
        boolean queued = CaptureService.onHistory(dim, (history, live) -> {
            TileService.BUDGET.dequeued();
            int[] days = history.days(dim, HistoryRules.MAX_DATES);
            TileService.queue(viewer, gen, new Payloads.HistoryDates(dim, days), days.length * 4);
        });
        if (!queued) {
            TileService.BUDGET.dequeued();
            TileService.BUDGET.finished(viewer);
        }
    }

    /** {@code HistoryTileRequest}: tiles as they looked on one day, masked to the viewer's fog of war today. */
    public static void tiles(ServerPlayer p, Payloads.HistoryTileRequest msg) {
        ServerLevel level = p.level();
        MinecraftServer s = level.getServer();
        int today = HistoryRules.epochDay(System.currentTimeMillis());
        if (!HistoryRules.acceptTiles(MapServer.policy().timelapse(), LayerService.protocol(p.getUUID()), msg.lod(),
                msg.epochDay(), today)) {
            return;
        }
        String dim = dimension(s, msg.dimension());
        if (dim == null) {
            return;
        }
        UUID viewer = p.getUUID();
        if (TileService.BUDGET.overBudget(viewer, System.currentTimeMillis())) {
            return;
        }
        CaptureService.PERF.tileRequests.incrementAndGet();
        CaptureService.ensureRunning(s);
        int lod = msg.lod();
        int day = msg.epochDay();
        Visibility v = Visibility.of(PlayerStore.get(s), viewer, dim, MapServer.policy().publicMap());
        int gen = TileService.generation(viewer);
        int n = Math.min(msg.tiles().length, msg.etags().length);
        for (int i = 0; i < n; i++) {
            long key = msg.tiles()[i];
            int tx = TileKey.tx(key);
            int tz = TileKey.tz(key);
            if (!LinkTiles.inWorld(lod, tx, tz)) {
                continue;
            }
            TileMask mask = TileMask.of(v, lod, tx, tz);
            if (mask.none()) {
                CaptureService.PERF.tilesHidden.incrementAndGet();
                continue; // hidden today: no answer, no work, same as a tile that never existed
            }
            if (!TileService.BUDGET.tryReserve(viewer)) {
                break; // asked again on the client's next round
            }
            long clientEtag = msg.etags()[i];
            boolean queued = CaptureService.onHistory(dim, (history, live) -> {
                TileService.BUDGET.dequeued();
                boolean sent = false;
                try {
                    Payloads.HistoryTile answer = answer(history, live, dim, lod, tx, tz, day, mask, clientEtag);
                    if (answer != null) {
                        TileService.queue(viewer, gen, answer, answer.data().length);
                        sent = true;
                    }
                } catch (TileCorruptException ex) {
                    // the live store recovers on its next read; no answer meanwhile
                } finally {
                    if (!sent) {
                        TileService.BUDGET.finished(viewer);
                    }
                }
            });
            if (!queued) {
                TileService.BUDGET.dequeued();
                TileService.BUDGET.finished(viewer);
                break;
            }
        }
    }

    /**
     * The history answer for one tile and one mask (worker thread; pure, tested): the tile as of {@code day}
     * ({@link TileHistory#asOf}), masked by {@link TileService#answer} exactly like a live tile. Null when there is
     * nothing to send.
     */
    public static Payloads.@Nullable HistoryTile answer(TileHistory history, ServerTileStore live, String dim, int lod,
            int tx, int tz, int day, TileMask mask, long clientEtag) throws TileCorruptException {
        ServerTileStore.Encoded e = TileHistory.asOf(history, live, dim, lod, tx, tz, day);
        if (e == null) {
            return null;
        }
        TileService.Reply r = TileService.answer(e, mask, clientEtag);
        return r == null ? null : new Payloads.HistoryTile(dim, lod, tx, tz, day, r.etag(), r.bytes());
    }
}

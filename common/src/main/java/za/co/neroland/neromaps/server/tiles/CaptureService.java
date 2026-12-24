package za.co.neroland.neromaps.server.tiles;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.NeroMapsCommon;
import za.co.neroland.neromaps.cache.TileDiskCache;
import za.co.neroland.neromaps.config.NeroMapsConfig;
import za.co.neroland.neromaps.scan.ChunkColumns;
import za.co.neroland.neromaps.scan.ColumnScanner;

/**
 * Server terrain capture. Block changes and newly explored chunks only add a dirty mark (always on,
 * cheap). Capture itself runs only while the {@code serverCapture} policy is on <em>and</em> something needs server
 * tiles ({@link CaptureDemand}): a tile request within {@code captureDemandMinutes}, a loaded wall map, or time-lapse
 * while someone is online ({@code timelapse} and {@code timelapseCapture} on). For time-lapse the loaded chunks around
 * each player are also marked once per server session, so explored terrain gets a baseline that later changes are
 * compared with. Then, at the end of each tick, it
 * snapshots dirty chunks that are already loaded until {@code captureBudgetMicros} is spent (a quarter of it while the
 * server is behind, nothing below {@code captureMinTps}); one worker thread scans, encodes, rebuilds the LOD pyramid
 * and writes atomically under {@code <world>/data/neromaps/tiles}. No chunk is ever loaded, generated, ticketed or
 * kept for the map.
 */
public final class CaptureService {

    public static final int QUEUE = 512;
    private static final String DIR = "data/neromaps/tiles";
    /** Time-lapse snapshots, beside (not inside) the tile cache, so its LRU cap never touches them. */
    private static final String HISTORY_DIR = "data/neromaps/history";
    /** How often the worker rewrites the time-lapse index while snapshots change. */
    private static final long HISTORY_INDEX_NANOS = 5L * 60_000_000_000L;

    public static final CapturePerf PERF = new CapturePerf();

    private static @Nullable MinecraftServer server;
    private static final Map<String, DirtyMarks> MARKS = new HashMap<>();
    /** Chunks already marked once this session for a first (baseline) capture, per dimension; memory only. */
    private static final Map<String, it.unimi.dsi.fastutil.longs.LongOpenHashSet> BASELINE = new HashMap<>();
    private static volatile CaptureDemand.Reason reason = CaptureDemand.Reason.NO_DEMAND;
    private static volatile boolean paused;
    private static final ConcurrentLinkedQueue<Object[]> RECAPTURE = new ConcurrentLinkedQueue<>();
    private static volatile double lastMspt;
    private static @Nullable ThreadPoolExecutor worker;
    private static @Nullable ArrayBlockingQueue<Runnable> queue;
    /** Worker-owned. */
    private static final Map<String, ServerTileStore> STORES = new HashMap<>();
    private static @Nullable TileDiskCache disk;
    private static volatile @Nullable TileHistory history;
    private static long historySaved;
    private static volatile long demandUntil;
    private static volatile int wallMaps;
    private static long estimateNanos = 20_000;
    private static int ticks;
    private static int rotate;

    private CaptureService() {
    }

    // --- marks (server thread, always on) ---------------------------------------------------------------------

    public static String dimension(ServerLevel level) {
        return level.dimension().identifier().toString();
    }

    private static DirtyMarks marks(String dim) {
        return MARKS.computeIfAbsent(dim, k -> new DirtyMarks());
    }

    /** A block changed (common mixin on {@code ServerLevel.sendBlockUpdated}). Marks the chunk; nothing more. */
    public static void blockChanged(ServerLevel level, BlockPos pos) {
        if (!level.getServer().isSameThread()) {
            return;
        }
        marks(dimension(level)).mark(pos.getX() >> 4, pos.getZ() >> 4);
        PERF.marks.incrementAndGet();
    }

    /** A chunk was explored for the first time by someone: capture it when capture next runs. */
    public static void explored(ServerLevel level, int chunkX, int chunkZ) {
        String dim = dimension(level);
        marks(dim).mark(chunkX, chunkZ);
        if (baselineWanted()) {
            baselineSeen(dim).add(DirtyMarks.key(chunkX, chunkZ)); // already queued: no second baseline mark
        }
        PERF.marks.incrementAndGet();
    }

    /**
     * A chunk in a player's explore radius (server thread, from the once-a-second exploration step when the player
     * entered a new chunk). For time-lapse, marks it the first time this server session, so terrain explored before
     * capture ever ran gets a baseline. Capture reads it only if it is still loaded when its turn comes.
     */
    public static void nearPlayer(ServerLevel level, int chunkX, int chunkZ) {
        if (!baselineWanted()) {
            return;
        }
        String dim = dimension(level);
        if (baselineSeen(dim).add(DirtyMarks.key(chunkX, chunkZ))) {
            marks(dim).mark(chunkX, chunkZ);
            PERF.marks.incrementAndGet();
        }
    }

    private static boolean baselineWanted() {
        return CaptureDemand.baseline(NeroMapsConfig.serverCapture(), NeroMapsConfig.timelapse(),
                NeroMapsConfig.timelapseCapture());
    }

    private static it.unimi.dsi.fastutil.longs.LongOpenHashSet baselineSeen(String dim) {
        it.unimi.dsi.fastutil.longs.LongOpenHashSet seen =
                BASELINE.computeIfAbsent(dim, k -> new it.unimi.dsi.fastutil.longs.LongOpenHashSet());
        if (seen.size() >= DirtyMarks.MAX) {
            seen.clear(); // bounded: a forgotten chunk is captured once more, and an unchanged one writes nothing
        }
        return seen;
    }

    // --- demand -----------------------------------------------------------------------------------------------

    /** Something asked for server tiles (a link request, a shared-area request): capture runs for a while. */
    public static void noteDemand() {
        demandUntil = System.nanoTime() + NeroMapsConfig.captureDemandMinutes() * 60_000_000_000L;
    }

    /** Loaded wall maps and map tables (maintained by their block entities through the placed-block index). */
    public static void setWallMaps(int count) {
        wallMaps = Math.max(0, count);
    }

    /** A recent tile request or a loaded wall map (the reasons other than time-lapse). */
    public static boolean demanded() {
        return wallMaps > 0 || System.nanoTime() - demandUntil < 0;
    }

    /** Why capture ran or rested on the last tick. */
    public static CaptureDemand.Reason reason() {
        return reason;
    }

    /** True when capture is wanted but the server runs below {@code captureMinTps} (last tick). */
    public static boolean paused() {
        return paused;
    }

    // --- tick -------------------------------------------------------------------------------------------------

    public static void tick(MinecraftServer s) {
        if (s != server) {
            stop();
            server = s;
        }
        ticks++;
        Object[] rc;
        while ((rc = RECAPTURE.poll()) != null) {
            marks((String) rc[0]).mark(DirtyMarks.x((Long) rc[1]), DirtyMarks.z((Long) rc[1]));
        }
        PERF.ticks.incrementAndGet();
        CaptureDemand.Reason why = CaptureDemand.reason(NeroMapsConfig.serverCapture(), NeroMapsConfig.timelapse(),
                NeroMapsConfig.timelapseCapture(), s.getPlayerList().getPlayers().size(), wallMaps,
                System.nanoTime() - demandUntil < 0);
        reason = why;
        if (!why.capturing()) {
            paused = false;
            PERF.idle = true;
            PERF.idleTicks.incrementAndGet();
            return;
        }
        PERF.idle = false;
        ensureWorker(s);
        //? if >=1.20.3 {
        double mspt = s.getAverageTickTimeNanos() / 1_000_000.0;
        //?} else {
        /*double mspt = s.getAverageTickTime();
        *///?}
        lastMspt = mspt;
        long budget = CaptureBudget.nanos(NeroMapsConfig.captureBudgetMicros(), mspt, NeroMapsConfig.captureMinTps());
        paused = budget <= 0;
        if (ticks % 200 == 0) {
            for (DirtyMarks m : MARKS.values()) {
                m.retryParked(4096);
            }
        }
        long t0 = System.nanoTime();
        List<ServerLevel> levels = new ArrayList<>();
        s.getAllLevels().forEach(levels::add);
        int n = levels.size();
        boolean tried = false;
        boolean waiting = false;
        for (int i = 0; i < n && budget > 0; i++) {
            ServerLevel level = levels.get((rotate + i) % n);
            String dim = dimension(level);
            DirtyMarks m = MARKS.get(dim);
            if (m == null || m.size() == 0) {
                continue;
            }
            long spent = System.nanoTime() - t0;
            CaptureLoop.Stats st = CaptureLoop.run(m, new LevelChunkAccess(level), snap -> submit(dim, snap),
                    budget - spent, System::nanoTime, estimateNanos);
            PERF.snapshots.addAndGet(st.snapshots);
            PERF.misses.addAndGet(st.misses);
            PERF.refused.addAndGet(st.refused);
            tried |= st.snapshots + st.misses + st.refused > 0;
            waiting |= m.size() > 0;
            if (st.snapshots > 0) {
                estimateNanos = CaptureLoop.nextEstimate(estimateNanos, st.snapshots, st.worstSnapshotNanos, false);
            }
            if (st.refused > 0) {
                break;
            }
        }
        estimateNanos = CaptureLoop.nextEstimate(estimateNanos, 0, 0, waiting && !tried);
        rotate++;
        long dt = System.nanoTime() - t0;
        PERF.tickNanos.addAndGet(dt);
        if (dt > PERF.worstTickNanos) {
            PERF.worstTickNanos = dt;
        }
        ArrayBlockingQueue<Runnable> q = queue;
        PERF.queueDepth = q == null ? 0 : q.size();
    }

    // --- worker -----------------------------------------------------------------------------------------------

    private static synchronized void ensureWorker(MinecraftServer s) {
        if (worker != null) {
            return;
        }
        Path root = s.getWorldPath(LevelResource.ROOT).resolve(DIR);
        TileDiskCache d = new TileDiskCache(root, NeroMapsConfig.serverTileDiskMb() * 1048576L);
        disk = d;
        d.onDelete(LinkTiles.LIVE::fileDeleted);
        ArrayBlockingQueue<Runnable> q = new ArrayBlockingQueue<>(QUEUE);
        queue = q;
        ThreadPoolExecutor w = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, q, r -> {
            Thread t = new Thread(r, "NeroMaps capture");
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        }, new ThreadPoolExecutor.AbortPolicy());
        worker = w;
        TileHistory h = new TileHistory(s.getWorldPath(LevelResource.ROOT).resolve(HISTORY_DIR), HISTORY_SETTINGS);
        history = h;
        w.execute(() -> {
            d.scan();
            PERF.diskBytes = d.totalBytes();
            h.load();
            historySaved = System.nanoTime();
        });
    }

    /** The time-lapse settings, read from config at each use. */
    private static final TileHistory.Settings HISTORY_SETTINGS = new TileHistory.Settings() {
        @Override
        public boolean enabled() {
            return NeroMapsConfig.timelapse();
        }

        @Override
        public int intervalDays() {
            return NeroMapsConfig.timelapseIntervalDays();
        }

        @Override
        public long maxBytes() {
            return NeroMapsConfig.timelapseMaxMegabytes() * 1048576L;
        }

        @Override
        public int today() {
            return HistoryRules.epochDay(System.currentTimeMillis());
        }
    };

    /**
     * Runs {@code job} on the worker with the time-lapse history and the dimension's live store; false when the queue
     * is full or capture is not running.
     */
    static boolean onHistory(String dim, java.util.function.BiConsumer<TileHistory, ServerTileStore> job) {
        ThreadPoolExecutor w = worker;
        TileHistory h = history;
        if (w == null || h == null) {
            return false;
        }
        try {
            w.execute(() -> job.accept(h, store(dim)));
            return true;
        } catch (RejectedExecutionException e) {
            return false;
        }
    }

    /** The running time-lapse history (its counts are readable from any thread), or null when capture never ran. */
    public static @Nullable TileHistory history() {
        return history;
    }

    /** Deletes every time-lapse snapshot of the running world on the worker; false when it could not be queued. */
    public static boolean clearHistory(MinecraftServer s) {
        ensureRunning(s);
        ThreadPoolExecutor w = worker;
        TileHistory h = history;
        if (w == null || h == null) {
            return false;
        }
        try {
            w.execute(h::clear);
            return true;
        } catch (RejectedExecutionException e) {
            return false;
        }
    }

    private static boolean submit(String dim, ChunkAccess.Snapshot snap) {
        ThreadPoolExecutor w = worker;
        if (w == null) {
            return false;
        }
        try {
            w.execute(() -> scan(dim, snap));
            return true;
        } catch (RejectedExecutionException e) {
            return false;
        }
    }

    /** Runs {@code job} on the worker with the dimension's store; false when the queue is full or not running. */
    static boolean onWorker(String dim, Consumer<ServerTileStore> job) {
        ThreadPoolExecutor w = worker;
        if (w == null) {
            return false;
        }
        try {
            w.execute(() -> job.accept(store(dim)));
            return true;
        } catch (RejectedExecutionException e) {
            return false;
        }
    }

    /** Starts the worker if needed (tile requests may arrive before capture ever ran). */
    public static void ensureRunning(MinecraftServer s) {
        if (server != s) {
            return;
        }
        ensureWorker(s);
    }

    private static ServerTileStore store(String dim) {
        ServerTileStore st = STORES.get(dim);
        if (st == null) {
            TileDiskCache d = disk;
            int c = dim.indexOf(':');
            String ns = c < 0 ? "minecraft" : dim.substring(0, c);
            String path = c < 0 ? dim : dim.substring(c + 1);
            Path dir = d.root().resolve(TileDiskCache.safe(ns)).resolve(TileDiskCache.safe(path.replace('/', '_')));
            st = new ServerTileStore(d, dir, NeroMapsConfig.serverTileCacheMb() * 1048576L, PERF,
                    key -> RECAPTURE.add(new Object[] {dim, key}));
            st.setListener(LinkTiles.LIVE.listener(dim, dir));
            TileHistory h = history;
            if (h != null) {
                st.setHistory(h.sink(dim));
            }
            STORES.put(dim, st);
        }
        return st;
    }

    private static final ThreadLocal<ChunkColumns> COLUMNS = ThreadLocal.withInitial(ChunkColumns::new);

    private static void scan(String dim, ChunkAccess.Snapshot snap) {
        try {
            long t0 = System.nanoTime();
            ChunkColumns cols = COLUMNS.get();
            if (snap.roofed()) {
                ColumnScanner.scanRoofed(snap, snap.roofTop(), cols);
            } else {
                ColumnScanner.scanSurface(snap, cols);
            }
            String[] blocks = new String[256];
            String[] biomes = new String[256];
            for (int i = 0; i < 256; i++) {
                blocks[i] = snap.blockId(cols.block[i]);
                biomes[i] = snap.biomeId(cols.biome[i]);
            }
            ServerTileStore st = store(dim);
            st.apply(snap.chunkX(), snap.chunkZ(), cols, blocks, biomes);
            PERF.scans.incrementAndGet();
            PERF.scanNanos.addAndGet(System.nanoTime() - t0);
            ArrayBlockingQueue<Runnable> q = queue;
            if (st.pendingWrites() >= 8 || q == null || q.isEmpty()) {
                st.flush();
                TileDiskCache d = disk;
                PERF.diskBytes = d == null ? 0 : d.totalBytes();
                TileHistory h = history;
                if (h != null && System.nanoTime() - historySaved > HISTORY_INDEX_NANOS) {
                    historySaved = System.nanoTime();
                    h.saveIndex();
                }
            }
        } catch (RuntimeException e) {
            PERF.writeErrors.incrementAndGet();
            NeroMapsCommon.LOGGER.debug("[NeroMaps] capture scan failed ({})", e.getClass().getName());
        }
    }

    /** Flushes and stops the worker (server stopping). Waits briefly so pending tiles reach disk. */
    public static synchronized void stop() {
        ThreadPoolExecutor w = worker;
        worker = null;
        queue = null;
        TileHistory h = history;
        history = null;
        if (w != null) {
            try {
                w.execute(() -> {
                    STORES.values().forEach(ServerTileStore::flush);
                    if (h != null) {
                        h.saveIndex();
                    }
                });
            } catch (RejectedExecutionException e) {
                // queue full: the tiles in flight are recaptured next time
            }
            w.shutdown();
            try {
                w.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        STORES.clear();
        MARKS.clear();
        BASELINE.clear();
        reason = CaptureDemand.Reason.NO_DEMAND;
        paused = false;
        RECAPTURE.clear();
        disk = null;
        server = null;
        demandUntil = 0;
        wallMaps = 0;
        lastMspt = 0;
    }

    public static void resetCounters() {
        PERF.reset();
    }

    public static int dirtyCount() {
        int n = 0;
        for (DirtyMarks m : MARKS.values()) {
            n += m.size();
        }
        return n;
    }

    public static List<String> perfLines() {
        List<String> l = new ArrayList<>(PERF.lines());
        l.add(String.format("dirty chunks %d, server tick %.1f ms (tps %.1f), demand %s", dirtyCount(), lastMspt,
                1000.0 / Math.max(50.0, lastMspt), reason.key()));
        TileHistory h = history;
        if (h != null) {
            int[] c = h.counters();
            l.add(String.format("time-lapse %d snapshots, %.1f MB, written %d, corrupt %d, evicted %d, errors %d",
                    h.snapshotCount(), h.bytes() / 1048576.0, c[0], c[1], c[2], c[3]));
        }
        return l;
    }
}

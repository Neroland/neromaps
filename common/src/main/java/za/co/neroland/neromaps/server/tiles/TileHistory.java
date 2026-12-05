package za.co.neroland.neromaps.server.tiles;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.CRC32;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.cache.TileDiskCache;
import za.co.neroland.neromaps.tile.Tile;
import za.co.neroland.neromaps.tile.TileCodec;
import za.co.neroland.neromaps.tile.TileCorruptException;
import za.co.neroland.neromaps.tile.TileKey;
import za.co.neroland.neromaps.tile.TileLod;

/**
 * Time-lapse: dated snapshots of one world's captured LOD-0 terrain tiles, on disk under
 * {@code <root>/<dimension ns>/<dimension path>/<epoch day>/<tx>.<tz>.nmt} in the tile codec format. When the capture
 * path replaces a stored tile with different content and the tile's newest snapshot is at least
 * {@code timelapseIntervalDays} old (or there is none), the replaced bytes are kept, stamped with today's UTC day
 * ({@link HistoryRules}), unless they were themselves written today ({@link #written}, memory only). History is world data only: terrain, a date, no owner, nothing about any player.
 *
 * <p>An index ({@code index.nmi}, checksummed) lists every snapshot with its size. It is trusted only while it is on
 * disk: the first change after loading deletes it, and {@link #saveIndex} writes it again (periodically and when the
 * server stops), so a crash leaves no index and the next start rebuilds it from a directory scan. A snapshot file that
 * does not decode is deleted and forgotten when it is read; nothing is logged per file. The disk cap
 * ({@code timelapseMaxMegabytes}) drops the oldest days first, across dimensions.
 *
 * <p>Owned by the capture worker thread: every method but the statistics runs there. Plain Java (no game classes), so
 * the whole store is tested on the JVM.
 */
public final class TileHistory {

    /** What the history reads from config (and the clock), asked at each use. */
    public interface Settings {
        boolean enabled();

        int intervalDays();

        long maxBytes();

        /** Today, as a UTC epoch day. */
        int today();
    }

    /** One snapshot read back: its day, its encoded bytes and the decoded tile. */
    public record Snapshot(int day, byte[] bytes, Tile tile) { }

    public static final String EXT = TileDiskCache.EXT;
    public static final String INDEX = "index.nmi";
    private static final int MAGIC = 0x4E4D4849; // "NMHI"
    private static final int VERSION = 1;

    private final Path root;
    private final Settings settings;
    /** dimension key ("ns/path") -> LOD-0 tile key -> day -> bytes. */
    private final Map<String, Map<Long, TreeMap<Integer, Long>>> index = new HashMap<>();
    /** dimension key -> day -> snapshots on that day. */
    private final Map<String, TreeMap<Integer, Integer>> days = new HashMap<>();
    private boolean loaded;
    private boolean indexOnDisk;
    private boolean rebuilt;
    private long total;
    private int count;
    private volatile long statBytes;
    private volatile int statCount;
    private volatile int statWritten;
    private volatile int statCorrupt;
    private volatile int statEvicted;
    private volatile int statErrors;
    private volatile int statDays;
    /** LOD-0 tiles of each dimension key whose live file was written today (memory only; cleared when the day turns). */
    private final Map<String, java.util.Set<Long>> writtenToday = new HashMap<>();
    private int writtenDay = HistoryRules.NONE;

    public TileHistory(Path root, Settings settings) {
        this.root = root;
        this.settings = settings;
    }

    public Path root() {
        return root;
    }

    /** The directory key of a dimension id ({@code ns/path}, each segment kept to safe characters). */
    public static String dimensionKey(String dimension) {
        int c = dimension.indexOf(':');
        String ns = c < 0 ? "minecraft" : dimension.substring(0, c);
        String path = c < 0 ? dimension : dimension.substring(c + 1);
        return TileDiskCache.safe(ns) + "/" + TileDiskCache.safe(path.replace('/', '_'));
    }

    private Path dir(String key) {
        int s = key.indexOf('/');
        return root.resolve(key.substring(0, s)).resolve(key.substring(s + 1));
    }

    Path file(String key, int day, int tx, int tz) {
        return dir(key).resolve(Integer.toString(day)).resolve(tx + "." + tz + EXT);
    }

    // --- index -------------------------------------------------------------------------------------------------

    /** Loads the index, or rebuilds it from the files when it is missing or damaged. Idempotent. */
    public void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        if (readIndex()) {
            indexOnDisk = true;
            rebuilt = false;
        } else {
            clearMemory();
            scan();
            rebuilt = true;
        }
        publish();
    }

    /** True when the last {@link #load} rebuilt the index from a directory scan (tests). */
    public boolean rebuilt() {
        return rebuilt;
    }

    private boolean readIndex() {
        Path f = root.resolve(INDEX);
        if (!Files.isRegularFile(f)) {
            return false;
        }
        try {
            byte[] all = Files.readAllBytes(f);
            if (all.length < 20) {
                return false;
            }
            CRC32 crc = new CRC32();
            crc.update(all, 0, all.length - 8);
            if (crc.getValue() != ByteBuffer.wrap(all, all.length - 8, 8).getLong()) {
                return false;
            }
            try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(all, 0, all.length - 8))) {
                if (in.readInt() != MAGIC || in.readInt() != VERSION) {
                    return false;
                }
                int n = in.readInt();
                if (n < 0) {
                    return false;
                }
                for (int i = 0; i < n; i++) {
                    String key = in.readUTF();
                    int tx = in.readInt();
                    int tz = in.readInt();
                    int day = in.readInt();
                    long size = in.readInt() & 0xFFFFFFFFL;
                    if (key.indexOf('/') <= 0 || day < 0 || size <= 0) {
                        clearMemory();
                        return false;
                    }
                    put(key, tx, tz, day, size);
                }
                return true;
            }
        } catch (IOException | RuntimeException e) {
            clearMemory();
            return false;
        }
    }

    private void scan() {
        if (!Files.isDirectory(root)) {
            return;
        }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(root, 4)) {
            s.forEach(p -> {
                if (Files.isRegularFile(p)) {
                    files.add(p);
                }
            });
        } catch (IOException | RuntimeException e) {
            // an unreadable history is an empty history
        }
        for (Path p : files) {
            Path rel = root.relativize(p);
            String name = p.getFileName().toString();
            if (name.endsWith(".tmp")) {
                deleteQuietly(p); // an interrupted write
                continue;
            }
            if (rel.getNameCount() != 4 || !name.endsWith(EXT)) {
                continue; // the index itself, or a foreign file
            }
            try {
                String base = name.substring(0, name.length() - EXT.length());
                int dot = base.indexOf('.');
                int tx = Integer.parseInt(base.substring(0, dot));
                int tz = Integer.parseInt(base.substring(dot + 1));
                int day = Integer.parseInt(rel.getName(2).toString());
                String key = rel.getName(0) + "/" + rel.getName(1);
                long size = Files.size(p);
                if (day < 0 || size <= 0 || !key.equals(TileDiskCache.safe(rel.getName(0).toString()) + "/"
                        + TileDiskCache.safe(rel.getName(1).toString()))) {
                    deleteQuietly(p);
                    continue;
                }
                put(key, tx, tz, day, size);
            } catch (IOException | RuntimeException e) {
                // a foreign name: left alone
            }
        }
    }

    /** Writes the index if it is not already on disk (worker; periodically and on server stop). */
    public void saveIndex() {
        if (!loaded || indexOnDisk) {
            return;
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(64 + count * 24);
            try (DataOutputStream out = new DataOutputStream(bytes)) {
                out.writeInt(MAGIC);
                out.writeInt(VERSION);
                out.writeInt(count);
                for (Map.Entry<String, Map<Long, TreeMap<Integer, Long>>> d : index.entrySet()) {
                    for (Map.Entry<Long, TreeMap<Integer, Long>> t : d.getValue().entrySet()) {
                        for (Map.Entry<Integer, Long> s : t.getValue().entrySet()) {
                            out.writeUTF(d.getKey());
                            out.writeInt(TileKey.tx(t.getKey()));
                            out.writeInt(TileKey.tz(t.getKey()));
                            out.writeInt(s.getKey());
                            out.writeInt((int) Math.min(0xFFFFFFFFL, s.getValue()));
                        }
                    }
                }
            }
            byte[] body = bytes.toByteArray();
            CRC32 crc = new CRC32();
            crc.update(body, 0, body.length);
            ByteBuffer all = ByteBuffer.allocate(body.length + 8);
            all.put(body).putLong(crc.getValue());
            write(root.resolve(INDEX), all.array());
            indexOnDisk = true;
        } catch (IOException | RuntimeException e) {
            statErrors++;
        }
    }

    /** Before the first change after a load or save: the index on disk would no longer be true, so it goes. */
    private void touch() {
        if (indexOnDisk) {
            deleteQuietly(root.resolve(INDEX));
            indexOnDisk = false;
        }
    }

    private void put(String key, int tx, int tz, int day, long size) {
        TreeMap<Integer, Long> t = index.computeIfAbsent(key, k -> new HashMap<>())
                .computeIfAbsent(TileKey.tile(0, tx, tz), k -> new TreeMap<>());
        Long old = t.put(day, size);
        if (old != null) {
            total -= old;
        } else {
            count++;
            days.computeIfAbsent(key, k -> new TreeMap<>()).merge(day, 1, Integer::sum);
        }
        total += size;
    }

    private void remove(String key, long tileKey, int day) {
        Map<Long, TreeMap<Integer, Long>> d = index.get(key);
        if (d == null) {
            return;
        }
        TreeMap<Integer, Long> t = d.get(tileKey);
        if (t == null) {
            return;
        }
        Long size = t.remove(day);
        if (size == null) {
            return;
        }
        total -= size;
        count--;
        if (t.isEmpty()) {
            d.remove(tileKey);
        }
        TreeMap<Integer, Integer> perDay = days.get(key);
        if (perDay != null) {
            Integer n = perDay.get(day);
            if (n == null || n <= 1) {
                perDay.remove(day);
            } else {
                perDay.put(day, n - 1);
            }
        }
    }

    private void clearMemory() {
        index.clear();
        days.clear();
        total = 0;
        count = 0;
    }

    private void publish() {
        statBytes = total;
        statCount = count;
        java.util.Set<Integer> all = new java.util.HashSet<>();
        for (TreeMap<Integer, Integer> d : days.values()) {
            all.addAll(d.keySet());
        }
        statDays = all.size();
    }

    // --- capture -----------------------------------------------------------------------------------------------

    /** The newest snapshot day of a tile, or {@link HistoryRules#NONE}. */
    public int newest(String dimension, int tx, int tz) {
        load();
        Map<Long, TreeMap<Integer, Long>> d = index.get(dimensionKey(dimension));
        TreeMap<Integer, Long> t = d == null ? null : d.get(TileKey.tile(0, tx, tz));
        return t == null || t.isEmpty() ? HistoryRules.NONE : t.lastKey();
    }

    /** True when a change to this tile today could keep a snapshot (so the store reads the old file only then). */
    public boolean wants(String dimension, int tx, int tz) {
        if (!settings.enabled()) {
            return false;
        }
        return HistoryRules.due(newest(dimension, tx, tz), settings.today(), settings.intervalDays());
    }

    /**
     * The capture path is about to replace a LOD-0 tile's stored bytes {@code previous} (null when it had none) with
     * {@code next}: keeps {@code previous} as today's snapshot when {@link HistoryRules#keep} says so.
     */
    public void captured(String dimension, int tx, int tz, byte @Nullable [] previous, byte[] next) {
        if (!settings.enabled()) {
            return;
        }
        int today = settings.today();
        if (previous == null || !HistoryRules.keep(previous, next, newest(dimension, tx, tz), today,
                settings.intervalDays(), writtenToday(dimension, tx, tz, today))) {
            return;
        }
        String key = dimensionKey(dimension);
        try {
            touch();
            write(file(key, today, tx, tz), previous);
            put(key, tx, tz, today, previous.length);
            statWritten++;
            evict();
        } catch (IOException | RuntimeException e) {
            statErrors++;
        }
        publish();
    }

    /**
     * The capture path wrote LOD-0 tile {@code (tx, tz)} (after {@link #captured}, whether or not anything was kept).
     * Remembered for today only, in memory: a later change today then keeps nothing, because the stored look is
     * already today's and not an earlier day's (the first capture of a tile and a tile filling in as players explore
     * never become a snapshot of "today").
     */
    public void written(String dimension, int tx, int tz) {
        int today = settings.today();
        rollDay(today);
        writtenToday.computeIfAbsent(dimensionKey(dimension), k -> new java.util.HashSet<>())
                .add(TileKey.tile(0, tx, tz));
    }

    private boolean writtenToday(String dimension, int tx, int tz, int today) {
        rollDay(today);
        java.util.Set<Long> w = writtenToday.get(dimensionKey(dimension));
        return w != null && w.contains(TileKey.tile(0, tx, tz));
    }

    private void rollDay(int today) {
        if (today != writtenDay) {
            writtenDay = today;
            writtenToday.clear();
        }
    }

    /** A sink for one dimension's {@link ServerTileStore}. */
    public ServerTileStore.HistorySink sink(String dimension) {
        return new ServerTileStore.HistorySink() {
            @Override
            public boolean wants(int tx, int tz) {
                return TileHistory.this.wants(dimension, tx, tz);
            }

            @Override
            public void captured(int tx, int tz, byte @Nullable [] previous, byte[] next) {
                TileHistory.this.captured(dimension, tx, tz, previous, next);
            }

            @Override
            public void written(int tx, int tz) {
                TileHistory.this.written(dimension, tx, tz);
            }
        };
    }

    /** Drops the oldest days first, across dimensions, down to 90 % of the cap once over it. */
    void evict() {
        long cap = Math.max(1, settings.maxBytes());
        if (total <= cap) {
            return;
        }
        long target = cap - cap / 10;
        record E(int day, String key, long tile) { }
        List<E> all = new ArrayList<>(count);
        for (Map.Entry<String, Map<Long, TreeMap<Integer, Long>>> d : index.entrySet()) {
            for (Map.Entry<Long, TreeMap<Integer, Long>> t : d.getValue().entrySet()) {
                for (Integer day : t.getValue().keySet()) {
                    all.add(new E(day, d.getKey(), t.getKey()));
                }
            }
        }
        all.sort(Comparator.comparingInt(E::day).thenComparing(E::key).thenComparingLong(E::tile));
        touch();
        for (E e : all) {
            if (total <= target) {
                break;
            }
            Path f = file(e.key(), e.day(), TileKey.tx(e.tile()), TileKey.tz(e.tile()));
            deleteQuietly(f);
            deleteEmptyDir(f.getParent());
            remove(e.key(), e.tile(), e.day());
            statEvicted++;
        }
        publish();
    }

    // --- reads -------------------------------------------------------------------------------------------------

    /**
     * The snapshot showing LOD-0 tile {@code (tx, tz)} as it looked on {@code day}: the oldest one stamped on or after
     * it, or null when there is none that late (the live tile answers). A snapshot that cannot be read or decoded is
     * deleted and forgotten, and the next one is tried.
     */
    public @Nullable Snapshot asOf(String dimension, int tx, int tz, int day) {
        load();
        String key = dimensionKey(dimension);
        long tileKey = TileKey.tile(0, tx, tz);
        while (true) {
            Map<Long, TreeMap<Integer, Long>> d = index.get(key);
            TreeMap<Integer, Long> t = d == null ? null : d.get(tileKey);
            if (t == null) {
                return null;
            }
            Integer found = t.ceilingKey(day);
            if (found == null) {
                return null;
            }
            Path f = file(key, found, tx, tz);
            try {
                byte[] b = Files.readAllBytes(f);
                return new Snapshot(found, b, TileCodec.decode(b));
            } catch (NoSuchFileException e) {
                touch();
                remove(key, tileKey, found);
            } catch (IOException | TileCorruptException e) {
                touch();
                deleteQuietly(f);
                remove(key, tileKey, found);
                statCorrupt++;
            }
            publish();
        }
    }

    /** The days with at least one snapshot of {@code dimension}, ascending, at most the newest {@code max}. */
    public int[] days(String dimension, int max) {
        load();
        TreeMap<Integer, Integer> d = days.get(dimensionKey(dimension));
        if (d == null || d.isEmpty()) {
            return new int[0];
        }
        int[] all = new int[d.size()];
        int i = 0;
        for (Integer day : d.keySet()) {
            all[i++] = day;
        }
        return HistoryRules.newest(all, max);
    }

    /**
     * A tile at {@code lod} as it looked on {@code day}, encoded with its content etag: at LOD 0 the snapshot (or the
     * live tile), above that rebuilt from the LOD-0 tiles as of that day exactly like the live pyramid. Null when
     * nothing was ever captured there. The caller masks it to the viewer's fog of war.
     */
    public static ServerTileStore.@Nullable Encoded asOf(TileHistory h, ServerTileStore live, String dimension, int lod,
            int tx, int tz, int day) throws TileCorruptException {
        if (lod == 0) {
            Snapshot s = h.asOf(dimension, tx, tz, day);
            if (s != null) {
                return new ServerTileStore.Encoded(s.bytes(), TileCodec.contentHash(s.bytes()));
            }
            return live.encoded(0, tx, tz);
        }
        Tile t = build(h, live, dimension, lod, tx, tz, day);
        if (t == null) {
            return null;
        }
        byte[] bytes = TileCodec.encode(t);
        return new ServerTileStore.Encoded(bytes, TileCodec.contentHash(bytes));
    }

    private static @Nullable Tile build(TileHistory h, ServerTileStore live, String dimension, int lod, int tx, int tz,
            int day) {
        if (lod == 0) {
            Snapshot s = h.asOf(dimension, tx, tz, day);
            return s != null ? s.tile() : live.tile(0, tx, tz);
        }
        Tile nw = build(h, live, dimension, lod - 1, tx * 2, tz * 2, day);
        Tile ne = build(h, live, dimension, lod - 1, tx * 2 + 1, tz * 2, day);
        Tile sw = build(h, live, dimension, lod - 1, tx * 2, tz * 2 + 1, day);
        Tile se = build(h, live, dimension, lod - 1, tx * 2 + 1, tz * 2 + 1, day);
        if (nw == null && ne == null && sw == null && se == null) {
            return null;
        }
        return TileLod.downsample(nw, ne, sw, se, lod);
    }

    // --- admin -------------------------------------------------------------------------------------------------

    /** Deletes every snapshot of this world ({@code /neromaps timelapse clear}). */
    public void clear() {
        loaded = true;
        if (Files.isDirectory(root)) {
            try (Stream<Path> s = Files.walk(root)) {
                List<Path> all = new ArrayList<>();
                s.forEach(all::add);
                all.sort(Comparator.reverseOrder());
                for (Path p : all) {
                    deleteQuietly(p);
                }
            } catch (IOException | RuntimeException e) {
                statErrors++;
            }
        }
        clearMemory();
        indexOnDisk = false;
        publish();
    }

    /** Snapshots held (any thread; as last published by the worker). */
    public int snapshotCount() {
        return statCount;
    }

    /** Distinct days with at least one snapshot, all dimensions together (any thread). */
    public int dayCount() {
        return statDays;
    }

    /** Bytes held (any thread). */
    public long bytes() {
        return statBytes;
    }

    /** Counters for {@code /neromaps perf}: written, corrupt, evicted, errors. Numbers only. */
    public int[] counters() {
        return new int[] {statWritten, statCorrupt, statEvicted, statErrors};
    }

    // --- files -------------------------------------------------------------------------------------------------

    /** Writes atomically (temp file, then move), the same way the tile caches do. */
    private static void write(Path file, byte[] data) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(tmp, data);
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteQuietly(Path p) {
        try {
            Files.deleteIfExists(p);
        } catch (DirectoryNotEmptyException e) {
            // a day directory still in use
        } catch (IOException e) {
            // best effort
        }
    }

    private static void deleteEmptyDir(@Nullable Path dir) {
        if (dir == null) {
            return;
        }
        try (Stream<Path> s = Files.list(dir)) {
            Iterator<Path> it = s.iterator();
            if (it.hasNext()) {
                return;
            }
        } catch (IOException e) {
            return;
        }
        deleteQuietly(dir);
    }
}

package za.co.neroland.neromaps.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.InkSheet;

/**
 * The client's map ink: the player's own sheets and the sheets shared with them, as the server last sent them, plus
 * the ink tool the world map has selected. Memory only, never written to disk, cleared on disconnect. The sheets are
 * the server's copies; every edit goes to the server and comes back as a whole sheet. No game classes, so it runs in
 * the plain-JVM tests. Client thread only.
 */
public final class ClientInk {

    /** The world map's ink tools. */
    public enum Tool {
        NONE, PEN, ZONE, NOTE, ERASER
    }

    /** A sheet someone shares with this player: the opaque key the server knows it by and the sharer's label. */
    public record Shared(String key, String sharerName, InkSheet sheet) {
    }

    /** Minimap segments kept at most (strokes and zone outlines of the visible sheets of one dimension). */
    public static final int MAX_SEGMENTS = 768;

    private final LinkedHashMap<Integer, InkSheet> own = new LinkedHashMap<>();
    private final LinkedHashMap<String, Shared> shared = new LinkedHashMap<>();
    /** Shared sheets this player hid on their own screen (a local view choice; the sharer's sheet is untouched). */
    private final Set<String> hiddenShared = new HashSet<>();
    private int version;
    private boolean createPending;

    /** The selected tool, colour (RGB), stroke width and own sheet ({@code 0} = none). */
    public Tool tool = Tool.NONE;
    /** First swatch of {@code ClientWaypoints.PALETTE} (written out so this class loads without game classes). */
    public int colour = 0xE69F00;
    public int width = 2;
    public int selected;

    // --- reads -----------------------------------------------------------------------------------------------------

    /** Bumped on every change. */
    public int version() {
        return version;
    }

    public List<InkSheet> ownSheets() {
        return List.copyOf(own.values());
    }

    public List<Shared> sharedSheets() {
        return List.copyOf(shared.values());
    }

    public @Nullable InkSheet sheet(int id) {
        return own.get(id);
    }

    /** The selected own sheet, or null (none selected or it is gone). */
    public @Nullable InkSheet selectedSheet() {
        return selected == 0 ? null : own.get(selected);
    }

    public boolean sharedHidden(String key) {
        return hiddenShared.contains(key);
    }

    public void toggleSharedHidden(String key) {
        if (!hiddenShared.remove(key)) {
            hiddenShared.add(key);
        }
        version++;
    }

    public boolean isEmpty() {
        return own.isEmpty() && shared.isEmpty();
    }

    // --- edit pacing ------------------------------------------------------------------------------------------------

    /**
     * Least time between two removals sent while the eraser is dragged, milliseconds: just over the server's edit
     * refill (one every 250 ms), so a steady drag is never refused.
     */
    public static final long EDIT_SPACING_MS = 260L;
    /** How long a removal waits for its sheet to come back before the next may go anyway, milliseconds. */
    public static final long EDIT_WAIT_MS = 1000L;

    private long lastEditAt = Long.MIN_VALUE;
    private int lastEditVersion = -1;

    /**
     * Whether another removal may be sent at {@code now} (ms): one at a time, each after the server answered the last
     * (the sheet came back, so indexes are fresh) or {@link #EDIT_WAIT_MS} passed, and never closer than
     * {@link #EDIT_SPACING_MS}.
     */
    public boolean mayEdit(long now) {
        if (lastEditAt == Long.MIN_VALUE) {
            return true;
        }
        long since = now - lastEditAt;
        if (since < EDIT_SPACING_MS && since >= 0) {
            return false;
        }
        return version != lastEditVersion || since >= EDIT_WAIT_MS || since < 0;
    }

    /** A removal was sent at {@code now} (ms). */
    public void edited(long now) {
        lastEditAt = now;
        lastEditVersion = version;
    }

    /**
     * The index of the last item of {@code sheet} (the one Undo removes), or -1 when it has none.
     */
    public static int lastIndex(@Nullable InkSheet sheet) {
        return sheet == null ? -1 : sheet.items().size() - 1;
    }

    // --- sink ------------------------------------------------------------------------------------------------------

    /** Forgets everything (disconnect). */
    public void clear() {
        own.clear();
        shared.clear();
        hiddenShared.clear();
        tool = Tool.NONE;
        selected = 0;
        createPending = false;
        lastEditAt = Long.MIN_VALUE;
        version++;
    }

    /** The player asked the server for a new sheet: the next new id in an index becomes the selected sheet. */
    public void expectCreate() {
        createPending = true;
    }

    /** Which sheets exist now: anything not listed is dropped. */
    public void index(Payloads.InkIndex p) {
        Set<Integer> ids = new HashSet<>(p.own());
        Integer fresh = null;
        for (Integer id : p.own()) {
            if (!own.containsKey(id)) {
                fresh = id;
            }
        }
        own.keySet().retainAll(ids);
        Set<String> keys = new HashSet<>(p.shared());
        shared.keySet().retainAll(keys);
        hiddenShared.retainAll(keys);
        if (createPending && fresh != null) {
            selected = fresh;
            createPending = false;
        }
        if (selected != 0 && !ids.contains(selected)) {
            selected = 0;
        }
        if (p.own().isEmpty() && p.shared().isEmpty()) {
            tool = Tool.NONE;
        }
        version++;
    }

    /** One whole sheet, own or shared. */
    public void sheet(Payloads.InkSheetData p) {
        if (p.own()) {
            own.put(p.sheet().id(), p.sheet());
        } else {
            shared.put(p.key(), new Shared(p.key(), p.sharerName(), p.sheet()));
        }
        version++;
    }

    // --- visible ink for one dimension (cached, read every frame without allocating) -------------------------------

    private final List<InkSheet> visible = new ArrayList<>();
    private final List<InkSheet> visibleView = Collections.unmodifiableList(visible);
    private int visibleVersion = -1;
    private String visibleDim = "";

    /** The sheets drawn on the map of {@code dimension}: own visible sheets first, then shared ones not hidden. */
    public List<InkSheet> visible(String dimension) {
        if (visibleVersion != version || !dimension.equals(visibleDim)) {
            visibleVersion = version;
            visibleDim = dimension;
            visible.clear();
            for (InkSheet s : own.values()) {
                if (s.visible() && s.dimension().equals(dimension)) {
                    visible.add(s);
                }
            }
            for (Shared s : shared.values()) {
                if (!hiddenShared.contains(s.key()) && s.sheet().dimension().equals(dimension)) {
                    visible.add(s.sheet());
                }
            }
        }
        return visibleView;
    }

    // --- minimap segments (block centres; rebuilt on change) ------------------------------------------------------

    public final double[] segX0 = new double[MAX_SEGMENTS];
    public final double[] segZ0 = new double[MAX_SEGMENTS];
    public final double[] segX1 = new double[MAX_SEGMENTS];
    public final double[] segZ1 = new double[MAX_SEGMENTS];
    public final int[] segColour = new int[MAX_SEGMENTS];
    public final float[] segWidth = new float[MAX_SEGMENTS];
    public int segments;
    private int segVersion = -1;
    private String segDim = "";

    /** Rebuilds the minimap segments for {@code dimension} when anything changed: strokes and zone outlines. */
    public void refreshSegments(String dimension) {
        if (segVersion == version && dimension.equals(segDim)) {
            return;
        }
        segVersion = version;
        segDim = dimension;
        int n = 0;
        for (InkSheet s : visible(dimension)) {
            for (InkItem it : s.items()) {
                if (it.kind() == InkItem.Kind.NOTE) {
                    continue;
                }
                int pts = it.pointCount();
                if (pts < 2) {
                    continue; // nothing to join (never sent by the server; guarded so a bad sheet cannot throw)
                }
                int count = it.kind() == InkItem.Kind.ZONE ? pts : pts - 1;
                int argb = 0xFF000000 | it.colour();
                float w = it.kind() == InkItem.Kind.ZONE ? 1f : it.width();
                for (int i = 0; i < count && n < MAX_SEGMENTS; i++) {
                    int j = (i + 1) % pts;
                    segX0[n] = it.x(i) + 0.5;
                    segZ0[n] = it.z(i) + 0.5;
                    segX1[n] = it.x(j) + 0.5;
                    segZ1[n] = it.z(j) + 0.5;
                    segColour[n] = argb;
                    segWidth[n] = w;
                    n++;
                }
            }
        }
        segments = n;
    }
}

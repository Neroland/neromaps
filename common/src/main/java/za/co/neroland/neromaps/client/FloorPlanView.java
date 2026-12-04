package za.co.neroland.neromaps.client;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.engine.FloorPlans;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.settings.MinimapSettings;

/**
 * The client side of floor plans: turns the height-banded areas of the visible layers into {@link FloorPlans.Room}s
 * (rebuilt only when the layer data, the dimension or the settings change) and runs the minimap's indoor mode once a
 * tick. Memory only: nothing here is stored or sent, and it reads only the layer items the server already sent this
 * player. CLIENT-ONLY.
 */
public final class FloorPlanView {

    private static final FloorPlans.Mode MODE = new FloorPlans.Mode();

    private static final List<FloorPlans.Room> MINIMAP_ROOMS = new ArrayList<>();
    private static final List<FloorPlans.Room> WORLD_ROOMS = new ArrayList<>();
    private static String minimapDim = "";
    private static int minimapState = Integer.MIN_VALUE;
    private static int minimapSettings = Integer.MIN_VALUE;
    private static String worldDim = "";
    private static int worldState = Integer.MIN_VALUE;
    private static int worldSettings = Integer.MIN_VALUE;

    /** The plan being shown (kept while indoor mode lingers or fades out), or null. */
    private static FloorPlans.@Nullable Plan shown;
    private static String modeDim = "";

    private FloorPlanView() {
    }

    /** A layer item as a room, or null when it is not a height-banded area. */
    public static FloorPlans.@Nullable Room room(Payloads.LayerItem it) {
        if (!it.hasHeight() || it.shape() < FloorPlans.RECT || it.shape() > FloorPlans.POLYGON) {
            return null;
        }
        int colour = it.border() != 0 ? it.border() : it.fill() != 0 ? it.fill() | 0xFF000000 : 0xFFF2F5F8;
        return new FloorPlans.Room(it.layer(), it.id(), it.shape(), it.coords(), it.minY(), it.maxY(), colour);
    }

    /** The banded rooms of the layers shown on the minimap ({@code world} false) or the world map, in a dimension. */
    public static List<FloorPlans.Room> rooms(String dim, boolean world) {
        ClientState st = ClientState.INSTANCE;
        MinimapSettings s = ClientMap.SETTINGS;
        List<FloorPlans.Room> out = world ? WORLD_ROOMS : MINIMAP_ROOMS;
        if (world ? dim.equals(worldDim) && st.version() == worldState && s.version == worldSettings
                : dim.equals(minimapDim) && st.version() == minimapState && s.version == minimapSettings) {
            return out;
        }
        out.clear();
        for (Payloads.LayerItem it : st.items(dim).values()) {
            Payloads.LayerInfo info = st.catalogue().get(it.layer());
            if (info == null || !(world ? s.layerOnWorld(it.layer(), info.defaultVisible())
                    : s.layerOnMinimap(it.layer(), info.defaultOnMinimap()))) {
                continue;
            }
            FloorPlans.Room r = room(it);
            if (r != null) {
                out.add(r);
            }
        }
        if (world) {
            worldDim = dim;
            worldState = st.version();
            worldSettings = s.version;
        } else {
            minimapDim = dim;
            minimapState = st.version();
            minimapSettings = s.version;
        }
        return out;
    }

    /**
     * Once a tick, before the readouts: works out whether the player stands inside a banded area of a layer shown on
     * the minimap and feeds the indoor state machine. With the setting off, nothing shows.
     */
    public static void tick(String dim, double x, double y, double z) {
        MinimapSettings s = ClientMap.SETTINGS;
        if (s.floorPlans == MinimapSettings.FloorPlanMode.OFF || !dim.equals(modeDim)) {
            MODE.reset();
            shown = null;
            modeDim = dim;
            if (s.floorPlans == MinimapSettings.FloorPlanMode.OFF) {
                return;
            }
        }
        List<FloorPlans.Room> rooms = rooms(dim, false);
        FloorPlans.Plan p = rooms.isEmpty() ? null : FloorPlans.plan(rooms, x, y, z);
        long now = System.currentTimeMillis();
        MODE.update(p != null, now);
        if (p != null) {
            shown = p;
        } else if (!MODE.indoor() && MODE.blend(now, s.animations()) <= 0f) {
            shown = null;
        }
    }

    /** The plan drawn now (null when the minimap shows the normal map). */
    public static FloorPlans.@Nullable Plan plan() {
        return shown;
    }

    /** True while indoor mode is on (the floor readout shows). */
    public static boolean indoor() {
        return MODE.indoor() && shown != null;
    }

    /** How far the minimap has faded into the floor plan, 0..1. */
    public static float blend() {
        return shown == null ? 0f : MODE.blend(System.currentTimeMillis(), ClientMap.SETTINGS.animations());
    }

    /** Forgets the minimap state (disconnect). */
    public static void reset() {
        MODE.reset();
        shown = null;
        modeDim = "";
        minimapState = Integer.MIN_VALUE;
        worldState = Integer.MIN_VALUE;
        MINIMAP_ROOMS.clear();
        WORLD_ROOMS.clear();
    }
}

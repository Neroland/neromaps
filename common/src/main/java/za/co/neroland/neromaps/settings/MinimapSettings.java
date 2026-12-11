package za.co.neroland.neromaps.settings;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

import za.co.neroland.neromaps.colour.MapStyle;

/**
 * Every client display setting of the minimap and world map, stored client-side in
 * {@code config/neromaps-client.properties}. These are preferences, not player data, and never leave the client.
 * Server policy can only take things away: the effective value of a policy-gated setting is
 * {@code setting AND policy}.
 */
public final class MinimapSettings {

    public enum Shape { SQUARE, ROUND }

    public enum Anchor { TOP_RIGHT, TOP_LEFT, BOTTOM_RIGHT, BOTTOM_LEFT, FREE }

    /**
     * The frame around the minimap: NEROLAND (the animated Neroland frame, the default), NERO (shown as "Classic", the
     * 0.x bezel), MINIMAL and NONE. Listed in the settings screen's order. Stored by name, so the order can change.
     */
    public enum Border { NEROLAND, NERO, MINIMAL, NONE }

    public static final int MIN_SIZE = 48;
    public static final int MAX_SIZE = 192;
    public static final float MIN_ZOOM = 0.25f;
    public static final float MAX_ZOOM = 8f;
    /**
     * Version of the settings file layout. 1 (no {@code settingsVersion} key) predates the time readout being on by
     * default; 2 predates the Neroland frame being the default border; see {@link #migrate}.
     */
    public static final int SETTINGS_VERSION = 3;

    public boolean enabled = true;
    public Shape shape = Shape.SQUARE;
    public Anchor anchor = Anchor.TOP_RIGHT;
    /** Free position, as fractions of the screen (0..1), clamped to the safe area. */
    public float freeX = 0.5f;
    public float freeY = 0.5f;
    /** Safe-area margin in GUI pixels. */
    public int margin = 4;
    /** Map size in GUI pixels (the frame adds a few). */
    public int size = 128;
    /** GUI pixels per block. */
    public float zoom = 1f;
    public float opacity = 1f;
    public Border border = Border.NEROLAND;
    /** Neroland frame: the soft glow outside the bezel. */
    public boolean frameGlow = true;
    /**
     * Neroland frame: react to the Lifeline, floor plans and new alerts (colour shifts, the ripple and the clamp light
     * held towards an alert). Off: the frame never changes colour with state.
     */
    public boolean frameReactions = true;
    public boolean rotate;
    public MapStyle style = MapStyle.DAY_NIGHT;
    public boolean highContrast;
    public boolean grid;
    public boolean chunkBorders;
    public boolean caveMode;
    public boolean showCoords = true;
    public boolean showFacing;
    public boolean showBiome = true;
    public boolean showDimension;
    public boolean showTime = true;
    public boolean showLight;
    /** Chunk patches uploaded per frame (default 8, cap 16). */
    public int uploadBudget = 8;
    public int textureBudgetMb = 64;
    public int cacheMb = 256;
    public int memoryTiles = 48;

    // waypoints and layers
    public boolean beams = true;
    public boolean distanceLabels = true;
    public int beamRange = 1024;
    public boolean waypointsOnMinimap = true;
    public boolean deathPointsShown = true;
    /** Mark the world spawn and the player's own respawn point (bed or respawn anchor) on both maps. */
    public boolean spawnPointsShown = true;
    /** Draw visible map ink (strokes and zone outlines) on the minimap too. */
    public boolean showInkOnMinimap = true;
    /** Draw layer lines (ducts, power lines, routes) on the minimap too; the world map always draws visible layers. */
    public boolean showLinesOnMinimap = true;
    /**
     * Map animations: moving dashes on flowing lines and the slow pulses of stalled lines and the Lifeline. Off draws
     * everything still. This is the one switch for every map animation; {@link #reduceMotion} turns them off as well
     * (see {@link #animations()}).
     */
    public boolean animateLines = true;
    /** Lifeline: the travel-range ring on the minimap and the world map, and its readout. */
    public boolean showRangeRing = true;
    /** Lifeline: the arrow or mark pointing at the nearest safe point, and its distance in the readout. */
    public boolean showSafeArrow = true;
    /** Located alerts and pings on the minimap (the world map always shows them while the server allows them). */
    public boolean showAlertsOnMinimap = true;
    /** One short sound for a new alert or ping, at most one every five seconds. */
    public boolean alertSound = true;
    /** Instrument maps: the field (heat map) shown, by id, or empty for none. One at a time. */
    public String selectedField = "";
    /** Instrument maps: how opaque the heat-map cells are, 0.1 to 1 (default 60 %). */
    public float fieldOpacity = 0.6f;
    /** Instrument maps: also draw the selected field on the minimap, around the player (default off). */
    public boolean fieldOnMinimap;
    /**
     * Floor plans: AUTO (default) turns the minimap into an indoor plan while the player stands inside a layer's
     * height-banded area; OFF never does. The world map's floor selector works either way.
     */
    public FloorPlanMode floorPlans = FloorPlanMode.AUTO;

    public enum FloorPlanMode { AUTO, OFF }
    /** Layer ids the player turned off on the world map / turned on or off on the minimap (overrides defaults). */
    public final java.util.Set<String> layersOffWorld = new java.util.TreeSet<>();
    public final java.util.Set<String> layersOnWorld = new java.util.TreeSet<>();
    public final java.util.Set<String> layersOnMinimap = new java.util.TreeSet<>();
    public final java.util.Set<String> layersOffMinimap = new java.util.TreeSet<>();

    // presets and accessibility
    /** The preset last applied (built-in or user), or empty after a manual change or an import. */
    public String preset = "explorer";
    /** Day / Night: darken towards night (off = always the day colours). */
    public boolean nightDarkening = true;
    /** No pulsing halos, no zoom easing, no sliding panels. */
    public boolean reduceMotion;
    /** A white keyline outside every marker's dark outline. */
    public boolean keyline;
    /** Label plates drawn fully opaque. */
    public boolean solidPlates;
    /** Marker palette: OKABE_ITO (default) or TOL_BRIGHT; both colour-blind safe. */
    public MarkerPalette markerPalette = MarkerPalette.OKABE_ITO;

    public enum MarkerPalette { OKABE_ITO, TOL_BRIGHT }

    /** Bumped on every change, so renderers can compare. */
    public int version;

    /** True when map animations run: {@link #animateLines} on and {@link #reduceMotion} off. */
    public boolean animations() {
        return animateLines && !reduceMotion;
    }

    public MapStyle effectiveStyle() {
        return highContrast ? MapStyle.HIGH_CONTRAST : style;
    }

    public void changed() {
        version++;
        clamp();
    }

    public void clamp() {
        size = Math.max(MIN_SIZE, Math.min(MAX_SIZE, size));
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom));
        opacity = Math.max(0.2f, Math.min(1f, opacity));
        freeX = Math.max(0f, Math.min(1f, freeX));
        freeY = Math.max(0f, Math.min(1f, freeY));
        margin = Math.max(0, Math.min(64, margin));
        uploadBudget = Math.max(1, Math.min(16, uploadBudget));
        textureBudgetMb = Math.max(16, Math.min(1024, textureBudgetMb));
        cacheMb = Math.max(0, Math.min(16384, cacheMb));
        memoryTiles = Math.max(16, Math.min(512, memoryTiles));
        beamRange = Math.max(16, Math.min(8192, beamRange));
        fieldOpacity = Math.max(0.1f, Math.min(1f, fieldOpacity));
        if (selectedField == null || selectedField.length() > 128) {
            selectedField = "";
        }
    }

    /** Whether a layer shows on the world map ({@code def} = the layer's own default). */
    public boolean layerOnWorld(String layer, boolean def) {
        return def ? !layersOffWorld.contains(layer) : layersOnWorld.contains(layer);
    }

    /** Whether a layer shows on the minimap ({@code def} = the layer's own default). */
    public boolean layerOnMinimap(String layer, boolean def) {
        return def ? !layersOffMinimap.contains(layer) : layersOnMinimap.contains(layer);
    }

    public void setLayerOnWorld(String layer, boolean def, boolean on) {
        toggle(def ? layersOffWorld : layersOnWorld, layer, def != on);
    }

    public void setLayerOnMinimap(String layer, boolean def, boolean on) {
        toggle(def ? layersOffMinimap : layersOnMinimap, layer, def != on);
    }

    private void toggle(java.util.Set<String> set, String layer, boolean present) {
        if (present) {
            set.add(layer);
        } else {
            set.remove(layer);
        }
        changed();
    }

    private static void setOf(Properties p, String k, java.util.Set<String> out) {
        String v = p.getProperty(k);
        if (v == null) {
            return;
        }
        out.clear();
        for (String part : v.split(",")) {
            String t = part.trim();
            if (!t.isEmpty() && t.length() <= 96) {
                out.add(t);
            }
        }
    }

    /** Zoom one step in (true) or out, by powers of two. */
    public void zoomStep(boolean in) {
        zoom = in ? zoom * 2f : zoom * 0.5f;
        changed();
    }

    public Properties toProperties() {
        Properties p = new Properties();
        p.setProperty("settingsVersion", Integer.toString(SETTINGS_VERSION));
        p.setProperty("enabled", Boolean.toString(enabled));
        p.setProperty("shape", shape.name());
        p.setProperty("anchor", anchor.name());
        p.setProperty("freeX", Float.toString(freeX));
        p.setProperty("freeY", Float.toString(freeY));
        p.setProperty("margin", Integer.toString(margin));
        p.setProperty("size", Integer.toString(size));
        p.setProperty("zoom", Float.toString(zoom));
        p.setProperty("opacity", Float.toString(opacity));
        p.setProperty("border", border.name());
        p.setProperty("frameGlow", Boolean.toString(frameGlow));
        p.setProperty("frameReactions", Boolean.toString(frameReactions));
        p.setProperty("rotate", Boolean.toString(rotate));
        p.setProperty("style", style.name());
        p.setProperty("highContrast", Boolean.toString(highContrast));
        p.setProperty("grid", Boolean.toString(grid));
        p.setProperty("chunkBorders", Boolean.toString(chunkBorders));
        p.setProperty("caveMode", Boolean.toString(caveMode));
        p.setProperty("showCoords", Boolean.toString(showCoords));
        p.setProperty("showFacing", Boolean.toString(showFacing));
        p.setProperty("showBiome", Boolean.toString(showBiome));
        p.setProperty("showDimension", Boolean.toString(showDimension));
        p.setProperty("showTime", Boolean.toString(showTime));
        p.setProperty("showLight", Boolean.toString(showLight));
        p.setProperty("uploadBudget", Integer.toString(uploadBudget));
        p.setProperty("textureBudgetMb", Integer.toString(textureBudgetMb));
        p.setProperty("cacheMb", Integer.toString(cacheMb));
        p.setProperty("memoryTiles", Integer.toString(memoryTiles));
        p.setProperty("beams", Boolean.toString(beams));
        p.setProperty("distanceLabels", Boolean.toString(distanceLabels));
        p.setProperty("beamRange", Integer.toString(beamRange));
        p.setProperty("waypointsOnMinimap", Boolean.toString(waypointsOnMinimap));
        p.setProperty("deathPointsShown", Boolean.toString(deathPointsShown));
        p.setProperty("spawnPointsShown", Boolean.toString(spawnPointsShown));
        p.setProperty("showInkOnMinimap", Boolean.toString(showInkOnMinimap));
        p.setProperty("showLinesOnMinimap", Boolean.toString(showLinesOnMinimap));
        p.setProperty("animateLines", Boolean.toString(animateLines));
        p.setProperty("showRangeRing", Boolean.toString(showRangeRing));
        p.setProperty("showSafeArrow", Boolean.toString(showSafeArrow));
        p.setProperty("showAlertsOnMinimap", Boolean.toString(showAlertsOnMinimap));
        p.setProperty("alertSound", Boolean.toString(alertSound));
        p.setProperty("selectedField", selectedField);
        p.setProperty("fieldOpacity", Float.toString(fieldOpacity));
        p.setProperty("fieldOnMinimap", Boolean.toString(fieldOnMinimap));
        p.setProperty("floorPlans", floorPlans.name());
        p.setProperty("layersOffWorld", String.join(",", layersOffWorld));
        p.setProperty("layersOnWorld", String.join(",", layersOnWorld));
        p.setProperty("layersOnMinimap", String.join(",", layersOnMinimap));
        p.setProperty("layersOffMinimap", String.join(",", layersOffMinimap));
        p.setProperty("preset", preset);
        p.setProperty("nightDarkening", Boolean.toString(nightDarkening));
        p.setProperty("reduceMotion", Boolean.toString(reduceMotion));
        p.setProperty("keyline", Boolean.toString(keyline));
        p.setProperty("solidPlates", Boolean.toString(solidPlates));
        p.setProperty("markerPalette", markerPalette.name());
        return p;
    }

    public void fromProperties(Properties p) {
        enabled = bool(p, "enabled", enabled);
        shape = enumOf(Shape.class, p.getProperty("shape"), shape);
        anchor = enumOf(Anchor.class, p.getProperty("anchor"), anchor);
        freeX = flt(p, "freeX", freeX);
        freeY = flt(p, "freeY", freeY);
        margin = integer(p, "margin", margin);
        size = integer(p, "size", size);
        zoom = flt(p, "zoom", zoom);
        opacity = flt(p, "opacity", opacity);
        border = enumOf(Border.class, p.getProperty("border"), border);
        frameGlow = bool(p, "frameGlow", frameGlow);
        frameReactions = bool(p, "frameReactions", frameReactions);
        rotate = bool(p, "rotate", rotate);
        style = MapStyle.parse(p.getProperty("style", ""), style);
        highContrast = bool(p, "highContrast", highContrast);
        grid = bool(p, "grid", grid);
        chunkBorders = bool(p, "chunkBorders", chunkBorders);
        caveMode = bool(p, "caveMode", caveMode);
        showCoords = bool(p, "showCoords", showCoords);
        showFacing = bool(p, "showFacing", showFacing);
        showBiome = bool(p, "showBiome", showBiome);
        showDimension = bool(p, "showDimension", showDimension);
        showTime = bool(p, "showTime", showTime);
        showLight = bool(p, "showLight", showLight);
        uploadBudget = integer(p, "uploadBudget", uploadBudget);
        textureBudgetMb = integer(p, "textureBudgetMb", textureBudgetMb);
        cacheMb = integer(p, "cacheMb", cacheMb);
        memoryTiles = integer(p, "memoryTiles", memoryTiles);
        beams = bool(p, "beams", beams);
        distanceLabels = bool(p, "distanceLabels", distanceLabels);
        beamRange = integer(p, "beamRange", beamRange);
        waypointsOnMinimap = bool(p, "waypointsOnMinimap", waypointsOnMinimap);
        deathPointsShown = bool(p, "deathPointsShown", deathPointsShown);
        spawnPointsShown = bool(p, "spawnPointsShown", spawnPointsShown);
        showInkOnMinimap = bool(p, "showInkOnMinimap", showInkOnMinimap);
        showLinesOnMinimap = bool(p, "showLinesOnMinimap", showLinesOnMinimap);
        animateLines = bool(p, "animateLines", animateLines);
        showRangeRing = bool(p, "showRangeRing", showRangeRing);
        showSafeArrow = bool(p, "showSafeArrow", showSafeArrow);
        showAlertsOnMinimap = bool(p, "showAlertsOnMinimap", showAlertsOnMinimap);
        alertSound = bool(p, "alertSound", alertSound);
        String field = p.getProperty("selectedField");
        if (field != null && field.trim().length() <= 128) {
            selectedField = field.trim();
        }
        fieldOpacity = flt(p, "fieldOpacity", fieldOpacity);
        fieldOnMinimap = bool(p, "fieldOnMinimap", fieldOnMinimap);
        floorPlans = enumOf(FloorPlanMode.class, p.getProperty("floorPlans"), floorPlans);
        setOf(p, "layersOffWorld", layersOffWorld);
        setOf(p, "layersOnWorld", layersOnWorld);
        setOf(p, "layersOnMinimap", layersOnMinimap);
        setOf(p, "layersOffMinimap", layersOffMinimap);
        String pr = p.getProperty("preset");
        if (pr != null && pr.length() <= 32) {
            preset = pr;
        }
        nightDarkening = bool(p, "nightDarkening", nightDarkening);
        reduceMotion = bool(p, "reduceMotion", reduceMotion);
        keyline = bool(p, "keyline", keyline);
        solidPlates = bool(p, "solidPlates", solidPlates);
        markerPalette = enumOf(MarkerPalette.class, p.getProperty("markerPalette"), markerPalette);
        changed();
    }

    /**
     * Brings a settings file written by an older NeroMaps up to the current defaults, without overriding a choice
     * the player made. A file from before {@link #SETTINGS_VERSION} 2 that still carries the untouched default look
     * (preset {@code explorer}: any change made by hand clears the preset) gets the minimap and the in-game time
     * readout switched on, the defaults those files predate. A file from before version 3 whose border is still the
     * Classic (NERO) border set by an untouched built-in preset (Compact, Explorer or Builder: a change made by hand
     * clears the preset name) gets the Neroland frame, the new default; a player who chose a border by hand keeps it.
     * A file with a customised look is left as it is. Preset exports and imports carry no version and are never
     * migrated.
     */
    void migrate(Properties p) {
        int from = integer(p, "settingsVersion", 1);
        if (from < 2 && "explorer".equals(preset)) {
            enabled = true;
            showTime = true;
        }
        if (from < 3 && border == Border.NERO && UNTOUCHED_NERO_PRESETS.contains(preset)) {
            border = Border.NEROLAND;
        }
    }

    /** The built-in presets whose look carried the Classic border before the Neroland frame. */
    private static final java.util.Set<String> UNTOUCHED_NERO_PRESETS = java.util.Set.of("compact", "explorer",
            "builder");

    /** Loads from {@code file}; a missing or unreadable file keeps the defaults. */
    public void load(Path file) {
        if (!Files.isRegularFile(file)) {
            return;
        }
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(r);
        } catch (IOException | IllegalArgumentException e) {
            return;
        }
        fromProperties(p);
        migrate(p);
        changed();
    }

    /** Saves atomically (temp file, then move). */
    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
            toProperties().store(w, "NeroMaps client display settings (local preferences, never sent anywhere)");
        }
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private static boolean bool(Properties p, String k, boolean d) {
        String v = p.getProperty(k);
        return v == null ? d : Boolean.parseBoolean(v.trim());
    }

    private static int integer(Properties p, String k, int d) {
        try {
            String v = p.getProperty(k);
            return v == null ? d : Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return d;
        }
    }

    private static float flt(Properties p, String k, float d) {
        try {
            String v = p.getProperty(k);
            float f = v == null ? d : Float.parseFloat(v.trim());
            return Float.isFinite(f) ? f : d;
        } catch (NumberFormatException e) {
            return d;
        }
    }

    private static <E extends Enum<E>> E enumOf(Class<E> type, String v, E d) {
        if (v == null) {
            return d;
        }
        for (E e : type.getEnumConstants()) {
            if (e.name().equalsIgnoreCase(v.trim())) {
                return e;
            }
        }
        return d;
    }
}

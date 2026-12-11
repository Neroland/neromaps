package za.co.neroland.neromaps.client.screen;

import java.util.Properties;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.client.ClientMap;
import za.co.neroland.neromaps.client.ClientState;
import za.co.neroland.neromaps.client.NeroChrome;
import za.co.neroland.neromaps.client.hud.MinimapHud;
import za.co.neroland.neromaps.colour.MapPalette;
import za.co.neroland.neromaps.colour.MapStyle;
import za.co.neroland.neromaps.engine.ControlStyle;
import za.co.neroland.neromaps.engine.MinimapFrame;
import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.settings.MapPresets;
import za.co.neroland.neromaps.settings.MinimapSettings;

/**
 * The NeroMaps settings screen: tabs on the left, labelled controls in the middle, and a
 * live preview on the right that is the real minimap drawn with the current values. Every control has a label and a
 * hint (shown by the pointer); buttons are drawn in the Neroland look ({@link NeroChrome.Controls}); a control the
 * server policy forbids stays visible, cannot be changed, and its hint says which policy locked it. Changes apply at once to the preview and are written when the screen closes; "Reset tab" restores the
 * values the screen opened with. The Presets tab applies the five built-in presets and the player's own, saves,
 * renames and deletes them, and exports or imports a preset as JSON text through the clipboard. Layers and sharing
 * live in the world map's side panel. Client only; nothing here is player data on the server.
 */
public final class MapSettingsScreen extends Screen {

    private enum Tab { MINIMAP, STYLE, READOUTS, WAYPOINTS, LIVE, INSTRUMENTS, PRESETS, ACCESSIBILITY }

    private static final int ROW = 22;
    /** Padding between the preview well's edge and the minimap's map area (room for the frame and north tab). */
    private static final int WELL_PAD = 12;
    private static Tab lastTab = Tab.MINIMAP;

    private final @Nullable Screen parent;
    private final Properties opened;
    private Tab tab = lastTab;
    private int left;
    private int top;
    private int controlsX;
    private int controlsW;
    private int previewX;
    private int previewY;
    private int row;
    private @Nullable Component status;
    private @Nullable EditBox presetName;
    /** Every button of this layout, drawn in the Neroland look; fields and sliders get a plate. */
    private final NeroChrome.Controls controls = new NeroChrome.Controls();

    public MapSettingsScreen(@Nullable Screen parent) {
        super(Component.translatable("gui.neromaps.settings.title"));
        this.parent = parent;
        this.opened = ClientMap.SETTINGS.toProperties();
    }

    private static MinimapSettings s() {
        return ClientMap.SETTINGS;
    }

    @Override
    protected void init() {
        int panelW = Math.min(width - 8, 540);
        left = (width - panelW) / 2;
        top = 24;
        boolean narrow = panelW < 460;
        // the tab column is as wide as its longest label needs (within bounds), so no tab label is clipped
        int widest = 0;
        for (Tab t : Tab.values()) {
            widest = Math.max(widest, font.width(Component.translatable(
                    "gui.neromaps.settings.tab." + t.name().toLowerCase(java.util.Locale.ROOT))));
        }
        int tabW = narrow ? Math.max(70, Math.min(widest + 10, 90)) : Math.max(96, Math.min(widest + 10, 120));
        controlsX = left + tabW + 6;
        int previewW = s().size + WELL_PAD * 2 + 12;
        controlsW = Math.max(150, Math.min(220, panelW - tabW - 12 - previewW));
        previewX = controlsX + controlsW + 12;
        previewY = top + 4;
        controls.clear();
        int ty = top;
        for (Tab t : Tab.values()) {
            String key = "gui.neromaps.settings.tab." + t.name().toLowerCase(java.util.Locale.ROOT);
            Button b = button(Button.builder(Component.translatable(key), x -> {
                tab = t;
                lastTab = t;
                status = null;
                rebuildWidgets();
            }).bounds(left, ty, tabW, 20).build());
            controls.toggle(b, t == tab); // the open tab reads as on
            controls.hint(b, Component.translatable(key + ".tooltip"));
            ty += ROW;
        }
        row = top;
        presetName = null;
        notes.clear();
        switch (tab) {
            case MINIMAP -> minimapTab();
            case STYLE -> styleTab();
            case READOUTS -> readoutsTab();
            case WAYPOINTS -> waypointsTab();
            case LIVE -> liveTab();
            case INSTRUMENTS -> instrumentsTab();
            case PRESETS -> presetsTab();
            case ACCESSIBILITY -> accessibilityTab();
        }
        int fy = height - 26;
        controls.hint(button(Button.builder(Component.translatable("gui.neromaps.settings.reset_tab"), b -> {
            s().fromProperties(opened);
            s().changed();
            rebuildWidgets();
        }).bounds(width / 2 - 104, fy, 100, 20).build()),
                Component.translatable("gui.neromaps.settings.reset_tab.tooltip"));
        button(Button.builder(Component.translatable("gui.neromaps.settings.done"), b -> onClose())
                .bounds(width / 2 + 4, fy, 100, 20).build());
    }

    // --- control builders -------------------------------------------------------------------------------------

    private static Component onOff(boolean on) {
        return Component.translatable(on ? "neromaps.command.on" : "neromaps.command.off");
    }

    /** A change made by hand: the settings no longer match a preset. */
    private static void touched() {
        s().preset = "";
        s().changed();
    }

    /** Adds a button the screen handles and {@link #controls} draws. */
    private <T extends AbstractWidget> T button(T w) {
        return controls.add(addWidget(w));
    }

    private void lockable(AbstractWidget w, String tooltipKey, PolicySnapshot.@Nullable Feature lock) {
        if (lock != null && !ClientState.INSTANCE.allows(lock)) {
            w.active = false;
            w.setMessage(w.getMessage().copy().append(" ").append(Component.translatable("gui.neromaps.settings.locked")));
            controls.hint(w, Component.translatable(lock.lockKey()));
        } else {
            controls.hint(w, Component.translatable(tooltipKey));
        }
    }

    private void toggle(String key, Supplier<Boolean> get, Consumer<Boolean> set,
            PolicySnapshot.@Nullable Feature lock) {
        Component label = Component.translatable(key);
        Button b = button(Button.builder(label.copy().append(": ").append(onOff(get.get())), x -> {
            set.accept(!get.get());
            touched();
            x.setMessage(label.copy().append(": ").append(onOff(get.get())));
        }).bounds(controlsX, row, controlsW, 20).build());
        controls.live(b, () -> get.get() ? ControlStyle.Kind.ON : ControlStyle.Kind.OFF);
        lockable(b, key + ".tooltip", lock);
        row += ROW;
    }

    private <E extends Enum<E>> void cycle(String key, E[] values, Supplier<E> get, Consumer<E> set) {
        Component label = Component.translatable(key);
        String stem = key + ".";
        Button b = button(Button.builder(label.copy().append(": ")
                .append(Component.translatable(stem + get.get().name().toLowerCase(java.util.Locale.ROOT))), x -> {
                    set.accept(values[(get.get().ordinal() + 1) % values.length]);
                    touched();
                    rebuildWidgets();
                }).bounds(controlsX, row, controlsW, 20).build());
        controls.hint(b, Component.translatable(key + ".tooltip"));
        row += ROW;
    }

    private void slider(String key, double min, double max, double step, Supplier<Double> get, Consumer<Double> set,
            DoubleFunction<Component> text) {
        double span = max - min;
        double start = (Math.max(min, Math.min(max, get.get())) - min) / span;
        AbstractSliderButton b = new AbstractSliderButton(controlsX, row, controlsW, 20, Component.empty(), start) {
            {
                updateMessage();
            }

            private double current() {
                double v = min + value * span;
                return Math.round(v / step) * step;
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.translatable(key).append(": ").append(text.apply(current())));
            }

            @Override
            protected void applyValue() {
                set.accept(current());
                touched();
            }
        };
        controls.hint(controls.field(addRenderableWidget(b)), Component.translatable(key + ".tooltip"));
        row += ROW;
    }

    private record Note(int x, int y, Component text) { }

    private final java.util.List<Note> notes = new java.util.ArrayList<>();

    // --- tabs --------------------------------------------------------------------------------------------------

    private void minimapTab() {
        String p = "gui.neromaps.settings.minimap.";
        toggle(p + "enabled", () -> s().enabled, v -> s().enabled = v, null);
        cycle(p + "shape", MinimapSettings.Shape.values(), () -> s().shape, v -> {
            s().shape = v;
            if (v == MinimapSettings.Shape.ROUND) {
                s().size = MinimapFrame.snapRound(s().size);
            }
        });
        slider(p + "size", MinimapSettings.MIN_SIZE, MinimapSettings.MAX_SIZE, 8, () -> (double) s().size,
                v -> s().size = s().shape == MinimapSettings.Shape.ROUND ? MinimapFrame.snapRound((int) Math.round(v))
                        : (int) Math.round(v),
                v -> Component.literal(Integer.toString((int) Math.round(v))));
        slider(p + "zoom", -2, 3, 1, () -> Math.log(s().zoom) / Math.log(2), v -> s().zoom = (float) Math.pow(2, v),
                v -> Component.literal(v >= 0 ? (int) Math.pow(2, v) + " px/b" : "1/" + (int) Math.pow(2, -v)));
        slider(p + "opacity", 0.3, 1.0, 0.05, () -> (double) s().opacity, v -> s().opacity = (float) (double) v,
                v -> Component.literal(Math.round(v * 100) + " %"));
        toggle(p + "rotation", () -> s().rotate, v -> s().rotate = v, null);
        cycle(p + "anchor", MinimapSettings.Anchor.values(), () -> s().anchor, v -> s().anchor = v);
        slider(p + "margin", 0, 16, 1, () -> (double) s().margin, v -> s().margin = (int) Math.round(v),
                v -> Component.literal(Integer.toString((int) Math.round(v))));
    }

    /**
     * The map's look: the border and the Neroland frame's two switches sit here beside the map style (the Minimap tab
     * had run out of rows). The border keeps its {@code settings.minimap.} lang keys.
     */
    private void styleTab() {
        String p = "gui.neromaps.settings.style.";
        cycle("gui.neromaps.settings.minimap.border", MinimapSettings.Border.values(), () -> s().border,
                v -> s().border = v);
        toggle(p + "frame_glow", () -> s().frameGlow, v -> s().frameGlow = v, null);
        toggle(p + "frame_reactions", () -> s().frameReactions, v -> s().frameReactions = v, null);
        cycle(p + "style", MapStyle.values(), () -> s().style, v -> s().style = v);
        toggle(p + "night", () -> s().nightDarkening, v -> s().nightDarkening = v, null);
        toggle(p + "grid", () -> s().grid, v -> s().grid = v, PolicySnapshot.Feature.OVERLAYS);
        toggle(p + "chunk_borders", () -> s().chunkBorders, v -> s().chunkBorders = v, PolicySnapshot.Feature.OVERLAYS);
        toggle(p + "cave", () -> s().caveMode, v -> s().caveMode = v, PolicySnapshot.Feature.CAVE_MODE);
    }

    private void readoutsTab() {
        String p = "gui.neromaps.settings.readouts.";
        toggle(p + "coords", () -> s().showCoords, v -> s().showCoords = v, null);
        toggle(p + "facing", () -> s().showFacing, v -> s().showFacing = v, null);
        toggle(p + "biome", () -> s().showBiome, v -> s().showBiome = v, null);
        toggle(p + "dimension", () -> s().showDimension, v -> s().showDimension = v, null);
        toggle(p + "time", () -> s().showTime, v -> s().showTime = v, null);
        toggle(p + "light", () -> s().showLight, v -> s().showLight = v, null);
    }

    private void waypointsTab() {
        String p = "gui.neromaps.settings.waypoints.";
        toggle(p + "on_minimap", () -> s().waypointsOnMinimap, v -> s().waypointsOnMinimap = v, null);
        toggle(p + "beams", () -> s().beams, v -> s().beams = v, null);
        slider(p + "beam_range", 64, 2048, 64, () -> (double) s().beamRange, v -> s().beamRange = (int) Math.round(v),
                v -> Component.literal((int) Math.round(v) + " m"));
        toggle(p + "distance_labels", () -> s().distanceLabels, v -> s().distanceLabels = v, null);
        toggle(p + "death_points", () -> s().deathPointsShown, v -> s().deathPointsShown = v,
                PolicySnapshot.Feature.DEATH_POINTS);
        toggle(p + "spawn_points", () -> s().spawnPointsShown, v -> s().spawnPointsShown = v, null);
        toggle(p + "ink_on_minimap", () -> s().showInkOnMinimap, v -> s().showInkOnMinimap = v,
                PolicySnapshot.Feature.MAP_INK);
        int limit = ClientState.INSTANCE.policy().waypointLimit();
        // a read-out, not a control: drawn as plain text
        Button count = addWidget(Button.builder(Component.translatable(p + "limit",
                ClientState.INSTANCE.own().size(), limit), b -> { }).bounds(controlsX, row, controlsW, 20).build());
        count.active = false;
        controls.plain(count);
        controls.hint(count, Component.translatable("gui.neromaps.locked.waypoint_limit", limit));
        row += ROW;
    }

    /**
     * Flow lines, the Lifeline and located alerts: what the layers draw beside markers, and the one switch for map
     * animations.
     */
    private void liveTab() {
        String p = "gui.neromaps.settings.live.";
        toggle(p + "lines_on_minimap", () -> s().showLinesOnMinimap, v -> s().showLinesOnMinimap = v, null);
        toggle(p + "animations", () -> s().animateLines, v -> s().animateLines = v, null);
        toggle(p + "range_ring", () -> s().showRangeRing, v -> s().showRangeRing = v, PolicySnapshot.Feature.RANGES);
        toggle(p + "safe_arrow", () -> s().showSafeArrow, v -> s().showSafeArrow = v, PolicySnapshot.Feature.RANGES);
        toggle(p + "alerts_on_minimap", () -> s().showAlertsOnMinimap, v -> s().showAlertsOnMinimap = v,
                PolicySnapshot.Feature.LOCATED_ALERTS);
        toggle(p + "alert_sound", () -> s().alertSound, v -> s().alertSound = v, null);
        if (s().reduceMotion) {
            notes.add(new Note(controlsX, row + 4, Component.translatable(p + "reduce_motion_note")));
        }
    }

    /**
     * Instrument maps and floor plans: how a selected field is drawn, and whether the minimap turns into an indoor
     * plan inside a height-banded area (split off the Live tab, which had run out of rows). The lang keys stay under
     * {@code settings.live.} so existing translations keep working.
     */
    private void instrumentsTab() {
        String p = "gui.neromaps.settings.live.";
        slider(p + "field_opacity", 0.1, 1.0, 0.05, () -> (double) s().fieldOpacity,
                v -> s().fieldOpacity = (float) (double) v,
                v -> Component.literal(Math.round(v * 100) + " %"));
        toggle(p + "field_on_minimap", () -> s().fieldOnMinimap, v -> s().fieldOnMinimap = v,
                PolicySnapshot.Feature.FIELDS);
        cycle(p + "floor_plans", MinimapSettings.FloorPlanMode.values(), () -> s().floorPlans,
                v -> s().floorPlans = v);
    }

    private void presetsTab() {
        String p = "gui.neromaps.settings.presets.";
        int half = (controlsW - 4) / 2;
        int i = 0;
        for (String name : ClientMap.PRESETS.names()) {
            int x = controlsX + (i % 2) * (half + 4);
            boolean builtIn = ClientMap.PRESETS.isBuiltIn(name);
            Component label = ClientMap.presetName(name);
            if (name.equals(s().preset)) {
                label = label.copy().append(" *");
            }
            int w = builtIn ? half : half - 22;
            Button apply = button(Button.builder(label, b -> {
                ClientMap.PRESETS.apply(name, s());
                rebuildWidgets();
            }).bounds(x, row, w, 20).build());
            controls.toggle(apply, name.equals(s().preset));
            controls.hint(apply, builtIn ? Component.translatable(p + name + ".tooltip")
                    : Component.translatable(p + "user.tooltip"));
            if (!builtIn) {
                controls.hint(button(Button.builder(Component.literal("x"), b -> {
                    ClientMap.PRESETS.delete(name);
                    ClientMap.savePresets();
                    rebuildWidgets();
                }).bounds(x + w + 2, row, 20, 20).build()), Component.translatable(p + "delete"));
            }
            if (i % 2 == 1) {
                row += ROW;
            }
            i++;
        }
        if (i % 2 == 1) {
            row += ROW;
        }
        row += 4;
        presetName = new EditBox(font, controlsX, row, half + 30, 20, Component.translatable(p + "name"));
        presetName.setMaxLength(MapPresets.MAX_NAME);
        controls.hint(controls.field(addRenderableWidget(presetName)), Component.translatable(p + "name.tooltip"));
        controls.hint(button(Button.builder(Component.translatable(p + "save_as"), b -> {
            EditBox box = presetName;
            String n = box == null ? "" : box.getValue();
            if (!ClientMap.PRESETS.saveAs(n, s())) {
                status = Component.translatable(p + "save_failed");
                return;
            }
            ClientMap.savePresets();
            status = null;
            rebuildWidgets();
        }).bounds(controlsX + half + 34, row, controlsW - half - 34, 20).build()),
                Component.translatable(p + "save_as.tooltip"));
        row += ROW;
        String current = s().preset;
        Button rename = button(Button.builder(Component.translatable(p + "rename"), b -> {
            EditBox box = presetName;
            if (box != null && ClientMap.PRESETS.rename(current, box.getValue())) {
                ClientMap.savePresets();
                status = null;
                rebuildWidgets();
            } else {
                status = Component.translatable(p + "save_failed");
            }
        }).bounds(controlsX, row, controlsW, 20).build());
        controls.hint(rename, Component.translatable(p + "rename.tooltip"));
        rename.active = !current.isEmpty() && !ClientMap.PRESETS.isBuiltIn(current)
                && ClientMap.PRESETS.names().contains(current);
        row += ROW;
        controls.hint(button(Button.builder(Component.translatable(p + "export"), b -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(MapPresets.export(s()));
            status = Component.translatable(p + "exported");
        }).bounds(controlsX, row, half, 20).build()), Component.translatable(p + "export.tooltip"));
        controls.hint(button(Button.builder(Component.translatable(p + "import"), b -> {
            MinimapSettings copy = new MinimapSettings();
            copy.fromProperties(s().toProperties());
            String error = MapPresets.importInto(Minecraft.getInstance().keyboardHandler.getClipboard(), copy);
            if (error != null) {
                status = Component.translatable(p + "import_failed", error);
                return;
            }
            s().fromProperties(copy.toProperties());
            s().preset = "";
            s().changed();
            status = Component.translatable(p + "imported");
            rebuildWidgets();
        }).bounds(controlsX + half + 4, row, half, 20).build()), Component.translatable(p + "import.tooltip"));
        row += ROW;
        notes.add(new Note(controlsX, row + 2, Component.translatable(p + "cycle_hint")));
    }

    private void accessibilityTab() {
        String p = "gui.neromaps.settings.accessibility.";
        toggle(p + "high_contrast", () -> s().highContrast, v -> s().highContrast = v, null);
        cycle(p + "palette", MinimapSettings.MarkerPalette.values(), () -> s().markerPalette,
                v -> s().markerPalette = v);
        toggle(p + "reduce_motion", () -> s().reduceMotion, v -> s().reduceMotion = v, null);
        toggle(p + "keyline", () -> s().keyline, v -> s().keyline = v, null);
        toggle(p + "solid_plates", () -> s().solidPlates, v -> s().solidPlates = v, null);
        notes.add(new Note(controlsX, row + 4, Component.translatable(p + "subtitles_hint")));
    }

    // --- drawing -------------------------------------------------------------------------------------------------

    private void drawExtras(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        controls.drawFieldPlates(g);
        controls.draw(g, font, mouseX, mouseY);
        g.text(font, title.getString(), left, 8, MapPalette.TEXT);
        // the preview well: the real minimap, with every value as set right now
        // The well holds the whole minimap as the HUD draws it: frame, north tab and the readout block under it, so
        // the caption below never shares space with the readouts however many are switched on.
        int size = s().size;
        boolean hc = s().highContrast || s().style == MapStyle.HIGH_CONTRAST;
        int fw = MinimapFrame.frameWidth(s().border, hc);
        int well = size + WELL_PAD * 2;
        int wellH = previewHeight();
        g.fill(previewX - 1, previewY - 1, previewX + well + 1, previewY + wellH + 1, MapPalette.PANEL_EDGE);
        g.fill(previewX, previewY, previewX + well, previewY + wellH, MapPalette.PANEL);
        if (s().enabled) {
            MinimapHud.preview(g, previewX + WELL_PAD - fw, previewY + WELL_PAD - fw);
        } else {
            g.text(font, Component.translatable("gui.neromaps.settings.preview_off").getString(), previewX + 6,
                    previewY + well / 2, MapPalette.TEXT_SECONDARY);
        }
        // the caption under the well, or above it when the well reaches down to the Reset / Done row
        int captionY = previewY + wellH + 5;
        if (captionY + 9 > height - 30) {
            captionY = previewY - 11;
        }
        g.text(font, Component.translatable("gui.neromaps.settings.preview").getString(), previewX, captionY,
                MapPalette.TEXT_SECONDARY);
        // notes wrap to the controls column, so none runs under the preview
        for (Note n : notes) {
            int ny = n.y();
            String rest = n.text().getString().trim();
            for (int lines = 0; !rest.isEmpty() && lines < 6; lines++) {
                String part = font.plainSubstrByWidth(rest, controlsW);
                if (part.isEmpty()) {
                    part = rest.substring(0, 1);
                }
                int space = part.lastIndexOf(' ');
                if (part.length() < rest.length() && space > 0) {
                    part = part.substring(0, space);
                }
                g.text(font, part, n.x(), ny, MapPalette.TEXT_SECONDARY);
                rest = rest.substring(part.length()).trim();
                ny += 10;
            }
        }
        if (status != null) {
            g.text(font, status.getString(), controlsX, height - 40, MapPalette.M_YELLOW);
        }
        controls.drawHint(g, font, mouseX, mouseY, width, height);
    }

    /**
     * Height of the preview well: the map with its padding, then (with the minimap on) the frame, its outer decoration
     * and the readout block, which the HUD places under the frame's whole outer extent.
     */
    private int previewHeight() {
        int well = s().size + WELL_PAD * 2;
        if (!s().enabled) {
            return well;
        }
        boolean hc = s().highContrast || s().style == MapStyle.HIGH_CONTRAST;
        return well + MinimapFrame.frameWidth(s().border, hc) + MinimapFrame.frameOutset(s().border, hc)
                + za.co.neroland.neromaps.engine.MinimapLayout.readoutHeight(
                        za.co.neroland.neromaps.client.Readouts.count);
    }

    @Override
    public void onClose() {
        ClientMap.saveSettings();
        ClientMap.setScreen(Minecraft.getInstance(), parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    //? if >=26.1 {
    //? if >=26.4 {
    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
    //?} else {
    /*@Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    *///?}
        //? if >=26.4 {
        super.extractRenderState(g);
        //?} else {
        /*super.extractRenderState(g, mouseX, mouseY, partialTick);
        *///?}
        drawExtras(g, mouseX, mouseY);
    }
    //?} else {
    /*@Override
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        drawExtras(g, mouseX, mouseY);
    }
    *///?}
}

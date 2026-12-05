package za.co.neroland.neromaps.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.LightLayer;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.network.Payloads;

import za.co.neroland.neromaps.settings.MinimapSettings;

/**
 * The minimap's text readouts (coordinates, facing, biome, dimension, time, light, and the Lifeline's range and
 * nearest safe point while the server sends a travel range, and "Floor 2 of 4" while the minimap shows a floor plan),
 * each toggled separately.
 * Computed once per tick and rebuilt only when a value changes, so a still player costs no string building. The
 * translated lines (facing, biome, dimension, light) are also rebuilt when the client language changes: a language
 * change installs a new {@link Language} instance, so an identity check is enough and needs no loader event. The
 * strings are drawn on the client only and never logged or stored.
 */
public final class Readouts {

    public static final int MAX = 9;
    /** Lines to draw this frame, in order; only the first {@link #count} are valid. */
    public static final String[] LINES = new String[MAX];
    public static int count;
    /** True when {@code LINES[0]} is the coordinates; {@link #AXIS} then holds x, y, z as separate strings. */
    public static boolean coordsFirst;
    public static final String[] AXIS = {"", "", ""};

    private static int lx = Integer.MIN_VALUE;
    private static int ly;
    private static int lz;
    private static String coords = "";
    private static int lastFacing = -1;
    private static String facing = "";
    private static String lastBiome = "";
    private static String biome = "";
    private static String lastDim = "";
    private static String dim = "";
    private static int lastMinute = -1;
    private static String time = "";
    private static int lastLight = -1;
    private static String light = "";
    private static Payloads.@Nullable RangeInfo lastRange;
    private static int lastReach = -1;
    private static int lastState = -1;
    private static String range = "";
    private static int lastSafe = -1;
    private static String safe = "";
    private static int lastFloor = -1;
    private static String floor = "";
    /** The language the translated lines were built with; a different instance means the player switched language. */
    private static Language lastLanguage;

    private static final String[] DIRS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};

    private Readouts() {
    }

    public static void update(Minecraft mc, ClientLevel level, LocalPlayer player) {
        MinimapSettings s = ClientMap.SETTINGS;
        Language lang = Language.getInstance();
        if (lang != lastLanguage) {
            lastLanguage = lang;
            invalidateTranslated();
        }
        int n = 0;
        BlockPos pos = player.blockPosition();
        if (s.showCoords) {
            if (pos.getX() != lx || pos.getY() != ly || pos.getZ() != lz) {
                lx = pos.getX();
                ly = pos.getY();
                lz = pos.getZ();
                coords = lx + ", " + ly + ", " + lz;
                AXIS[0] = Integer.toString(lx);
                AXIS[1] = Integer.toString(ly);
                AXIS[2] = Integer.toString(lz);
            }
            LINES[n++] = coords;
        }
        coordsFirst = s.showCoords;
        if (s.showFacing) {
            int f = Math.floorMod(Math.round(player.getYRot() / 45f), 8);
            if (f != lastFacing) {
                lastFacing = f;
                facing = Component.translatable("gui.neromaps.readout.facing." + DIRS[f].toLowerCase(java.util.Locale.ROOT)).getString();
            }
            LINES[n++] = facing;
        }
        if (s.showBiome) {
            String id = level.getBiome(pos).unwrapKey().map(k -> k.identifier().toString()).orElse("");
            if (!id.equals(lastBiome)) {
                lastBiome = id;
                int c = id.indexOf(':');
                biome = c < 0 ? id
                        : Component.translatableWithFallback("biome." + id.substring(0, c) + "." + id.substring(c + 1),
                                id.substring(c + 1)).getString();
            }
            LINES[n++] = biome;
        }
        if (s.showDimension) {
            String id = ClientMap.dimensionId();
            if (!id.equals(lastDim)) {
                lastDim = id;
                int c = id.indexOf(':');
                String path = c < 0 ? id : id.substring(c + 1);
                dim = Component.translatableWithFallback("gui.neromaps.dimension." + id.replace(':', '.'), path).getString();
            }
            LINES[n++] = dim;
        }
        if (s.showTime) {
            //? if >=26.1 {
            long t = level.getOverworldClockTime();
            //?} else {
            /*long t = level.getDayTime();
            *///?}
            int day = (int) Math.floorMod(t, 24000L);
            int minute = (day / 1000 * 60 + (day % 1000) * 60 / 1000 + 360) % 1440;
            if (minute != lastMinute) {
                lastMinute = minute;
                int h = minute / 60;
                int m = minute % 60;
                time = (h < 10 ? "0" : "") + h + ":" + (m < 10 ? "0" : "") + m;
            }
            LINES[n++] = time;
        }
        if (s.showLight) {
            int bl = level.getBrightness(LightLayer.BLOCK, pos);
            int sl = level.getBrightness(LightLayer.SKY, pos);
            int key = bl * 16 + sl;
            if (key != lastLight) {
                lastLight = key;
                light = Component.translatable("gui.neromaps.readout.light", bl, sl).getString();
            }
            LINES[n++] = light;
        }
        // the Lifeline: the range shown and the way to the nearest safe point (rebuilt only when a value changes)
        Lifeline.update(s, ClientMap.dimensionId(), player.getX(), player.getZ());
        Payloads.@Nullable RangeInfo r = Lifeline.active;
        if (r != null && s.showRangeRing) {
            if (r != lastRange || Lifeline.reach != lastReach || Lifeline.state != lastState) {
                lastRange = r;
                lastReach = Lifeline.reach;
                lastState = Lifeline.state;
                range = Component.translatable(Lifeline.readoutKey(Lifeline.state), Lifeline.label(r),
                        Lifeline.reach).getString();
            }
            LINES[n++] = range;
        }
        if (r != null && Lifeline.hasSafe && s.showSafeArrow) {
            int d = (int) Math.floor(Lifeline.safeDistance);
            if (d != lastSafe) {
                lastSafe = d;
                safe = Component.translatable("gui.neromaps.lifeline.readout.safe", d).getString();
            }
            LINES[n++] = safe;
        }
        // floor plans: the indoor state runs every tick, the line shows only while the minimap shows a plan
        FloorPlanView.tick(ClientMap.dimensionId(), player.getX(), player.getY(), player.getZ());
        za.co.neroland.neromaps.engine.FloorPlans.@Nullable Plan plan = FloorPlanView.plan();
        if (plan != null && FloorPlanView.indoor()) {
            int[] label = za.co.neroland.neromaps.engine.FloorPlans.label(plan.floor(), plan.floors().size());
            int key = label[0] * 1000 + label[1];
            if (key != lastFloor) {
                lastFloor = key;
                floor = Component.translatable("gui.neromaps.readout.floor", label[0], label[1]).getString();
            }
            LINES[n++] = floor;
        }
        count = n;
    }

    /** Forces the translated lines to be rebuilt on the next update. */
    private static void invalidateTranslated() {
        lastFacing = -1;
        lastBiome = null; // never equal to a biome id
        lastDim = null;
        lastLight = -1;
        lastRange = null;
        lastSafe = -1;
        lastFloor = -1;
    }

    /** Time of day for the night tint (0..23999). */
    public static long dayTime(ClientLevel level) {
        //? if >=26.1 {
        return level.getOverworldClockTime();
        //?} else {
        /*return level.getDayTime();
        *///?}
    }
}

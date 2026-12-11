package za.co.neroland.neromaps.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Defaults on a fresh install, and the one-time migration of older settings files. */
class MinimapSettingsTest {

    @Test
    void freshDefaultsShowTheMinimapAndTheTime() {
        MinimapSettings s = new MinimapSettings();
        assertTrue(s.enabled);
        assertTrue(s.showTime);
        assertEquals("explorer", s.preset);
        MinimapSettings explorer = new MinimapSettings();
        MapPresets.applyBuiltIn("explorer", explorer);
        assertTrue(explorer.showTime, "the default look carries the time readout");
    }

    @Test
    void anUntouchedOldFileGetsTheNewDefaults(@TempDir Path dir) throws IOException {
        Path f = dir.resolve("neromaps-client.properties");
        Files.writeString(f, "enabled=false\nshowTime=false\npreset=explorer\n", StandardCharsets.UTF_8);
        MinimapSettings s = new MinimapSettings();
        s.load(f);
        assertTrue(s.enabled);
        assertTrue(s.showTime);
    }

    @Test
    void aCustomisedOldFileKeepsThePlayersChoices(@TempDir Path dir) throws IOException {
        Path f = dir.resolve("neromaps-client.properties");
        Files.writeString(f, "enabled=false\nshowTime=false\npreset=\n", StandardCharsets.UTF_8);
        MinimapSettings s = new MinimapSettings();
        s.load(f);
        assertFalse(s.enabled);
        assertFalse(s.showTime);
    }

    @Test
    void aCurrentFileIsNeverMigrated(@TempDir Path dir) throws IOException {
        MinimapSettings s = new MinimapSettings();
        s.enabled = false;
        s.showTime = false;
        Path f = dir.resolve("neromaps-client.properties");
        s.save(f);
        MinimapSettings back = new MinimapSettings();
        back.load(f);
        assertFalse(back.enabled, "hidden with the toggle key after updating: stays hidden");
        assertFalse(back.showTime);
    }

    @Test
    void flowLineAndLifelineSettingsRoundTrip(@TempDir Path dir) throws IOException {
        MinimapSettings fresh = new MinimapSettings();
        assertTrue(fresh.showLinesOnMinimap);
        assertTrue(fresh.animateLines);
        assertTrue(fresh.showRangeRing);
        assertTrue(fresh.showSafeArrow);
        assertTrue(fresh.animations());

        MinimapSettings s = new MinimapSettings();
        s.showLinesOnMinimap = false;
        s.animateLines = false;
        s.showRangeRing = false;
        s.showSafeArrow = false;
        Path f = dir.resolve("neromaps-client.properties");
        s.save(f);
        MinimapSettings back = new MinimapSettings();
        back.load(f);
        assertFalse(back.showLinesOnMinimap);
        assertFalse(back.animateLines);
        assertFalse(back.showRangeRing);
        assertFalse(back.showSafeArrow);
        assertFalse(back.animations());

        MinimapSettings calm = new MinimapSettings();
        calm.reduceMotion = true;
        assertFalse(calm.animations(), "reduce motion stops map animations too");
    }

    @Test
    void alertSettingsDefaultOnAndRoundTrip(@TempDir Path dir) throws IOException {
        MinimapSettings fresh = new MinimapSettings();
        assertTrue(fresh.showAlertsOnMinimap);
        assertTrue(fresh.alertSound);
        MinimapSettings s = new MinimapSettings();
        s.showAlertsOnMinimap = false;
        s.alertSound = false;
        Path f = dir.resolve("neromaps-client.properties");
        s.save(f);
        MinimapSettings back = new MinimapSettings();
        back.load(f);
        assertFalse(back.showAlertsOnMinimap);
        assertFalse(back.alertSound);
        assertTrue(MapPresets.KEYS.contains("showAlertsOnMinimap"));
        assertTrue(MapPresets.KEYS.contains("alertSound"));
    }

    @Test
    void fieldSettingsDefaultAndRoundTrip(@TempDir Path dir) throws IOException {
        MinimapSettings fresh = new MinimapSettings();
        assertEquals("", fresh.selectedField, "no field until the player picks one");
        assertEquals(0.6f, fresh.fieldOpacity, 1e-6f);
        assertFalse(fresh.fieldOnMinimap);
        MinimapSettings s = new MinimapSettings();
        s.selectedField = "neropower:radiation";
        s.fieldOpacity = 0.35f;
        s.fieldOnMinimap = true;
        Path f = dir.resolve("neromaps-client.properties");
        s.save(f);
        MinimapSettings back = new MinimapSettings();
        back.load(f);
        assertEquals("neropower:radiation", back.selectedField);
        assertEquals(0.35f, back.fieldOpacity, 1e-6f);
        assertTrue(back.fieldOnMinimap);
        assertTrue(MapPresets.KEYS.contains("fieldOpacity"));
        assertTrue(MapPresets.KEYS.contains("fieldOnMinimap"));
        assertFalse(MapPresets.KEYS.contains("selectedField"), "a preset never picks a server's field");
    }

    @Test
    void floorPlansDefaultAutoAndRoundTrip(@TempDir Path dir) throws IOException {
        assertEquals(MinimapSettings.FloorPlanMode.AUTO, new MinimapSettings().floorPlans);
        MinimapSettings s = new MinimapSettings();
        s.floorPlans = MinimapSettings.FloorPlanMode.OFF;
        Path f = dir.resolve("neromaps-client.properties");
        s.save(f);
        MinimapSettings back = new MinimapSettings();
        back.load(f);
        assertEquals(MinimapSettings.FloorPlanMode.OFF, back.floorPlans);
        assertTrue(MapPresets.KEYS.contains("floorPlans"));
        assertTrue(MapPresets.KEYS.contains("spawnPointsShown"));
        // a junk value keeps the default
        Files.writeString(f, "floorPlans=SIDEWAYS\n", StandardCharsets.UTF_8);
        MinimapSettings junk = new MinimapSettings();
        junk.load(f);
        assertEquals(MinimapSettings.FloorPlanMode.AUTO, junk.floorPlans);
    }

    @Test
    void fieldOpacityIsClamped(@TempDir Path dir) throws IOException {
        Path f = dir.resolve("neromaps-client.properties");
        Files.writeString(f, "fieldOpacity=7\n", StandardCharsets.UTF_8);
        MinimapSettings s = new MinimapSettings();
        s.load(f);
        assertTrue(s.fieldOpacity <= 1f && s.fieldOpacity >= 0.1f);
    }

    @Test
    void theNerolandFrameIsTheDefaultAndItsTogglesRoundTrip(@TempDir Path dir) throws IOException {
        MinimapSettings fresh = new MinimapSettings();
        assertEquals(MinimapSettings.Border.NEROLAND, fresh.border);
        assertTrue(fresh.frameGlow);
        assertTrue(fresh.frameReactions);
        for (String p : new String[] {"compact", "explorer", "builder"}) {
            MinimapSettings s = new MinimapSettings();
            MapPresets.applyBuiltIn(p, s);
            assertEquals(MinimapSettings.Border.NEROLAND, s.border, p);
        }
        MinimapSettings s = new MinimapSettings();
        s.frameGlow = false;
        s.frameReactions = false;
        s.border = MinimapSettings.Border.NERO;
        s.preset = "";
        Path f = dir.resolve("neromaps-client.properties");
        s.save(f);
        MinimapSettings back = new MinimapSettings();
        back.load(f);
        assertFalse(back.frameGlow);
        assertFalse(back.frameReactions);
        assertEquals(MinimapSettings.Border.NERO, back.border, "Classic chosen by hand stays Classic");
        assertTrue(MapPresets.KEYS.contains("frameGlow"));
        assertTrue(MapPresets.KEYS.contains("frameReactions"));
    }

    @Test
    void anUntouchedPresetsClassicBorderBecomesTheNerolandFrame(@TempDir Path dir) throws IOException {
        Path f = dir.resolve("neromaps-client.properties");
        Files.writeString(f, "settingsVersion=2\npreset=explorer\nborder=NERO\n", StandardCharsets.UTF_8);
        MinimapSettings s = new MinimapSettings();
        s.load(f);
        assertEquals(MinimapSettings.Border.NEROLAND, s.border);
        Files.writeString(f, "settingsVersion=2\npreset=compact\nborder=NERO\n", StandardCharsets.UTF_8);
        MinimapSettings c = new MinimapSettings();
        c.load(f);
        assertEquals(MinimapSettings.Border.NEROLAND, c.border);
    }

    @Test
    void aBorderChosenByHandIsKept(@TempDir Path dir) throws IOException {
        Path f = dir.resolve("neromaps-client.properties");
        Files.writeString(f, "settingsVersion=2\npreset=\nborder=NERO\n", StandardCharsets.UTF_8);
        MinimapSettings custom = new MinimapSettings();
        custom.load(f);
        assertEquals(MinimapSettings.Border.NERO, custom.border, "a hand-picked Classic border");
        Files.writeString(f, "settingsVersion=2\npreset=explorer\nborder=MINIMAL\n", StandardCharsets.UTF_8);
        MinimapSettings minimal = new MinimapSettings();
        minimal.load(f);
        assertEquals(MinimapSettings.Border.MINIMAL, minimal.border);
        Files.writeString(f, "settingsVersion=3\npreset=explorer\nborder=NERO\n", StandardCharsets.UTF_8);
        MinimapSettings current = new MinimapSettings();
        current.load(f);
        assertEquals(MinimapSettings.Border.NERO, current.border, "a current file is never migrated");
    }
}

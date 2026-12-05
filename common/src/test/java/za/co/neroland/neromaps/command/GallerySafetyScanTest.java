package za.co.neroland.neromaps.command;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.jupiter.api.Test;

/**
 * A textual guard on {@code /neromaps gallery}: its source never reaches the player store (no waypoint, explored or
 * measured chunk, ink, share, export or milestone), never reads a player's identity beyond the sender's position,
 * never logs, uses lang keys only, and keeps its safety checks (operator and creative in the body, no building over
 * another block's contents, frames emptied before they go).
 */
class GallerySafetyScanTest {

    private static final List<String> FORBIDDEN = List.of("PlayerStore", "MapPlayerState", "PlayerRecord",
            "ConsentLedger", "InkService", "MapServer", "markExplored", "markMeasured", "addWaypoint", "MapMilestones",
            "ProgressionGates", "ThresholdEvents", "MapsLinkEvents", "NeroLinkRegistry", "getUUID", "getName()",
            "getGameProfile", "getScoreboardName", "LOGGER", "Component.literal", "spawnAtLocation", "Telemetry");

    private static Path root() {
        Path p = Path.of("").toAbsolutePath();
        for (int i = 0; i < 6 && p != null; i++, p = p.getParent()) {
            if (Files.isDirectory(p.resolve("common/src/main/resources"))) {
                return p;
            }
        }
        throw new IllegalStateException("repository root not found");
    }

    private static String read(String rel) throws IOException {
        return Files.readString(root().resolve(rel), StandardCharsets.UTF_8);
    }

    private static final String SRC = "common/src/main/java/za/co/neroland/neromaps/command/";

    @Test
    void theGalleryWritesNoPlayerData() throws IOException {
        String text = read(SRC + "MapGallery.java");
        List<String> offenders = new ArrayList<>();
        for (String word : FORBIDDEN) {
            if (text.contains(word)) {
                offenders.add(word);
            }
        }
        assertTrue(offenders.isEmpty(), "the gallery reaches real state: " + offenders);
    }

    @Test
    void theSafetyChecksArePresent() throws IOException {
        String text = read(SRC + "MapGallery.java");
        assertTrue(text.contains("LEVEL_GAMEMASTERS") && text.contains("isCreative()"),
                "operator and creative, checked in the body");
        assertTrue(text.contains("foreignContents(") && text.contains("getBlockEntity"),
                "never builds over another block's contents");
        assertTrue(text.contains("frame.setItem(ItemStack.EMPTY)"), "frames are emptied, never dropped");
        String tree = read(SRC + "MapCommands.java");
        int gallery = tree.indexOf("literal(\"gallery\")");
        assertTrue(gallery > 0 && tree.indexOf("LEVEL_GAMEMASTERS", gallery) > gallery
                && tree.indexOf("LEVEL_GAMEMASTERS", gallery) < tree.indexOf("literal(\"perf\")"),
                "operators only in the tree too");
    }

    @Test
    void everyGalleryKeyIsInTheLangFile() throws IOException {
        String text = read(SRC + "MapGallery.java");
        JsonObject lang = JsonParser.parseString(read("common/src/main/resources/assets/neromaps/lang/en_us.json"))
                .getAsJsonObject();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"(neromaps\\.gallery\\.[a-z0-9_.]+)\"")
                .matcher(text);
        int found = 0;
        while (m.find()) {
            found++;
            assertTrue(lang.has(m.group(1)), m.group(1));
        }
        assertTrue(found >= 10, "keys found: " + found);
    }
}

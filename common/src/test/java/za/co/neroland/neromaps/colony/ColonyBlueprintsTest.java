package za.co.neroland.neromaps.colony;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The Survey Office NeroMaps ships for NeroColonies under {@code data/neromaps/nerocolonies/blueprints/}: three
 * blueprint levels of a cartographers' office. They are data only (NeroMaps never depends on NeroColonies), so this
 * test checks the contract NeroColonies applies when it loads them: only {@code neromaps:}, {@code nerolandcore:} and
 * {@code nerocolonies:} blocks (or air), only those namespaces as materials, at least one material, never a Starter
 * Works and {@code upgrade_to} only inside {@code neromaps}; plus what the generator promises: only the three
 * fittings (Cartography Desk, Wall Map panels, Planet Globe), more of them per level, a lower level's fittings on the
 * same plot cells in the levels above, and a Wall Map array of 1, 2 and 6 panels whose frame masks join it.
 * {@code tools/gen_colony_blueprints.py --check} is the fuller structural check.
 */
class ColonyBlueprintsTest {

    private static final Set<String> ALLOWED = Set.of("neromaps", "nerolandcore", "nerocolonies");
    private static final Set<String> AIR = Set.of("minecraft:air", "minecraft:cave_air", "minecraft:void_air");
    private static final List<String> LEVELS = List.of("survey_office_1", "survey_office_2", "survey_office_3");
    private static final Set<String> FITTINGS = Set.of("neromaps:cartography_desk", "neromaps:wall_map",
            "neromaps:planet_globe");
    /** Fittings per level (counted from the shipped files). */
    private static final int[] COUNTS = {2, 3, 8};
    /** Wall Map panels per level: 1 x 1, 2 x 1, 3 x 2. */
    private static final int[] PANELS = {1, 2, 6};

    private static Path resources() {
        Path dir = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        for (Path p = dir; p != null; p = p.getParent()) {
            Path candidate = p.resolve("common/src/main/resources");
            if (Files.isDirectory(candidate.resolve("data/neromaps"))) {
                return candidate;
            }
        }
        throw new IllegalStateException("resources not found above " + dir);
    }

    private static JsonObject read(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static Map<String, JsonObject> blueprints() throws IOException {
        Path folder = resources().resolve("data/neromaps/nerocolonies/blueprints");
        Map<String, JsonObject> out = new TreeMap<>();
        List<Path> files;
        try (Stream<Path> list = Files.list(folder)) {
            files = new ArrayList<>(list.filter(p -> p.toString().endsWith(".json")).toList());
        }
        for (Path file : files) {
            String name = file.getFileName().toString();
            out.put(name.substring(0, name.length() - 5), read(file));
        }
        return out;
    }

    private static String blockId(String state) {
        int bracket = state.indexOf('[');
        String id = (bracket < 0 ? state : state.substring(0, bracket)).trim();
        return id.contains(":") ? id : "minecraft:" + id;
    }

    private static String namespace(String id) {
        return id.substring(0, id.indexOf(':'));
    }

    private static int width(JsonObject blueprint) {
        return blueprint.getAsJsonArray("layers").get(0).getAsJsonArray().get(0).getAsString().length();
    }

    private static int depth(JsonObject blueprint) {
        return blueprint.getAsJsonArray("layers").get(0).getAsJsonArray().size();
    }

    /** Every placed cell as "x,y,z" to its full state. */
    private static Map<String, String> grid(JsonObject blueprint) {
        JsonObject palette = blueprint.getAsJsonObject("palette");
        JsonArray layers = blueprint.getAsJsonArray("layers");
        Map<String, String> out = new HashMap<>();
        for (int y = 0; y < layers.size(); y++) {
            JsonArray rows = layers.get(y).getAsJsonArray();
            for (int z = 0; z < rows.size(); z++) {
                String row = rows.get(z).getAsString();
                for (int x = 0; x < row.length(); x++) {
                    String key = String.valueOf(row.charAt(x));
                    if (palette.has(key)) {
                        out.put(x + "," + y + "," + z, palette.get(key).getAsString());
                    }
                }
            }
        }
        return out;
    }

    /**
     * Every fitted cell as "block@x,y,z" in plot cells: centred on X, flush with the plot's south edge. The block, not
     * the state: a Wall Map panel's frame mask follows its neighbours as the array grows.
     */
    private static Set<String> fittedCells(JsonObject blueprint, int plotWidth, int plotDepth) {
        int x0 = (plotWidth - width(blueprint)) / 2;
        int z0 = plotDepth - depth(blueprint);
        Set<String> out = new HashSet<>();
        for (Map.Entry<String, String> cell : grid(blueprint).entrySet()) {
            if (FITTINGS.contains(blockId(cell.getValue()))) {
                String[] c = cell.getKey().split(",");
                out.add(blockId(cell.getValue()) + "@" + (Integer.parseInt(c[0]) + x0) + "," + c[1] + ","
                        + (Integer.parseInt(c[2]) + z0));
            }
        }
        return out;
    }

    private static int count(JsonObject blueprint, Set<String> blocks) {
        int n = 0;
        for (String state : grid(blueprint).values()) {
            if (blocks.contains(blockId(state))) {
                n++;
            }
        }
        return n;
    }

    @Test
    @DisplayName("three Survey Office levels, each keeping NeroColonies' mod-building rules")
    void pure() throws IOException {
        Map<String, JsonObject> all = blueprints();
        assertEquals(new TreeSet<>(LEVELS), all.keySet());
        for (Map.Entry<String, JsonObject> entry : all.entrySet()) {
            String id = entry.getKey();
            JsonObject json = entry.getValue();
            String stage = json.get("stage").getAsString();
            assertTrue("settled".equals(stage) || "growing".equals(stage), id + " stage " + stage);
            assertEquals("civic", json.get("category").getAsString(), id + " category");
            for (Map.Entry<String, JsonElement> palette : json.getAsJsonObject("palette").entrySet()) {
                assertEquals(1, palette.getKey().length(), id + " palette key " + palette.getKey());
                String block = blockId(palette.getValue().getAsString());
                assertTrue(AIR.contains(block) || ALLOWED.contains(namespace(block)), id + " places " + block);
                if ("neromaps".equals(namespace(block))) {
                    assertTrue(FITTINGS.contains(block), id + " places " + block + ", not one of the fittings");
                }
            }
            JsonArray materials = json.getAsJsonArray("materials");
            assertTrue(materials != null && materials.size() > 0, id + " lists no materials");
            for (JsonElement material : materials) {
                JsonObject m = material.getAsJsonObject();
                assertTrue(m.has("item") && !m.has("tag"), id + " material " + m);
                assertTrue(ALLOWED.contains(namespace(m.get("item").getAsString())), id + " material " + m);
                assertTrue(m.get("count").getAsInt() > 0, id + " material " + m);
            }
            int level = LEVELS.indexOf(id) + 1;
            assertEquals(level, json.get("level").getAsInt(), id + " level");
            if (level < LEVELS.size()) {
                assertEquals("neromaps:" + LEVELS.get(level), json.get("upgrade_to").getAsString(), id);
            } else {
                assertFalse(json.has("upgrade_to"), id + " is the top level");
            }
        }
        assertFalse(Files.exists(resources().resolve("data/neromaps/nerocolonies/tending")),
                "the Survey Office needs no tending file: nothing in it is fed or shares power");
    }

    @Test
    @DisplayName("every level has a full floor, fits NeroColonies' default limits, never shrinks and has a name")
    void shapeAndNames() throws IOException {
        JsonObject lang = read(resources().resolve("assets/neromaps/lang/en_us.json"));
        Map<String, JsonObject> all = blueprints();
        int width = 0;
        int depth = 0;
        int bill = 0;
        for (String id : LEVELS) {
            JsonObject json = all.get(id);
            assertNotNull(json, id);
            String name = json.get("name").getAsString();
            assertEquals("blueprint.neromaps." + id, name);
            assertTrue(lang.has(name), "en_us has no " + name);
            JsonObject palette = json.getAsJsonObject("palette");
            JsonArray layers = json.getAsJsonArray("layers");
            assertTrue(layers.size() <= 40, id + " is " + layers.size() + " high");
            JsonArray floor = layers.get(0).getAsJsonArray();
            assertTrue(floor.size() <= 32, id + " is " + floor.size() + " deep");
            for (JsonElement row : floor) {
                String cells = row.getAsString();
                assertTrue(cells.length() <= 32, id + " is " + cells.length() + " wide");
                for (char c : cells.toCharArray()) {
                    String key = String.valueOf(c);
                    assertTrue(palette.has(key) && !AIR.contains(blockId(palette.get(key).getAsString())),
                            id + " has a hole in its floor");
                }
            }
            assertTrue(width(json) >= width && depth(json) >= depth, id + " shrinks");
            width = width(json);
            depth = depth(json);
            int total = 0;
            for (JsonElement material : json.getAsJsonArray("materials")) {
                total += material.getAsJsonObject().get("count").getAsInt();
            }
            assertTrue(total > bill, id + "'s bill does not rise");
            bill = total;
        }
    }

    @Test
    @DisplayName("each level adds fittings and keeps the ones below in place")
    void fittingsGrowAndStay() throws IOException {
        Map<String, JsonObject> all = blueprints();
        JsonObject top = all.get(LEVELS.get(LEVELS.size() - 1));
        int plotWidth = width(top);
        int plotDepth = depth(top);
        for (int i = 0; i < LEVELS.size(); i++) {
            JsonObject level = all.get(LEVELS.get(i));
            String id = LEVELS.get(i);
            assertEquals(COUNTS[i], count(level, FITTINGS), id + " fittings");
            for (int j = i + 1; j < LEVELS.size(); j++) {
                Set<String> lower = fittedCells(level, plotWidth, plotDepth);
                Set<String> upper = fittedCells(all.get(LEVELS.get(j)), plotWidth, plotDepth);
                assertTrue(upper.containsAll(lower), id + "'s fittings move in " + LEVELS.get(j));
            }
        }
    }

    @Test
    @DisplayName("the Wall Map array grows 1, 2, 6 panels, all facing into the room, framed as one array")
    void wallMapArray() throws IOException {
        Map<String, JsonObject> all = blueprints();
        for (int i = 0; i < LEVELS.size(); i++) {
            String id = LEVELS.get(i);
            Map<String, String> g = grid(all.get(id));
            assertEquals(PANELS[i], count(all.get(id), Set.of("neromaps:wall_map")), id + " panels");
            assertEquals(i == 2 ? 1 : 0, count(all.get(id), Set.of("neromaps:planet_globe")), id + " globes");
            assertEquals(1, count(all.get(id), Set.of("neromaps:cartography_desk")), id + " desks");
            for (Map.Entry<String, String> cell : g.entrySet()) {
                if (!"neromaps:wall_map".equals(blockId(cell.getValue()))) {
                    continue;
                }
                String state = cell.getValue();
                assertTrue(state.contains("facing=south") && state.contains("lit=false"), id + " " + state);
                String[] c = cell.getKey().split(",");
                int x = Integer.parseInt(c[0]);
                int y = Integer.parseInt(c[1]);
                int z = Integer.parseInt(c[2]);
                int want = (panel(g, x, y + 1, z) ? 1 : 0) | (panel(g, x + 1, y, z) ? 2 : 0)
                        | (panel(g, x, y - 1, z) ? 4 : 0) | (panel(g, x - 1, y, z) ? 8 : 0);
                assertTrue(state.contains("mask=" + want + ",") || state.contains("mask=" + want + "]"),
                        id + " panel at " + cell.getKey() + " is " + state + ", its neighbours say mask " + want);
            }
        }
    }

    private static boolean panel(Map<String, String> g, int x, int y, int z) {
        String s = g.get(x + "," + y + "," + z);
        return s != null && "neromaps:wall_map".equals(blockId(s));
    }
}

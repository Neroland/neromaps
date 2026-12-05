package za.co.neroland.neromaps.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

import org.junit.jupiter.api.Test;

/** The measured map: chunks only, the radius, the caps, the schema-1 to schema-2 read, erasure and export. */
class MeasuredMapTest {

    static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    static final String RAD = "neropower:radiation";
    static final String OW = "minecraft:overworld";

    @Test
    void markAppliesTheRadiusAndClampsIt() {
        MeasuredMap m = new MeasuredMap();
        assertTrue(m.mark(RAD, OW, 10, -10, 1));
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                assertTrue(m.isMeasured(RAD, OW, 10 + dx, -10 + dz));
            }
        }
        assertFalse(m.isMeasured(RAD, OW, 12, -10));
        assertFalse(m.isMeasured(RAD, "minecraft:the_nether", 10, -10), "per dimension");
        assertFalse(m.isMeasured("nerotech:pollution", OW, 10, -10), "per field");
        assertFalse(m.mark(RAD, OW, 10, -10, 0), "nothing new");
        MeasuredMap wide = new MeasuredMap();
        wide.mark(RAD, OW, 0, 0, 99);
        assertTrue(wide.isMeasured(RAD, OW, 8, 8));
        assertFalse(wide.isMeasured(RAD, OW, 9, 0), "radius clamped to 8");
        assertFalse(new MeasuredMap().mark("no-namespace", OW, 0, 0, 0), "a field id is namespaced");
    }

    @Test
    void atMostSixteenFieldsPerPlayer() {
        MeasuredMap m = new MeasuredMap();
        for (int i = 0; i < MeasuredMap.MAX_FIELDS; i++) {
            assertTrue(m.mark("mod:f" + i, OW, 0, 0, 0));
        }
        assertFalse(m.mark("mod:one_too_many", OW, 0, 0, 0));
        assertEquals(MeasuredMap.MAX_FIELDS, m.size());
        assertTrue(m.mark("mod:f3", OW, 5, 5, 0), "a known field still records");
    }

    @Test
    void storeRoundTripsAndReadsSchemaOneData() {
        MapPlayerState s = new MapPlayerState();
        assertTrue(s.markMeasured(A, RAD, OW, 3, 4, 2));
        Tag t = MapPlayerState.CODEC.encodeStart(NbtOps.INSTANCE, s).getOrThrow();
        MapPlayerState r = MapPlayerState.CODEC.parse(NbtOps.INSTANCE, t).getOrThrow();
        assertEquals(2, r.loadedVersion());
        assertTrue(r.find(A).orElseThrow().measured().isMeasured(RAD, OW, 5, 6));
        // a NeroMaps 0.x file: version 1, no "measured" anywhere
        JsonObject v1 = JsonParser.parseString("{\"version\":1,\"players\":{\"" + A + "\":{\"waypoints\":[],"
                + "\"deathWaypoints\":false}}}").getAsJsonObject();
        MapPlayerState old = MapPlayerState.CODEC.parse(JsonOps.INSTANCE, v1).getOrThrow();
        assertEquals(1, old.loadedVersion());
        PlayerRecord rec = old.find(A).orElseThrow();
        assertTrue(rec.measured().isEmpty());
        assertFalse(rec.deathWaypoints());
        // and it saves as version 2
        JsonObject saved = MapPlayerState.CODEC.encodeStart(JsonOps.INSTANCE, old).getOrThrow().getAsJsonObject();
        assertEquals(MapPlayerState.SAVE_VERSION, saved.get("version").getAsInt());
    }

    @Test
    void erasureTakesTheMeasuredMapAndExportShowsIt() {
        MapPlayerState s = new MapPlayerState();
        s.markMeasured(A, RAD, OW, 0, 0, 0);
        s.markMeasured(B, RAD, OW, 0, 0, 0);
        JsonObject full = PlayerExport.build(s, A);
        assertTrue(full.getAsJsonObject("record").has("measured"));
        JsonObject summary = CoreExport.summary(s, A);
        assertEquals(1L, summary.getAsJsonObject("measuredChunksByFieldAndDimension").getAsJsonObject(RAD)
                .get(OW).getAsLong());
        s.erase(A);
        assertTrue(s.find(A).isEmpty());
        assertTrue(s.find(B).orElseThrow().measured().isMeasured(RAD, OW, 0, 0), "a bystander keeps theirs");
        assertEquals(null, CoreExport.summary(s, A));
    }

    @Test
    void recordsReadWithoutAMeasuredMapNeverShareOne() {
        JsonObject v1 = JsonParser.parseString("{\"version\":1,\"players\":{\"" + A + "\":{\"deathWaypoints\":false},"
                + "\"" + B + "\":{\"deathWaypoints\":false}}}").getAsJsonObject();
        MapPlayerState s = MapPlayerState.CODEC.parse(JsonOps.INSTANCE, v1).getOrThrow();
        s.markMeasured(A, RAD, OW, 0, 0, 0);
        s.markExplored(A, OW, 0, 0, 4096);
        assertFalse(s.find(B).orElseThrow().measured().isMeasured(RAD, OW, 0, 0));
        assertFalse(s.find(B).orElseThrow().explored().isExplored(OW, 0, 0));
    }

    @Test
    void aRefusedReadingLeavesNoEmptyRecord() {
        MapPlayerState s = new MapPlayerState();
        assertFalse(s.markMeasured(A, "bad", OW, 0, 0, 0));
        assertTrue(s.find(A).isEmpty());
    }
}

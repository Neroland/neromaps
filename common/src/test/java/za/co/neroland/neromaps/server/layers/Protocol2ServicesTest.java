package za.co.neroland.neromaps.server.layers;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.google.gson.JsonObject;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import org.junit.jupiter.api.Test;

import za.co.neroland.nerolandcore.link.LinkActionResult;
import za.co.neroland.nerolandcore.map.MapArea;
import za.co.neroland.nerolandcore.map.MapAreaStyle;
import za.co.neroland.nerolandcore.map.MapBody;
import za.co.neroland.nerolandcore.map.MapBodyLink;
import za.co.neroland.nerolandcore.map.MapCard;
import za.co.neroland.nerolandcore.map.MapFlow;
import za.co.neroland.nerolandcore.map.MapLine;
import za.co.neroland.nerolandcore.map.MapMarker;
import za.co.neroland.nerolandcore.map.MapSystem;

import za.co.neroland.neromaps.fog.Visibility;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.store.MapPlayerState;

/** The pure halves of fields, cards, alerts, ranges and the system chart. */
class Protocol2ServicesTest {

    static final ResourceKey<Level> OW = ResourceKey.create(Registries.DIMENSION,
            Identifier.fromNamespaceAndPath("minecraft", "overworld"));
    static final Identifier DUCTS = Identifier.fromNamespaceAndPath("nerologistics", "ducts");
    static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    // --- fields ---------------------------------------------------------------------------------------------

    @Test
    void fieldCutKeepsOnlyVisibleChunks() {
        MapPlayerState s = new MapPlayerState();
        s.markExplored(A, "minecraft:overworld", 1, 1, 4096);
        Visibility v = Visibility.of(s, A, "minecraft:overworld", false);
        int[] xs = {0, 1, 2};
        int[] zs = {0, 1, 2};
        float[] vals = {5f, 6f, 7f};
        FieldCut.Cut c = FieldCut.cut(xs, zs, vals, v::chunk, null, 4096, false);
        assertEquals(1, c.chunks().length, "only the explored chunk");
        assertEquals(1, Payloads.FieldData.chunkX(c.chunks()[0]));
        assertArrayEquals(new float[] {6f}, c.values());
        FieldCut.Cut pub = FieldCut.cut(xs, zs, vals, Visibility.of(s, A, "minecraft:overworld", true)::chunk, null,
                4096, false);
        assertEquals(3, pub.chunks().length, "a public map shows all");
    }

    @Test
    void measuredOnlyFieldsAreCutToTheViewersOwnReadings() {
        MapPlayerState s = new MapPlayerState();
        s.markMeasured(A, "neropower:radiation", "minecraft:overworld", 2, 2, 0);
        Visibility all = Visibility.of(s, A, "minecraft:overworld", true);
        FieldCut.ChunkTest measured = (x, z) -> s.find(A).orElseThrow().measured()
                .isMeasured("neropower:radiation", "minecraft:overworld", x, z);
        FieldCut.Cut c = FieldCut.cut(new int[] {0, 2}, new int[] {0, 2}, new float[] {1f, 2f}, all::chunk, measured,
                4096, false);
        assertEquals(1, c.chunks().length, "even a public map hides what the viewer did not measure");
        assertEquals(2, Payloads.FieldData.chunkX(c.chunks()[0]));
    }

    @Test
    void fieldsPublicLiftsOnlyTheMeasuredCut() {
        assertTrue(FieldCut.measuredCut(true, false), "measured-only, policy off: cut to own readings");
        assertFalse(FieldCut.measuredCut(true, true), "fieldsPublic shows a measured-only field wherever fog allows");
        assertFalse(FieldCut.measuredCut(false, false), "an ordinary field is never cut to readings");
        assertFalse(FieldCut.measuredCut(false, true));
        // with the measured cut lifted the fog still applies
        MapPlayerState s = new MapPlayerState();
        s.markExplored(A, "minecraft:overworld", 1, 1, 4096);
        Visibility own = Visibility.of(s, A, "minecraft:overworld", false);
        FieldCut.Cut c = FieldCut.cut(new int[] {1, 5}, new int[] {1, 5}, new float[] {1f, 2f}, own::chunk, null,
                4096, false);
        assertEquals(1, c.chunks().length, "fog of war still hides unexplored chunks");
    }

    @Test
    void fieldCutDropsNonFiniteValuesAndHonoursTheCap() {
        FieldCut.Cut c = FieldCut.cut(new int[] {0, 1, 2, 3}, new int[] {0, 0, 0, 0},
                new float[] {Float.NaN, 1f, 2f, 3f}, (x, z) -> true, null, 2, false);
        assertEquals(2, c.chunks().length);
        assertTrue(c.truncated());
        assertFalse(FieldCut.cut(new int[0], new int[0], new float[0], (x, z) -> true, null, 2, false).truncated());
    }

    @Test
    void fieldBoundsAreClampedAboutTheirCentre() {
        int[] b = FieldService.clamp(10_000, -5_000, -10_000, 5_000);
        assertTrue(b[2] - b[0] <= FieldService.MAX_SPAN_BLOCKS);
        assertTrue(b[3] - b[1] <= FieldService.MAX_SPAN_BLOCKS);
        assertTrue(b[0] <= 0 && b[2] >= 0, "about the centre");
        assertArrayEquals(new int[] {0, 0, 100, 100}, FieldService.clamp(100, 100, 0, 0), "small bounds untouched");
        int[] extreme = FieldService.clamp(Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
        assertTrue((long) extreme[2] - extreme[0] <= FieldService.MAX_SPAN_BLOCKS);
    }

    // --- cards ----------------------------------------------------------------------------------------------

    @Test
    void cardsAreFoundOnlyForMarkersSentWithOneAndOnlyListedActionsRun() {
        MapCard card = new MapCard("nerologistics", "controllers", Map.of("pos", "1_2_3"), List.of("toggle"));
        Map<String, MapCard> sent = new HashMap<>();
        sent.put("nerologistics:controllers|c1", card);
        assertSame(card, CardService.find(sent, "nerologistics:controllers", "c1"));
        assertNull(CardService.find(sent, "nerologistics:controllers", "c2"), "an unknown marker has no card");
        assertNull(CardService.find(sent, "nerologistics:other", "c1"), "nor one on another layer");
        assertTrue(CardService.allows(card, "toggle"));
        assertFalse(CardService.allows(card, "delete"), "an action the card does not list never runs");
        assertFalse(CardService.allows(null, "toggle"));
    }

    @Test
    void theCardFlagCarriesActionsButNeverTheModuleSectionOrParameters() {
        MapCard card = new MapCard("nerologistics", "controllers", Map.of("pos", "secret_1_2_3"),
                List.of("toggle"));
        MapMarker m = MapMarker.builder("c1", DUCTS, OW, 1, 64, 2).card(card).build();
        Payloads.LayerItem on = LayerItems.of(m, null, true);
        assertTrue(on.card());
        assertEquals(List.of("toggle"), on.cardActions());
        assertFalse(on.toString().contains("secret") || on.label().contains("secret"));
        Payloads.LayerItem off = LayerItems.of(m, null, false);
        assertFalse(off.card(), "markerCards off: no flag");
        assertTrue(off.cardActions().isEmpty());
    }

    @Test
    void cardAnswersAreCappedAndActionResultsBecomeNotices() {
        JsonObject small = new JsonObject();
        small.addProperty("name", "Main");
        assertTrue(CardService.answer("l", "m", small).ok());
        JsonObject big = new JsonObject();
        big.addProperty("blob", "x".repeat(Payloads.MAX_CARD_BYTES));
        Payloads.CardAnswer tooBig = CardService.answer("l", "m", big);
        assertFalse(tooBig.ok());
        assertEquals("neromaps.card.too_large", tooBig.errorKey());
        assertEquals("neromaps.card.unavailable", CardService.answer("l", "m", null).errorKey());
        assertEquals(Payloads.CardResult.DONE,
                CardService.result("l", "m", "toggle", LinkActionResult.ok(new JsonObject())).status());
        Payloads.CardResult n = CardService.result("l", "m", "toggle",
                LinkActionResult.error(LinkActionResult.Error.NOT_OWNER, "a message the module wrote"));
        assertEquals(Payloads.CardResult.REFUSED, n.status());
        assertEquals("neromaps.card.error.not_owner", n.reasonKey());
        assertFalse(n.toString().contains("module wrote"), "the module's own message never travels");
        Payloads.CardResult none = CardService.result("l", "m", "toggle", null);
        assertEquals(Payloads.CardResult.UNAVAILABLE, none.status());
        assertEquals("", none.reasonKey());
    }

    @Test
    void aCardIsAnsweredOnlyForWhatTheMarkerAndTheModuleBothDeclare() {
        MapCard card = new MapCard("nerologistics", "controllers", Map.of(), List.of("toggle"));
        assertTrue(CardService.sectionDeclared(Set.of("controllers", "nearby"), card));
        assertFalse(CardService.sectionDeclared(Set.of("nearby"), card), "a section the module does not list");
        assertFalse(CardService.sectionDeclared(null, card));
        assertFalse(CardService.sectionDeclared(Set.of("controllers"), null), "no card was sent for this marker");
        assertTrue(CardService.actionDeclared(Set.of("toggle", "rename"), card, "toggle"));
        assertFalse(CardService.actionDeclared(Set.of("rename"), card, "toggle"), "the handler must declare it too");
        assertFalse(CardService.actionDeclared(Set.of("toggle", "rename"), card, "rename"),
                "an action the module offers but the card does not list never runs");
        assertFalse(CardService.actionDeclared(Set.of("toggle"), null, "toggle"));
        assertFalse(CardService.actionDeclared(Set.of("toggle"), card, null));
    }

    // --- lines, bands ---------------------------------------------------------------------------------------

    @Test
    void linesAndHeightBandsConvert() {
        MapLine line = MapLine.builder("d1", DUCTS, OW).point(0, 0).point(32, 0).point(32, 16).directed(true)
                .flow(MapFlow.STALLED).build();
        Payloads.LayerItem i = LayerItems.of(line);
        assertEquals(Payloads.LayerItem.LINE, i.shape());
        assertArrayEquals(new int[] {0, 0, 32, 0, 32, 16}, i.coords());
        assertTrue(i.directed());
        assertEquals(MapFlow.STALLED.ordinal(), i.flow());
        MapArea banded = new MapArea.Rect("r", DUCTS, OW, MapAreaStyle.of(1, 2), 0, 0, 10, 10).withHeight(-5, 30);
        Payloads.LayerItem a = LayerItems.of(banded);
        assertTrue(a.hasHeight());
        assertEquals(-5, a.minY());
        assertEquals(30, a.maxY());
        assertFalse(LayerItems.of(new MapArea.Rect("r", DUCTS, OW, MapAreaStyle.of(1, 2), 0, 0, 1, 1)).hasHeight());
    }

    // --- alerts, system -------------------------------------------------------------------------------------

    @Test
    void alertsGoOnlyToAnOnlineProtocolTwoPlayerWithThePolicyOn() {
        assertTrue(AlertService.sends(true, true, 2));
        assertFalse(AlertService.sends(false, true, 2), "policy off: nothing is sent");
        assertFalse(AlertService.sends(true, false, 2), "offline: dropped, never queued");
        assertFalse(AlertService.sends(true, true, 1), "an old client gets nothing");
    }

    @Test
    void systemChartsMergeDedupeAndDropDanglingLinks() {
        Identifier sun = Identifier.fromNamespaceAndPath("nerospace", "sun");
        Identifier luna = Identifier.fromNamespaceAndPath("nerospace", "luna");
        Identifier station = Identifier.fromNamespaceAndPath("nerospace", "station_1");
        Identifier ghost = Identifier.fromNamespaceAndPath("nerospace", "ghost");
        Identifier icon = Identifier.fromNamespaceAndPath("nerospace", "planet");
        MapSystem one = new MapSystem(List.of(new MapBody(sun, null, null, 0, 16, MapBody.Kind.STAR, icon, null, true),
                new MapBody(luna, OW, sun, 2, 4, MapBody.Kind.MOON, icon, null, false)),
                List.of(MapBodyLink.of("r1", sun, luna), MapBodyLink.of("r2", sun, ghost)));
        MapSystem two = new MapSystem(List.of(new MapBody(luna, null, null, 9, 9, MapBody.Kind.MOON, icon, null,
                true), new MapBody(station, null, luna, 1, 1, MapBody.Kind.STATION, icon, null, true)),
                List.of(MapBodyLink.of("r1", luna, station)));
        Payloads.SystemChart c = SystemService.merge(List.of(one, two));
        assertEquals(3, c.bodies().size(), "luna once");
        assertEquals(2, c.links().size(), "the link to an unknown body is dropped; same id from two mods kept");
        assertEquals("", c.bodies().get(0).dimension());
        assertEquals("nerospace:sun", c.bodies().get(1).parent());
    }
}

package za.co.neroland.neromaps.network;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.Unpooled;

import net.minecraft.network.FriendlyByteBuf;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.policy.PolicySnapshot;

/** The NeroMaps 1.0 (protocol 2) payloads: round trips, caps, and the protocol-1 forms left unchanged. */
class Protocol2PayloadTest {

    static final Payloads.Label L = new Payloads.Label("map.duct", false, List.of("3"));

    static Payloads.LayerItem line() {
        return new Payloads.LayerItem("nerologistics:ducts", "d1", Payloads.LayerItem.LINE, 5, 0, 5, "", "map.duct",
                false, List.of(), 0xFF00FFFF, 0, 0, new int[] {0, 0, 10, 0, 10, 10}, "", false, 0, 0, true, 2, false,
                List.of());
    }

    static Payloads.LayerItem cardMarker() {
        return new Payloads.LayerItem("nerologistics:controllers", "c1", Payloads.LayerItem.MARKER, 1, 64, 2,
                "nerologistics:controller", "", false, List.of(), 0, 0, 0, new int[0], "", false, 0, 0, false, 0, true,
                List.of("toggle", "rename"));
    }

    static Payloads.LayerItem bandedArea() {
        return new Payloads.LayerItem("neroruins:sites", "s1", 1, 5, 0, 5, "", "", false, List.of(), 0, 1, 2,
                new int[] {0, 0, 10, 10}, "", true, -20, 40, false, 0, false, List.of());
    }

    @Test
    void layerDeltaV2CarriesLinesHeightBandsAndCardFlags() {
        Payloads.LayerDeltaV2 d = new Payloads.LayerDeltaV2("minecraft:overworld", true,
                List.of(line(), cardMarker(), bandedArea()), List.of("a|b"));
        Payloads.LayerDeltaV2 back = PayloadCodecTest.trip(Payloads.LayerDeltaV2.STREAM_CODEC, d);
        assertEquals(d, back);
        assertTrue(back.upserts().get(0).directed());
        assertEquals(2, back.upserts().get(0).flow());
        assertEquals(List.of("toggle", "rename"), back.upserts().get(1).cardActions());
        assertEquals(-20, back.upserts().get(2).minY());
        assertEquals(40, back.upserts().get(2).maxY());
        assertEquals(d.asDelta(), back.asDelta());
    }

    @Test
    void protocolOneDeltaDropsLinesAndKeepsItsWireForm() {
        Payloads.LayerDelta d = new Payloads.LayerDelta("minecraft:overworld", false,
                List.of(line(), cardMarker(), bandedArea()), List.of());
        Payloads.LayerDelta legacy = d.legacy();
        assertEquals(2, legacy.upserts().size(), "a protocol-1 client is never sent a line");
        Payloads.LayerDelta back = PayloadCodecTest.trip(Payloads.LayerDelta.STREAM_CODEC, legacy);
        // the protocol-1 wire carries no band, flow or card: those come back as off
        assertFalse(back.upserts().get(0).card());
        assertFalse(back.upserts().get(1).hasHeight());
        // and an old-style item writes exactly the bytes it always did
        Payloads.LayerItem old = new Payloads.LayerItem("a:b", "x", 0, 1, 2, 3, "", "", false, List.of(), 0, 0, 0,
                new int[0], "");
        FriendlyByteBuf one = new FriendlyByteBuf(Unpooled.buffer());
        Payloads.LayerItem.write(one, old);
        FriendlyByteBuf ext = new FriendlyByteBuf(Unpooled.buffer());
        Payloads.LayerItem.writeExt(ext, old);
        assertEquals(one.readableBytes() + 2, ext.readableBytes(), "the extension is a flags byte and a flow byte");
    }

    @Test
    void protocolOneReaderRefusesNoShapeAboveFourButClampsIt() {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        Payloads.LayerItem.write(b, line());
        assertEquals(4, Payloads.LayerItem.read(b).shape(), "a protocol-1 reader never sees shape 5");
    }

    @Test
    void fieldPayloadsRoundTripAndAreCapped() {
        Payloads.FieldCatalogue cat = new Payloads.FieldCatalogue(List.of(new Payloads.FieldInfo("nerotech:pollution",
                "map.nerotech.pollution", "unit.nerotech.ppm", 0f, 100f, 1, false, 1), new Payloads.FieldInfo(
                "neropower:radiation", "map.neropower.radiation", "", 0f, 10f, 2, true, 2)));
        assertEquals(cat, PayloadCodecTest.trip(Payloads.FieldCatalogue.STREAM_CODEC, cat));
        Payloads.FieldData fd = new Payloads.FieldData(7, "nerotech:pollution", "minecraft:overworld",
                new long[] {Payloads.FieldData.pack(-3, 4), Payloads.FieldData.pack(5, -6)}, new float[] {1.5f, 99f},
                true);
        Payloads.FieldData back = PayloadCodecTest.trip(Payloads.FieldData.STREAM_CODEC, fd);
        assertEquals(fd, back);
        assertEquals(-3, Payloads.FieldData.chunkX(back.chunks()[0]));
        assertEquals(4, Payloads.FieldData.chunkZ(back.chunks()[0]));
        assertEquals(-6, Payloads.FieldData.chunkZ(back.chunks()[1]));
        // a hostile length is refused before any allocation
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeVarInt(1);
        Wire.string(b, "a:b");
        Wire.string(b, "minecraft:overworld");
        b.writeVarInt(Payloads.MAX_FIELD_CHUNKS + 1);
        assertThrows(IllegalArgumentException.class, () -> Payloads.FieldData.STREAM_CODEC.decode(b));
        // the writer never sends more than the cap
        long[] many = new long[Payloads.MAX_FIELD_CHUNKS + 10];
        float[] vals = new float[many.length];
        FriendlyByteBuf w = new FriendlyByteBuf(Unpooled.buffer());
        Payloads.FieldData.STREAM_CODEC.encode(w, new Payloads.FieldData(1, "a:b", "d", many, vals, false));
        assertEquals(Payloads.MAX_FIELD_CHUNKS, Payloads.FieldData.STREAM_CODEC.decode(w).chunks().length);
        Payloads.FieldRequest fr = new Payloads.FieldRequest(3, "nerotech:pollution", "minecraft:overworld", -100,
                -200, 300, 400);
        assertEquals(fr, PayloadCodecTest.trip(Payloads.FieldRequest.STREAM_CODEC, fr));
    }

    @Test
    void rangesSystemAlertsAndCardsRoundTrip() {
        Payloads.Ranges r = new Payloads.Ranges(List.of(new Payloads.RangeInfo("nerospace:oxygen",
                "nerospace:luna", 900, 200, "nerospace:oxygen", L, 0xFF00AAFF, new int[] {10, 20, -5, 6})));
        assertEquals(r, PayloadCodecTest.trip(Payloads.Ranges.STREAM_CODEC, r));
        Payloads.SystemChart sc = new Payloads.SystemChart(List.of(
                new Payloads.Body("nerospace:sun", "", "", 0, 16, 0, "nerospace:sun", L, true),
                new Payloads.Body("nerospace:luna", "nerospace:luna", "nerospace:sun", 3, 4, 2, "nerospace:moon",
                        Payloads.Label.NONE, false)),
                List.of(new Payloads.BodyLink("route/1", "nerospace:sun", "nerospace:luna", 1, true, L, 0)));
        assertEquals(sc, PayloadCodecTest.trip(Payloads.SystemChart.STREAM_CODEC, sc));
        Payloads.LocatedAlert a = new Payloads.LocatedAlert(false, "duct/1", "nerologistics", 2,
                "minecraft:overworld", 1, 64, -9, "", L, 30);
        assertEquals(a, PayloadCodecTest.trip(Payloads.LocatedAlert.STREAM_CODEC, a));
        Payloads.LocatedAlert c = Payloads.LocatedAlert.cleared("nerologistics", "duct/1");
        assertEquals(c, PayloadCodecTest.trip(Payloads.LocatedAlert.STREAM_CODEC, c));
        assertEquals(a.key(), c.key());
        Payloads.CardAnswer ok = new Payloads.CardAnswer("l:a", "m", true, "{\"x\":1}", "");
        assertEquals(ok, PayloadCodecTest.trip(Payloads.CardAnswer.STREAM_CODEC, ok));
        StringBuilder big = new StringBuilder();
        while (big.length() <= Payloads.MAX_CARD_BYTES) {
            big.append("0123456789");
        }
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        assertThrows(IllegalArgumentException.class, () -> Payloads.CardAnswer.STREAM_CODEC.encode(b,
                new Payloads.CardAnswer("l:a", "m", true, big.toString(), "")), "never cut: refused");
        assertEquals(new Payloads.ClientHello(2), PayloadCodecTest.trip(Payloads.ClientHello.STREAM_CODEC,
                new Payloads.ClientHello(2)));
        assertEquals(new Payloads.SystemRequest(4), PayloadCodecTest.trip(Payloads.SystemRequest.STREAM_CODEC,
                new Payloads.SystemRequest(4)));
        assertEquals(new Payloads.CardRequest("l:a", "m"), PayloadCodecTest.trip(Payloads.CardRequest.STREAM_CODEC,
                new Payloads.CardRequest("l:a", "m")));
        assertEquals(new Payloads.CardAction("l:a", "m", "toggle"), PayloadCodecTest.trip(
                Payloads.CardAction.STREAM_CODEC, new Payloads.CardAction("l:a", "m", "toggle")));
    }

    @Test
    void listCapsHoldOnTheWire() {
        List<Payloads.RangeInfo> many = new ArrayList<>();
        for (int i = 0; i < Payloads.MAX_RANGES + 5; i++) {
            many.add(new Payloads.RangeInfo("a:r" + i, "d", 1, 0, "", Payloads.Label.NONE, 0, new int[0]));
        }
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        Payloads.Ranges.STREAM_CODEC.encode(b, new Payloads.Ranges(many));
        assertTrue(Payloads.Ranges.STREAM_CODEC.decode(b).ranges().size() <= Payloads.MAX_RANGES);
        Payloads.LayerItem tooManyActions = new Payloads.LayerItem("a:b", "x", 0, 0, 0, 0, "", "", false, List.of(),
                0, 0, 0, new int[0], "", false, 0, 0, false, 9, true, List.of("a", "b", "c", "d", "e"));
        assertEquals(Payloads.MAX_FLOW, tooManyActions.flow(), "flow is clamped");
        FriendlyByteBuf c = new FriendlyByteBuf(Unpooled.buffer());
        Payloads.LayerItem.writeExt(c, tooManyActions);
        assertTrue(Payloads.LayerItem.readExt(c).cardActions().size() <= Payloads.MAX_CARD_ACTIONS);
    }

    @Test
    void policyCarriesTheFiveNewFlagsAndTheOldConstructorTurnsThemOff() {
        PolicySnapshot on = new PolicySnapshot(2, true, true, true, true, true, true, true, true, true, 10, false, 8,
                true, true, true, false, true, false, true);
        Payloads.Hello h = PayloadCodecTest.trip(Payloads.Hello.STREAM_CODEC, new Payloads.Hello("w", on,
                Payloads.Hello.PROTOCOL));
        assertEquals(on, h.policy());
        assertEquals(Payloads.Hello.PROTOCOL, h.protocol());
        PolicySnapshot old = new PolicySnapshot(2, true, true, true, true, true, true, true, true, true, 10, false,
                8, true, true);
        assertFalse(old.fields() || old.ranges() || old.systemChart() || old.locatedAlerts() || old.markerCards());
        assertTrue(old.flags() < (1 << 12), "a protocol-1 policy sets no protocol-2 bit");
        for (int bit = 12; bit <= 16; bit++) {
            assertEquals(1 << bit, PolicySnapshot.of(1, 1 << bit, 10, 8).flags());
        }
        assertFalse(PolicySnapshot.CLIENT_ONLY.markerCards());
        assertTrue(on.allows(PolicySnapshot.Feature.FIELDS));
        assertFalse(on.allows(PolicySnapshot.Feature.RANGES));
        assertEquals("gui.neromaps.locked.marker_cards", PolicySnapshot.Feature.MARKER_CARDS.lockKey());
    }

    @Test
    void labelArgsAreCapped() {
        Payloads.Label many = new Payloads.Label("k", false, List.of("1", "2", "3", "4", "5", "6"));
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        Payloads.Label.write(b, many);
        assertTrue(Payloads.Label.read(b).args().size() <= Payloads.MAX_LABEL_ARGS);
        assertArrayEquals(new int[0], new Payloads.RangeInfo("a:b", "d", 1, 0, "", L, 0, new int[0]).safe());
    }
}

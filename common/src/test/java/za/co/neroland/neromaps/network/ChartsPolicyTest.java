package za.co.neroland.neromaps.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;

import net.minecraft.network.FriendlyByteBuf;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.policy.PolicySnapshot;

/** The {@code charts} policy (wire bit 21) and the desk's chart-mark payload. */
class ChartsPolicyTest {

    @Test
    void chartsIsPolicyBitTwentyOne() {
        PolicySnapshot on = PolicySnapshot.of(1, 1 << 21, 10, 8);
        assertTrue(on.charts());
        assertEquals(1 << 21, on.flags());
        assertTrue(on.allows(PolicySnapshot.Feature.CHARTS));
        assertFalse(on.fieldsPublic(), "bit 21 is not bit 20");
        assertFalse(PolicySnapshot.of(1, 1 << 20, 10, 8).charts());
        assertFalse(PolicySnapshot.CLIENT_ONLY.charts());
        assertEquals("gui.neromaps.locked.charts", PolicySnapshot.Feature.CHARTS.lockKey());
    }

    @Test
    void anOlderServerNeverSendsTheBit() {
        PolicySnapshot older = new PolicySnapshot(2, true, true, true, true, true, true, true, true, true, 10, false,
                8, true, true, true, true, true, true, true, true, true, true, true);
        assertTrue(older.fieldsPublic());
        assertFalse(older.charts());
        assertFalse(PolicySnapshot.of(1, older.flags(), 10, 8).charts());
    }

    @Test
    void theBitCrossesTheWire() {
        PolicySnapshot on = PolicySnapshot.of(1, (1 << 21) | (1 << 12), 10, 8);
        Payloads.Hello h = PayloadCodecTest.trip(Payloads.Hello.STREAM_CODEC, new Payloads.Hello("w", on,
                Payloads.Hello.PROTOCOL));
        assertTrue(h.policy().charts());
        assertEquals(on.flags(), h.policy().flags());
    }

    @Test
    void deskChartMarkRoundTripsAndClampsHostileIds() {
        Payloads.DeskChartMark m = new Payloads.DeskChartMark(42);
        assertEquals(m, PayloadCodecTest.trip(Payloads.DeskChartMark.STREAM_CODEC, m));
        Payloads.DeskChartMark none = new Payloads.DeskChartMark(Payloads.DeskChartMark.NONE);
        assertEquals(none, PayloadCodecTest.trip(Payloads.DeskChartMark.STREAM_CODEC, none));
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeVarInt(-999);
        assertEquals(Payloads.DeskChartMark.NONE, Payloads.DeskChartMark.STREAM_CODEC.decode(b).waypointId());
    }
}

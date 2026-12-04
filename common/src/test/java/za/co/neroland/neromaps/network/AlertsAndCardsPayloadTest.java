package za.co.neroland.neromaps.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;

import net.minecraft.network.FriendlyByteBuf;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.policy.PolicySnapshot;

/** Pings and marker-card results: round trips, hostile input, and policy bit 19. */
class AlertsAndCardsPayloadTest {

    @Test
    void pingPayloadsRoundTrip() {
        Payloads.Ping p = new Payloads.Ping("minecraft:overworld", -120, 64, 3_000);
        assertEquals(p, PayloadCodecTest.trip(Payloads.Ping.STREAM_CODEC, p));
        Payloads.Pinged from = new Payloads.Pinged(7, "Alex", "minecraft:overworld", -120, 64, 3_000);
        assertEquals(from, PayloadCodecTest.trip(Payloads.Pinged.STREAM_CODEC, from));
        assertFalse(from.own());
        Payloads.Pinged own = new Payloads.Pinged(8, "", "minecraft:the_nether", 1, 2, 3);
        assertEquals(own, PayloadCodecTest.trip(Payloads.Pinged.STREAM_CODEC, own));
        assertTrue(own.own());
        assertEquals("", new Payloads.Ping(null, 0, 0, 0).dimension(), "null never reaches the wire");
    }

    @Test
    void cardResultsRoundTripAndAnUnknownStatusReadsAsUnavailable() {
        Payloads.CardResult done = new Payloads.CardResult("nerologistics:controllers", "c1", "toggle",
                Payloads.CardResult.DONE, "");
        assertEquals(done, PayloadCodecTest.trip(Payloads.CardResult.STREAM_CODEC, done));
        Payloads.CardResult refused = new Payloads.CardResult("l", "m", "a", Payloads.CardResult.REFUSED,
                "neromaps.card.error.not_owner");
        assertEquals(refused, PayloadCodecTest.trip(Payloads.CardResult.STREAM_CODEC, refused));
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        Wire.string(b, "l");
        Wire.string(b, "m");
        Wire.string(b, "a");
        b.writeByte(42);
        Wire.string(b, "");
        assertEquals(0, Payloads.CardResult.STREAM_CODEC.decode(b).status(),
                "an out-of-range status reads as the first value, never past the list");
    }

    @Test
    void pingsArePolicyBitNineteen() {
        PolicySnapshot on = PolicySnapshot.of(1, 1 << 19, 10, 8);
        assertTrue(on.pings());
        assertEquals(1 << 19, on.flags());
        assertTrue(on.allows(PolicySnapshot.Feature.PINGS));
        assertFalse(on.timelapse(), "bit 19 is not bit 18");
        assertFalse(PolicySnapshot.CLIENT_ONLY.pings(), "no server, no pings");
        PolicySnapshot older = new PolicySnapshot(2, true, true, true, true, true, true, true, true, true, 10, false,
                8, true, true, true, true, true, true, true, true, true);
        assertTrue(older.timelapse());
        assertFalse(older.pings(), "a server without the bit never relays pings");
        assertEquals("gui.neromaps.locked.pings", PolicySnapshot.Feature.PINGS.lockKey());
        Payloads.Hello h = PayloadCodecTest.trip(Payloads.Hello.STREAM_CODEC, new Payloads.Hello("w", on,
                Payloads.Hello.PROTOCOL));
        assertTrue(h.policy().pings());
    }
}

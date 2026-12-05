package za.co.neroland.neromaps.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.policy.PolicySnapshot;

/** The {@code fieldsPublic} policy: wire bit 20, off unless the server says so. */
class FieldsPublicPolicyTest {

    @Test
    void fieldsPublicIsPolicyBitTwenty() {
        PolicySnapshot on = PolicySnapshot.of(1, 1 << 20, 10, 8);
        assertTrue(on.fieldsPublic());
        assertEquals(1 << 20, on.flags());
        assertTrue(on.allows(PolicySnapshot.Feature.FIELDS_PUBLIC));
        assertFalse(on.pings(), "bit 20 is not bit 19");
        assertFalse(on.fields(), "public fields do not switch fields on by themselves");
        assertFalse(PolicySnapshot.CLIENT_ONLY.fieldsPublic());
        assertEquals("gui.neromaps.locked.fields_public", PolicySnapshot.Feature.FIELDS_PUBLIC.lockKey());
    }

    @Test
    void anOlderServerNeverSendsTheBit() {
        PolicySnapshot older = new PolicySnapshot(2, true, true, true, true, true, true, true, true, true, 10, false,
                8, true, true, true, true, true, true, true, true, true, true);
        assertTrue(older.pings());
        assertFalse(older.fieldsPublic());
        assertFalse(PolicySnapshot.of(1, older.flags(), 10, 8).fieldsPublic());
    }

    @Test
    void theBitCrossesTheWire() {
        PolicySnapshot on = PolicySnapshot.of(1, (1 << 20) | (1 << 12), 10, 8);
        Payloads.Hello h = PayloadCodecTest.trip(Payloads.Hello.STREAM_CODEC, new Payloads.Hello("w", on,
                Payloads.Hello.PROTOCOL));
        assertTrue(h.policy().fieldsPublic());
        assertEquals(on.flags(), h.policy().flags());
    }
}

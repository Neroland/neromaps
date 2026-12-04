package za.co.neroland.neromaps.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

import org.junit.jupiter.api.Test;

class PingRulesTest {

    private static final String OW = "minecraft:overworld";
    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);
    private static final UUID C = new UUID(0, 3);
    private static final UUID D = new UUID(0, 4);

    /** Live-position grants as "sharer>recipient" pairs. */
    private static BiPredicate<UUID, UUID> grants(String... pairs) {
        Set<String> set = new HashSet<>(List.of(pairs));
        return (from, to) -> set.contains(from.getLeastSignificantBits() + ">" + to.getLeastSignificantBits());
    }

    @Test
    void onlyMutualSharersWhoAreOnlineReceiveAPing() {
        // A and B share both ways; A shares with C but C does not share back; D shares with A only
        BiPredicate<UUID, UUID> g = grants("1>2", "2>1", "1>3", "4>1");
        assertEquals(List.of(B), PingRules.recipients(A, List.of(A, B, C, D), g, true));
        assertEquals(List.of(), PingRules.recipients(A, List.of(A, C, D), g, true), "B is offline");
        assertEquals(List.of(A), PingRules.recipients(B, List.of(A, B), g, true), "mutual works from either side");
        assertEquals(List.of(), PingRules.recipients(C, List.of(A, B, C, D), g, true), "one-way is not enough");
    }

    @Test
    void neverTheSenderAndNobodyWhilePolicyIsOff() {
        BiPredicate<UUID, UUID> everyone = (x, y) -> true;
        assertEquals(List.of(B, C), PingRules.recipients(A, List.of(A, B, C, B), everyone, true),
                "the sender is never a recipient, and nobody receives it twice");
        assertEquals(List.of(), PingRules.recipients(A, List.of(A, B, C), everyone, false), "policy off");
        assertEquals(List.of(), PingRules.recipients(null, List.of(A, B), everyone, true));
    }

    @Test
    void validationIsTheSendersOwnDimensionAndNearby() {
        assertEquals(PingRules.Check.OK, PingRules.check(true, false, OW, 100, 100, OW, 400, 64, 400, 0));
        assertEquals(PingRules.Check.POLICY_OFF, PingRules.check(false, false, OW, 0, 0, OW, 0, 64, 0, 0));
        assertEquals(PingRules.Check.SPECTATOR, PingRules.check(true, true, OW, 0, 0, OW, 0, 64, 0, 0));
        assertEquals(PingRules.Check.WRONG_DIMENSION,
                PingRules.check(true, false, OW, 0, 0, "minecraft:the_nether", 0, 64, 0, 0));
        assertEquals(PingRules.Check.WRONG_DIMENSION, PingRules.check(true, false, null, 0, 0, OW, 0, 64, 0, 0));
        // exactly 512 blocks is allowed, one further is not
        assertEquals(PingRules.Check.OK, PingRules.check(true, false, OW, 0, 0, OW, 512, 64, 0, 0));
        assertEquals(PingRules.Check.TOO_FAR, PingRules.check(true, false, OW, 0, 0, OW, 513, 64, 0, 0));
        assertEquals(PingRules.Check.TOO_FAR, PingRules.check(true, false, OW, 0, 0, OW, 400, 64, 400, 0),
                "the distance is the straight line, not each axis");
        assertEquals(PingRules.Check.OUT_OF_WORLD,
                PingRules.check(true, false, OW, 0, 0, OW, Integer.MIN_VALUE, 64, 0, 0));
        assertEquals(PingRules.Check.OUT_OF_WORLD, PingRules.check(true, false, OW, 0, 0, OW, 0, 99_999, 0, 0));
        assertEquals(PingRules.Check.TOO_MANY,
                PingRules.check(true, false, OW, 0, 0, OW, 0, 64, 0, PingRules.MAX_ACTIVE));
        assertEquals("neromaps.ping.refused.too_far", PingRules.Check.TOO_FAR.key());
        assertEquals(null, PingRules.Check.OK.key());
    }

    @Test
    void activePingsLapseAfterTheirTime() {
        PingRules.Active active = new PingRules.Active();
        long t = 1_000_000L;
        for (int i = 0; i < PingRules.MAX_ACTIVE; i++) {
            active.add(A, t + i);
        }
        assertEquals(PingRules.MAX_ACTIVE, active.count(A, t + 10));
        assertEquals(0, active.count(B, t), "per sender");
        long lapse = t + PingRules.TTL_SECONDS * 1000L;
        assertEquals(PingRules.MAX_ACTIVE - 1, active.count(A, lapse), "the first one has faded");
        active.add(A, lapse);
        assertEquals(PingRules.MAX_ACTIVE, active.count(A, lapse), "a faded slot is reused");
        assertEquals(0, active.count(A, lapse + PingRules.TTL_SECONDS * 1000L + 5));
        assertEquals(0, active.size(), "a sender with nothing showing is forgotten");
        active.add(C, t);
        active.forget(C);
        assertEquals(0, active.size());
        active.add(D, t);
        active.clear();
        assertTrue(active.count(D, t) == 0);
    }
}

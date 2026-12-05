package za.co.neroland.neromaps.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.policy.PolicySnapshot;

class ClientExtrasAlertsTest {

    private static final String OW = "minecraft:overworld";
    /** locatedAlerts (bit 15), markerCards (16) and pings (19). */
    private static final int ALL = (1 << 15) | (1 << 16) | (1 << 19);

    private static Payloads.LocatedAlert alert(String id, int severity, int ttl) {
        return new Payloads.LocatedAlert(false, id, "nerologistics", severity, OW, 10, 64, 20, "",
                new Payloads.Label("Duct stalled", true, List.of()), ttl);
    }

    @Test
    void lifetimeFollowsTheTtlWithinCoresBoundsAndFallsBackToFiveMinutes() {
        assertEquals(30_000L, ClientExtras.lifetimeMillis(30));
        assertEquals(5_000L, ClientExtras.lifetimeMillis(1), "clamped up to Core's 5 s");
        assertEquals(600_000L, ClientExtras.lifetimeMillis(100_000), "clamped down to Core's 600 s");
        assertEquals(300_000L, ClientExtras.lifetimeMillis(0), "no ttl: five minutes");
        assertEquals(300_000L, ClientExtras.lifetimeMillis(-4));
    }

    @Test
    void alertsExpireAndClearEventsRemoveThem() {
        ClientExtras e = new ClientExtras();
        e.hello(2, PolicySnapshot.of(1, ALL, 10, 8));
        long t = 1_000_000L;
        e.locatedAlert(alert("a", 1, 10), t);
        e.locatedAlert(alert("b", 2, 60), t);
        assertEquals(2, e.alertView(t + 1).length);
        assertEquals(1, e.alertView(t + 10_000).length, "a lapsed at its ttl");
        assertEquals("b", e.alertView(t + 10_000)[0].alert().id());
        e.locatedAlert(Payloads.LocatedAlert.cleared("nerologistics", "b"), t + 11_000);
        assertEquals(0, e.alertView(t + 11_000).length, "a module's clear removes it at once");
        // a clear from another module does not touch this one
        e.locatedAlert(alert("c", 0, 60), t);
        e.locatedAlert(Payloads.LocatedAlert.cleared("other", "c"), t);
        assertEquals(1, e.alertView(t).length);
        e.clear();
        assertEquals(0, e.alertView(t).length, "disconnect forgets everything");
    }

    @Test
    void theSharedViewIsReusedUntilSomethingChanges() {
        ClientExtras e = new ClientExtras();
        long t = 5_000L;
        e.locatedAlert(alert("a", 0, 60), t);
        ClientExtras.Alert[] first = e.alertView(t);
        assertSame(first, e.alertView(t + 100), "no allocation while nothing changed");
        e.locatedAlert(alert("b", 0, 60), t + 200);
        assertEquals(2, e.alertView(t + 200).length);
    }

    @Test
    void pingsAreHeldAsAlertsAndGoWhenThePolicyDoes() {
        ClientExtras e = new ClientExtras();
        e.hello(2, PolicySnapshot.of(1, ALL, 10, 8));
        long t = 0L;
        e.pinged(new Payloads.Pinged(1, "Alex", OW, 5, 70, 6), t);
        e.pinged(new Payloads.Pinged(1, "", OW, 7, 70, 8), t);
        e.locatedAlert(alert("a", 1, 600), t);
        ClientExtras.Alert[] v = e.alertView(t);
        assertEquals(3, v.length);
        assertTrue(v[0].ping());
        assertFalse(v[0].ownPing());
        assertEquals("Alex", v[0].alert().label().text());
        assertTrue(v[1].ownPing());
        assertFalse(v[2].ping());
        assertEquals(3, e.alertView(t + ClientExtras.PING_TTL_SECONDS * 1000L - 1).length,
                "pings show for thirty seconds");
        assertEquals(1, e.alertView(t + ClientExtras.PING_TTL_SECONDS * 1000L).length);
        e.pinged(new Payloads.Pinged(2, "Alex", OW, 5, 70, 6), t);
        e.hello(2, PolicySnapshot.of(2, (1 << 15) | (1 << 16), 10, 8));
        assertEquals(1, e.alertView(t).length, "pings off: pings go, alerts stay");
        assertFalse(e.alertView(t)[0].ping());
        e.pinged(new Payloads.Pinged(3, "Alex", OW, 5, 70, 6), t);
        e.hello(2, PolicySnapshot.of(3, 1 << 19, 10, 8));
        assertEquals(1, e.alertView(t).length, "alerts off: alerts go, pings stay");
        assertTrue(e.alertView(t)[0].ping());
    }

    @Test
    void aPingShapedAlertFromTheWireIsIgnored() {
        ClientExtras e = new ClientExtras();
        e.locatedAlert(new Payloads.LocatedAlert(false, "x", "", 0, OW, 0, 0, 0, "", Payloads.Label.NONE, 60), 0L);
        assertEquals(0, e.alertView(0L).length);
    }

    @Test
    void soundsAreThrottledToOnePerFiveSeconds() {
        assertTrue(ClientExtras.soundDue(-1, 0));
        assertFalse(ClientExtras.soundDue(1_000, 5_999));
        assertTrue(ClientExtras.soundDue(1_000, 6_000));
        ClientExtras e = new ClientExtras();
        long t = 10_000L;
        e.locatedAlert(alert("a", 0, 60), t);
        assertTrue(e.takeSound(true, t), "a new alert sounds");
        assertFalse(e.takeSound(true, t + 1), "once");
        e.locatedAlert(alert("b", 0, 60), t + 1_000);
        assertFalse(e.takeSound(true, t + 1_000), "inside the gap: no sound, and it is not saved for later");
        assertFalse(e.takeSound(true, t + 6_000));
        e.locatedAlert(alert("b", 0, 60), t + 7_000);
        assertFalse(e.takeSound(true, t + 7_000), "a repeat of an alert still held is not new");
        e.locatedAlert(alert("c", 0, 60), t + 8_000);
        assertFalse(e.takeSound(false, t + 8_000), "the setting off swallows it");
        e.pinged(new Payloads.Pinged(1, "", OW, 0, 0, 0), t + 20_000);
        assertFalse(e.takeSound(true, t + 20_000), "the player's own ping makes no sound");
        e.pinged(new Payloads.Pinged(1, "Sam", OW, 0, 0, 0), t + 20_000);
        assertTrue(e.takeSound(true, t + 20_000));
    }

    @Test
    void cardResultsAndAnswersClearTogether() {
        ClientExtras e = new ClientExtras();
        e.hello(2, PolicySnapshot.of(1, ALL, 10, 8));
        e.cardAnswer(new Payloads.CardAnswer("l", "m", true, "{}", ""));
        e.cardResult(new Payloads.CardResult("l", "m", "toggle", Payloads.CardResult.DONE, ""));
        int v = e.version();
        e.clearCard();
        assertEquals(null, e.card());
        assertEquals(null, e.cardResult());
        assertTrue(e.version() != v);
        e.cardResult(new Payloads.CardResult("l", "m", "toggle", Payloads.CardResult.DONE, ""));
        e.hello(2, PolicySnapshot.of(2, 1 << 15, 10, 8));
        assertEquals(null, e.cardResult(), "cards off: nothing kept");
    }
}

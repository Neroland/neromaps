package za.co.neroland.neromaps.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.engine.FieldRegions;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.policy.PolicySnapshot;

/**
 * What a protocol-2 server sends beside layers (NeroMaps 1.0): the field catalogue and the last field answers, the
 * player's travel ranges, the system chart, located alerts and the last marker-card answer. Pure (no Minecraft
 * classes), memory only, and cleared on disconnect; nothing here is written to disk. Holders whose policy flag goes off
 * are emptied at once. The ranges feed the Lifeline ({@link Lifeline}); the rest is held for the features that draw it.
 */
public final class ClientExtras {

    /** Most field answers kept (one per field and dimension). */
    public static final int MAX_FIELD_ANSWERS = 16;
    /** Most located alerts kept at once. */
    public static final int MAX_ALERTS = 64;

    /** The client's own lifetime cap for an alert whose ttl is missing: five minutes. */
    public static final int FALLBACK_TTL_SECONDS = 300;
    /** Least time between two alert sounds, in milliseconds. */
    public static final long SOUND_GAP_MILLIS = 5_000L;
    /** How long a ping shows, in seconds (the server's {@code PingRules.TTL_SECONDS}). */
    public static final int PING_TTL_SECONDS = 30;
    private static final Alert[] NO_ALERTS = new Alert[0];

    /**
     * A located alert and when it lapses (client clock, milliseconds). A ping is held as an alert with an empty module
     * (Core never gives a module an empty id) and the sender's name as a literal label; {@code ping()} tells them apart.
     */
    public record Alert(Payloads.LocatedAlert alert, long expiresAt) {
        /** True for a ping rather than a module's alert. */
        public boolean ping() {
            return alert.module().isEmpty();
        }

        /** True for the receiver's own ping. */
        public boolean ownPing() {
            return ping() && alert.label().text().isEmpty();
        }
    }

    /**
     * How long an alert lives on the client, in milliseconds: its ttl clamped to Core's 5 to 600 seconds, or
     * {@link #FALLBACK_TTL_SECONDS} when it has none.
     */
    public static long lifetimeMillis(int ttlSeconds) {
        if (ttlSeconds <= 0) {
            return FALLBACK_TTL_SECONDS * 1000L;
        }
        return Math.max(Payloads.LocatedAlert.MIN_TTL, Math.min(Payloads.LocatedAlert.MAX_TTL, ttlSeconds)) * 1000L;
    }

    /** True when a new alert may make a sound: none yet ({@code lastMillis} below 0), or the gap has passed. */
    public static boolean soundDue(long lastMillis, long nowMillis) {
        return lastMillis < 0 || nowMillis - lastMillis >= SOUND_GAP_MILLIS;
    }

    /** A ping as the alert it is drawn as: an empty module, the sender's name as a literal label, INFO severity. */
    public static Payloads.LocatedAlert asAlert(Payloads.Pinged p) {
        return new Payloads.LocatedAlert(false, "ping:" + p.name() + ":" + p.id(), "", 0, p.dimension(), p.x(), p.y(),
                p.z(), "", new Payloads.Label(p.name(), true, List.of()), PING_TTL_SECONDS);
    }

    private int serverProtocol = 1;
    private List<Payloads.FieldInfo> fields = List.of();
    private final LinkedHashMap<String, Payloads.FieldData> fieldData = new LinkedHashMap<>();
    /** The selected field's readings for the heat map (world map and minimap). */
    private final FieldRegions fieldRegions = new FieldRegions();
    private List<Payloads.RangeInfo> ranges = List.of();
    private @Nullable Payloads.SystemChart system;
    private final LinkedHashMap<String, Alert> alerts = new LinkedHashMap<>();
    private @Nullable Payloads.CardAnswer card;
    private @Nullable Payloads.CardResult cardResult;
    private int version;
    /** Counts every new alert or ping (not a repeat of one still held); frames compare it to ripple once per arrival. */
    private int arrivals;
    /** Bumped only when alerts, pings or the card change (screens that show only those compare this). */
    private int alertsVersion;
    /** Earliest expiry among the held alerts, so {@link #expire} is a compare on most frames. */
    private long nextExpiry = Long.MAX_VALUE;
    private Alert[] view = NO_ALERTS;
    private int viewVersion = -1;
    private boolean soundPending;
    private long lastSound = -1;

    public void clear() {
        serverProtocol = 1;
        fields = List.of();
        fieldData.clear();
        fieldRegions.clear();
        ranges = List.of();
        system = null;
        alerts.clear();
        nextExpiry = Long.MAX_VALUE;
        card = null;
        cardResult = null;
        soundPending = false;
        lastSound = -1;
        version++;
        alertsVersion++;
    }

    /** A Hello: the server's protocol, and holders whose policy flag is off are emptied. */
    public void hello(int protocol, PolicySnapshot policy) {
        serverProtocol = protocol;
        if (!policy.fields()) {
            fields = List.of();
            fieldData.clear();
            fieldRegions.clear();
        }
        if (!policy.ranges()) {
            ranges = List.of();
        }
        if (!policy.systemChart()) {
            system = null;
        }
        if (!policy.locatedAlerts()) {
            alerts.values().removeIf(a -> !a.ping());
        }
        if (!policy.pings()) {
            alerts.values().removeIf(Alert::ping);
        }
        if (!policy.markerCards()) {
            card = null;
            cardResult = null;
        }
        version++;
        alertsVersion++;
    }

    public void fieldCatalogue(Payloads.FieldCatalogue p) {
        fields = List.copyOf(p.fields());
        java.util.Set<String> known = new java.util.HashSet<>();
        for (Payloads.FieldInfo f : fields) {
            known.add(f.id());
        }
        fieldData.values().removeIf(d -> !known.contains(d.field()));
        if (!known.contains(fieldRegions.field())) {
            fieldRegions.clear();
        }
        version++;
    }

    public void fieldData(Payloads.FieldData p) {
        fieldData(p, System.currentTimeMillis());
    }

    /** A field answer: kept as the last answer, and taken by the heat map when it answers its request. */
    public void fieldData(Payloads.FieldData p, long nowMillis) {
        fieldRegions.accept(p, nowMillis);
        String key = p.field() + "|" + p.dimension();
        fieldData.remove(key);
        fieldData.put(key, p);
        while (fieldData.size() > MAX_FIELD_ANSWERS) {
            fieldData.remove(fieldData.keySet().iterator().next());
        }
        version++;
    }

    public void ranges(Payloads.Ranges p) {
        ranges = List.copyOf(p.ranges());
        version++;
    }

    public void systemChart(Payloads.SystemChart p) {
        system = p;
        version++;
    }

    /**
     * A located alert or its clear. A module's clear removes it at once; a new alert (not a repeat of one still held)
     * asks for a sound. A ping-shaped alert (empty module) from the wire is ignored: pings arrive only as
     * {@link #pinged}.
     */
    public void locatedAlert(Payloads.LocatedAlert p, long nowMillis) {
        if (p.module().isEmpty()) {
            return;
        }
        put(p, p.clear(), nowMillis);
    }

    /** A relayed ping (or the player's own), shown for {@link #PING_TTL_SECONDS}. */
    public void pinged(Payloads.Pinged p, long nowMillis) {
        put(asAlert(p), false, nowMillis);
    }

    private void put(Payloads.LocatedAlert p, boolean clear, long nowMillis) {
        expire(nowMillis);
        Alert old = alerts.remove(p.key());
        if (!clear) {
            Alert a = new Alert(p, nowMillis + lifetimeMillis(p.ttlSeconds()));
            alerts.put(p.key(), a);
            nextExpiry = Math.min(nextExpiry, a.expiresAt());
            if (old == null) {
                arrivals++; // the Neroland frame's ripple: every new alert or ping, the player's own included
                if (!a.ownPing()) {
                    soundPending = true; // a player's own ping makes no sound
                }
            }
            while (alerts.size() > MAX_ALERTS) {
                alerts.remove(alerts.keySet().iterator().next());
            }
        }
        version++;
        alertsVersion++;
    }

    /** How many new alerts and pings have arrived so far (a counter; compare it, never read it as a count held). */
    public int arrivals() {
        return arrivals;
    }

    public void cardAnswer(Payloads.CardAnswer p) {
        card = p;
        version++;
        alertsVersion++;
    }

    public void cardResult(Payloads.CardResult p) {
        cardResult = p;
        version++;
        alertsVersion++;
    }

    /** Forgets the card answer and result (a card popup opens or closes). */
    public void clearCard() {
        if (card != null || cardResult != null) {
            card = null;
            cardResult = null;
            version++;
            alertsVersion++;
        }
    }

    /** Drops alerts whose time ran out. */
    public void expire(long nowMillis) {
        if (nowMillis < nextExpiry) {
            return;
        }
        alerts.values().removeIf(a -> a.expiresAt() <= nowMillis);
        long next = Long.MAX_VALUE;
        for (Alert a : alerts.values()) {
            next = Math.min(next, a.expiresAt());
        }
        nextExpiry = next;
        version++;
        alertsVersion++;
    }

    /**
     * True once per new alert when a sound may play (at most one per {@link #SOUND_GAP_MILLIS}); a new alert inside the
     * gap makes no sound. {@code enabled} false swallows the request.
     */
    public boolean takeSound(boolean enabled, long nowMillis) {
        if (!soundPending) {
            return false;
        }
        soundPending = false;
        if (!enabled || !soundDue(lastSound, nowMillis)) {
            return false;
        }
        lastSound = nowMillis;
        return true;
    }

    public int serverProtocol() {
        return serverProtocol;
    }

    public List<Payloads.FieldInfo> fields() {
        return fields;
    }

    /** The last answer for a field in a dimension, or null. */
    public @Nullable Payloads.FieldData fieldData(String field, String dimension) {
        return fieldData.get(field + "|" + dimension);
    }

    /** The selected field's readings (heat map); memory only. */
    public FieldRegions fieldRegions() {
        return fieldRegions;
    }

    /** The catalogue entry for a field id, or null. */
    public Payloads.@Nullable FieldInfo fieldInfo(String id) {
        for (Payloads.FieldInfo f : fields) {
            if (f.id().equals(id)) {
                return f;
            }
        }
        return null;
    }

    public List<Payloads.RangeInfo> ranges() {
        return ranges;
    }

    public @Nullable Payloads.SystemChart system() {
        return system;
    }

    /** Alerts still live at {@code nowMillis}, oldest first. */
    public List<Alert> alerts(long nowMillis) {
        expire(nowMillis);
        return new ArrayList<>(alerts.values());
    }

    /**
     * Alerts still live at {@code nowMillis}, oldest first, as a shared array rebuilt only when something changed (the
     * HUD reads this every frame without allocating). Never modify it.
     */
    public Alert[] alertView(long nowMillis) {
        expire(nowMillis);
        if (viewVersion != version) {
            view = alerts.isEmpty() ? NO_ALERTS : alerts.values().toArray(new Alert[0]);
            viewVersion = version;
        }
        return view;
    }

    public @Nullable Payloads.CardAnswer card() {
        return card;
    }

    public @Nullable Payloads.CardResult cardResult() {
        return cardResult;
    }

    /** Bumped when alerts, pings, the card answer or the card result change. */
    public int alertsVersion() {
        return alertsVersion;
    }

    /** Bumped on every change (screens redraw on a new value). */
    public int version() {
        return version;
    }

    /** Read-only view for tests. */
    Map<String, Payloads.FieldData> fieldAnswers() {
        return java.util.Collections.unmodifiableMap(fieldData);
    }
}

package za.co.neroland.neromaps.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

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

    /** A located alert and when it lapses (client clock, milliseconds). */
    public record Alert(Payloads.LocatedAlert alert, long expiresAt) {
    }

    private int serverProtocol = 1;
    private List<Payloads.FieldInfo> fields = List.of();
    private final LinkedHashMap<String, Payloads.FieldData> fieldData = new LinkedHashMap<>();
    private List<Payloads.RangeInfo> ranges = List.of();
    private @Nullable Payloads.SystemChart system;
    private final LinkedHashMap<String, Alert> alerts = new LinkedHashMap<>();
    private @Nullable Payloads.CardAnswer card;
    private int version;

    public void clear() {
        serverProtocol = 1;
        fields = List.of();
        fieldData.clear();
        ranges = List.of();
        system = null;
        alerts.clear();
        card = null;
        version++;
    }

    /** A Hello: the server's protocol, and holders whose policy flag is off are emptied. */
    public void hello(int protocol, PolicySnapshot policy) {
        serverProtocol = protocol;
        if (!policy.fields()) {
            fields = List.of();
            fieldData.clear();
        }
        if (!policy.ranges()) {
            ranges = List.of();
        }
        if (!policy.systemChart()) {
            system = null;
        }
        if (!policy.locatedAlerts()) {
            alerts.clear();
        }
        if (!policy.markerCards()) {
            card = null;
        }
        version++;
    }

    public void fieldCatalogue(Payloads.FieldCatalogue p) {
        fields = List.copyOf(p.fields());
        java.util.Set<String> known = new java.util.HashSet<>();
        for (Payloads.FieldInfo f : fields) {
            known.add(f.id());
        }
        fieldData.values().removeIf(d -> !known.contains(d.field()));
        version++;
    }

    public void fieldData(Payloads.FieldData p) {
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

    public void locatedAlert(Payloads.LocatedAlert p, long nowMillis) {
        expire(nowMillis);
        alerts.remove(p.key());
        if (!p.clear()) {
            alerts.put(p.key(), new Alert(p, nowMillis + p.ttlSeconds() * 1000L));
            while (alerts.size() > MAX_ALERTS) {
                alerts.remove(alerts.keySet().iterator().next());
            }
        }
        version++;
    }

    public void cardAnswer(Payloads.CardAnswer p) {
        card = p;
        version++;
    }

    /** Drops alerts whose time ran out. */
    public void expire(long nowMillis) {
        if (alerts.values().removeIf(a -> a.expiresAt() <= nowMillis)) {
            version++;
        }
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

    public @Nullable Payloads.CardAnswer card() {
        return card;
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

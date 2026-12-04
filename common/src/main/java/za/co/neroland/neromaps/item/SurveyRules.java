package za.co.neroland.neromaps.item;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import za.co.neroland.neromaps.store.MeasuredMap;

/**
 * The Survey Kit's rule (pure, tested): one use measures every registered measured-only field at once, around the
 * user's chunk with a {@link #RADIUS} of one chunk, in the dimension they stand in. Fields that are shown everywhere
 * anyway are not recorded, a repeated id counts once, and at most {@link MeasuredMap#MAX_FIELDS} ids are taken (the
 * store's own cap). While the {@code fields} policy is off the kit measures nothing.
 */
public final class SurveyRules {

    /** Chunks around the user's chunk that one use measures (a 3 x 3 square). */
    public static final int RADIUS = 1;
    /** Ticks before the kit can be used again (2 seconds). */
    public static final int COOLDOWN_TICKS = 40;

    /** One registered field as the kit sees it. */
    public record Field(String id, boolean measuredOnly) {
    }

    /** What one use did. */
    public enum Outcome {
        /** The {@code fields} policy is off: nothing was measured. */
        LOCKED,
        /** No measured-only field is registered on this server. */
        NOTHING,
        /** At least one field was measured. */
        MEASURED
    }

    /** The decision: what happened and which field ids to record. */
    public record Plan(Outcome outcome, List<String> fields) {

        public Plan {
            fields = List.copyOf(fields);
        }

        /** How many fields were read (the count in the player's message). */
        public int count() {
            return fields.size();
        }
    }

    private SurveyRules() {
    }

    /** Decides one use from the policy and the registered fields. */
    public static Plan plan(boolean fieldsPolicy, List<Field> registered) {
        if (!fieldsPolicy) {
            return new Plan(Outcome.LOCKED, List.of());
        }
        Set<String> ids = new LinkedHashSet<>();
        for (Field f : registered) {
            if (f == null || !f.measuredOnly() || f.id() == null || f.id().isEmpty()) {
                continue;
            }
            if (ids.size() >= MeasuredMap.MAX_FIELDS) {
                break;
            }
            ids.add(f.id());
        }
        return ids.isEmpty() ? new Plan(Outcome.NOTHING, List.of()) : new Plan(Outcome.MEASURED, new ArrayList<>(ids));
    }
}

package za.co.neroland.neromaps.item;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.store.MeasuredMap;

/** The Survey Kit's measure-on-use rule. */
class SurveyRulesTest {

    @Test
    void policyOffIsLocked() {
        SurveyRules.Plan p = SurveyRules.plan(false, List.of(new SurveyRules.Field("a:rad", true)));
        assertEquals(SurveyRules.Outcome.LOCKED, p.outcome());
        assertEquals(0, p.count());
    }

    @Test
    void onlyMeasuredOnlyFieldsAreMeasured() {
        SurveyRules.Plan p = SurveyRules.plan(true, List.of(new SurveyRules.Field("a:heat", false),
                new SurveyRules.Field("a:rad", true), new SurveyRules.Field("b:ore", true)));
        assertEquals(SurveyRules.Outcome.MEASURED, p.outcome());
        assertEquals(List.of("a:rad", "b:ore"), p.fields());
        assertEquals(2, p.count());
    }

    @Test
    void nothingMeasuredOnlyIsNothingToMeasure() {
        assertEquals(SurveyRules.Outcome.NOTHING, SurveyRules.plan(true,
                List.of(new SurveyRules.Field("a:heat", false))).outcome());
        assertEquals(SurveyRules.Outcome.NOTHING, SurveyRules.plan(true, List.of()).outcome());
    }

    @Test
    void duplicatesAndBlanksAreDroppedAndTheStoreCapHolds() {
        List<SurveyRules.Field> many = new ArrayList<>();
        many.add(new SurveyRules.Field("", true));
        many.add(new SurveyRules.Field("a:rad", true));
        many.add(new SurveyRules.Field("a:rad", true));
        for (int i = 0; i < MeasuredMap.MAX_FIELDS + 5; i++) {
            many.add(new SurveyRules.Field("m:f" + i, true));
        }
        SurveyRules.Plan p = SurveyRules.plan(true, many);
        assertEquals("a:rad", p.fields().get(0));
        assertEquals(MeasuredMap.MAX_FIELDS, p.count());
    }

    @Test
    void theKitMeasuresAThreeByThreeAndWaitsTwoSeconds() {
        assertEquals(1, SurveyRules.RADIUS);
        assertEquals(40, SurveyRules.COOLDOWN_TICKS);
    }
}

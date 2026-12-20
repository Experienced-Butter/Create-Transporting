package com.experiencedbutter.villagetransit.freight.balance;

import com.experiencedbutter.villagetransit.freight.FreightSettings;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static com.experiencedbutter.villagetransit.freight.balance.MealTier.BASIC;
import static com.experiencedbutter.villagetransit.freight.balance.MealTier.QUALITY;
import static com.experiencedbutter.villagetransit.freight.balance.MealTier.TOP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Pure tests for the v0.4 passenger catering service grading; run on a plain JVM without Minecraft.
 *
 * <p>Default conversion: 28 blocks/s and a 200 tick (10 s) feeding interval, so one meal is
 * due per 280 blocks of actual travel. Defaults: TOP needs at least 4 expected meals, total
 * coverage &gt;= 0.8 and top ratio &gt;= 0.6; QUALITY needs total coverage &gt;= 0.6 and a
 * quality-or-better ratio &gt;= 0.5.</p>
 */
class CateringServiceEvaluatorTest {

    private static final CateringServiceEvaluator EV = CateringServiceEvaluator.withDefaults();

    /** Copies FreightSettings.DEFAULTS with only the catering thresholds and multipliers replaced. */
    private static FreightSettings settings(int topMinExpected, double topMinCoverage, double topMinTopRatio,
                                            double basicMult, double qualityMult, double topMult) {
        FreightSettings d = FreightSettings.DEFAULTS;
        return new FreightSettings(
                d.nameCooldownMillis(), d.packageTimeoutMillis(), d.addressQuarantineMillis(),
                d.orderCycleTicks(), d.villageOutboundQueueLimit(), d.villageVillageAutoReissueLimit(),
                d.carrierPenaltyFreightMultiplier(), d.structureDriverPenaltyShare(), d.orderMaxLines(),
                d.maxUnitPrice(), d.maxOrderValue(), basicMult, qualityMult, topMult,
                topMinExpected, topMinCoverage, topMinTopRatio);
    }

    // ------------------------------------------------------------------ defaults and conversion

    @Test
    void defaultsMatchAgreedRules() {
        FreightSettings s = FreightSettings.DEFAULTS;
        assertEquals(0.6, s.passengerBasicMultiplier(), 1e-12);
        assertEquals(1.0, s.passengerQualityMultiplier(), 1e-12);
        assertEquals(3.0, s.passengerTopMultiplier(), 1e-12);
        assertEquals(4, s.topCateringMinExpectedMeals());
        assertEquals(0.8, s.topCateringMinCoverage(), 1e-12);
        assertEquals(0.6, s.topCateringMinTopRatio(), 1e-12);

        assertEquals(0.6, CateringServiceEvaluator.DEFAULT_QUALITY_MIN_COVERAGE, 1e-12);
        assertEquals(0.5, CateringServiceEvaluator.DEFAULT_QUALITY_MIN_QUALITY_RATIO, 1e-12);
        assertEquals(0.0, CateringServiceEvaluator.DEFAULT_TOP_MIN_TOP_COVERAGE, 1e-12);
        assertEquals(CateringServiceEvaluator.Thresholds.DEFAULTS, EV.thresholds());
        assertEquals(28.0, CateringServiceEvaluator.DEFAULT_FULL_MEAL_SPEED, 1e-12);
        assertEquals(200, CateringServiceEvaluator.DEFAULT_FEED_INTERVAL_TICKS);
    }

    @Test
    void expectedMealsMirrorTheMealAllowanceFormula() {
        // Same numbers as MealAllowanceTest (28 blocks/s, 200 tick interval -> 280 blocks per meal).
        assertEquals(0, CateringServiceEvaluator.expectedMeals(0.0, 28.0, 200));
        assertEquals(0, CateringServiceEvaluator.expectedMeals(279.0, 28.0, 200));
        assertEquals(1, CateringServiceEvaluator.expectedMeals(280.0, 28.0, 200));
        assertEquals(2, CateringServiceEvaluator.expectedMeals(560.0, 28.0, 200));
        assertEquals(3, CateringServiceEvaluator.expectedMeals(1000.0, 28.0, 200));
        assertEquals(10, CateringServiceEvaluator.expectedMeals(2800.0, 28.0, 200));
        // Custom conversion: 20 blocks/s, 100 ticks (5 s) -> one meal per 100 blocks.
        assertEquals(3, CateringServiceEvaluator.expectedMeals(350.0, 20.0, 100));
        assertEquals(0, CateringServiceEvaluator.expectedMeals(99.9, 20.0, 100));
        // Instance method uses the configured conversion.
        assertEquals(1, EV.expectedMeals(280.0));
        assertEquals(10, EV.expectedMeals(2800.0));
    }

    // ------------------------------------------------------------------ tiers

    @Test
    void noMealsOnALongTripIsBasic() {
        CateringEvaluation r = EV.evaluate(2800.0, List.of());
        assertEquals(MealTier.BASIC, r.tier());
        assertEquals(10, r.expectedMeals());
        assertEquals(0, r.servedMeals());
        assertEquals(0.0, r.totalCoverage(), 1e-12);
        assertEquals(0.0, r.qualityRatio(), 1e-12);
        assertEquals(0.0, r.topRatio(), 1e-12);
        assertEquals(0.0, r.topCoverage(), 1e-12);
        assertEquals(0.6, r.multiplier(), 1e-12);
        assertEquals(CateringServiceEvaluator.REASON_BELOW_QUALITY_THRESHOLDS, r.reason());
    }

    @Test
    void plainMealsCoveringTheWholeTripStayBasic() {
        CateringEvaluation r = EV.evaluate(2800.0, Collections.nCopies(12, BASIC));
        assertEquals(10, r.expectedMeals());
        assertEquals(12, r.servedMeals());
        assertEquals(1.0, r.totalCoverage(), 0.0);
        assertEquals(0.0, r.qualityRatio(), 0.0);
        assertEquals(0.0, r.topRatio(), 0.0);
        assertEquals(MealTier.BASIC, r.tier());
        assertEquals(0.6, r.multiplier(), 1e-12);
        assertEquals(CateringServiceEvaluator.REASON_BELOW_QUALITY_THRESHOLDS, r.reason());
    }

    @Test
    void qualityCoverageAndRatioYieldQuality() {
        CateringEvaluation r = EV.evaluate(1400.0,
                List.of(QUALITY, BASIC, QUALITY, QUALITY, BASIC));
        assertEquals(5, r.expectedMeals());
        assertEquals(5, r.servedMeals());
        assertEquals(1.0, r.totalCoverage(), 0.0);
        assertEquals(0.6, r.qualityRatio(), 1e-12);
        assertEquals(0.0, r.topRatio(), 0.0);
        assertEquals(0.0, r.topCoverage(), 0.0);
        assertEquals(MealTier.QUALITY, r.tier());
        assertEquals(1.0, r.multiplier(), 1e-12);
        assertEquals(CateringServiceEvaluator.REASON_QUALITY_THRESHOLDS_MET, r.reason());
    }

    @Test
    void longTripWithHighCoverageAndHighTopRatioReachesTop() {
        CateringEvaluation r = EV.evaluate(2800.0,
                List.of(TOP, TOP, TOP, TOP, TOP, TOP, TOP, QUALITY, QUALITY, BASIC));
        assertEquals(10, r.expectedMeals());
        assertEquals(10, r.servedMeals());
        assertEquals(1.0, r.totalCoverage(), 0.0);
        assertEquals(0.7, r.topRatio(), 1e-12);
        assertEquals(0.7, r.topCoverage(), 1e-12);
        assertEquals(0.9, r.qualityRatio(), 1e-12);
        assertEquals(MealTier.TOP, r.tier());
        assertEquals(3.0, r.multiplier(), 1e-12);
        assertEquals(CateringServiceEvaluator.REASON_TOP_THRESHOLDS_MET, r.reason());
    }

    @Test
    void shortTripCannotReachTopWithASingleTopMeal() {
        // 280 blocks -> exactly 1 expected meal: one top meal covers it fully, but it is not a long trip.
        CateringEvaluation one = EV.evaluate(280.0, List.of(TOP));
        assertEquals(1, one.expectedMeals());
        assertEquals(1, one.servedMeals());
        assertEquals(1.0, one.totalCoverage(), 0.0);
        assertEquals(1.0, one.topRatio(), 0.0);
        assertEquals(1.0, one.topCoverage(), 0.0);
        assertEquals(MealTier.QUALITY, one.tier());
        assertEquals(1.0, one.multiplier(), 1e-12);

        // 840 blocks -> 3 expected meals, still below the TOP minimum of 4.
        assertEquals(MealTier.QUALITY, EV.evaluate(840.0, List.of(TOP, TOP, TOP)).tier());
        assertEquals(MealTier.QUALITY, EV.evaluateByCounts(3, 3, 3, 3).tier());

        // 1120 blocks -> 4 expected meals, but 3 top meals cover only 0.75 of the trip.
        CateringEvaluation four = EV.evaluateByCounts(4, 3, 3, 3);
        assertEquals(0.75, four.totalCoverage(), 1e-12);
        assertEquals(MealTier.QUALITY, four.tier());

        // 100 blocks -> 0 expected meals (none due): top meals cannot buy any tier.
        CateringEvaluation none = EV.evaluate(100.0, List.of(TOP, TOP));
        assertEquals(0, none.expectedMeals());
        assertEquals(MealTier.BASIC, none.tier());
        assertEquals(0.6, none.multiplier(), 1e-12);
        assertEquals(CateringServiceEvaluator.REASON_NO_EXPECTED_MEALS, none.reason());
    }

    @Test
    void singleTopMealAtTheEndOfALongTripCannotReachTop() {
        // 9 plain meals + 1 top meal: full coverage, but top ratio 0.1 and quality ratio 0.1.
        CateringEvaluation r = EV.evaluateByCounts(10, 10, 1, 1);
        assertEquals(1.0, r.totalCoverage(), 0.0);
        assertEquals(0.1, r.topRatio(), 1e-12);
        assertEquals(0.1, r.topCoverage(), 1e-12);
        assertEquals(0.1, r.qualityRatio(), 1e-12);
        assertEquals(MealTier.BASIC, r.tier());
        assertEquals(0.6, r.multiplier(), 1e-12);
    }

    @Test
    void topHeavyButLowCoverageCannotReachTopOrQuality() {
        CateringEvaluation r = EV.evaluateByCounts(10, 3, 3, 3);
        assertEquals(0.3, r.totalCoverage(), 1e-12);
        assertEquals(1.0, r.topRatio(), 0.0);
        assertEquals(0.3, r.topCoverage(), 1e-12);
        assertEquals(MealTier.BASIC, r.tier());
        assertEquals(0.6, r.multiplier(), 1e-12);
        assertEquals(CateringServiceEvaluator.REASON_BELOW_QUALITY_THRESHOLDS, r.reason());
    }

    @Test
    void overfeedingIsCappedAndPlainExtrasDiluteTheRatios() {
        // 4 expected, 50 top meals served: every ratio caps at 1 and the tier is awarded once.
        CateringEvaluation stuffed = EV.evaluateByCounts(4, 50, 50, 50);
        assertEquals(1.0, stuffed.totalCoverage(), 0.0);
        assertEquals(1.0, stuffed.topRatio(), 0.0);
        assertEquals(1.0, stuffed.topCoverage(), 0.0);
        assertEquals(MealTier.TOP, stuffed.tier());
        assertEquals(3.0, stuffed.multiplier(), 1e-12);

        // 4 top + 6 plain for a 4-meal trip: coverage stays 1, but top and quality ratios drop to 0.4.
        CateringEvaluation diluted = EV.evaluateByCounts(4, 10, 4, 4);
        assertEquals(1.0, diluted.totalCoverage(), 0.0);
        assertEquals(0.4, diluted.topRatio(), 1e-12);
        assertEquals(1.0, diluted.topCoverage(), 0.0);
        assertEquals(0.4, diluted.qualityRatio(), 1e-12);
        assertEquals(MealTier.BASIC, diluted.tier());

        // The clean 4-of-4 trip is TOP; more meals never stack anything beyond 3.0x.
        CateringEvaluation clean = EV.evaluateByCounts(4, 4, 4, 4);
        assertEquals(MealTier.TOP, clean.tier());
        assertEquals(clean.multiplier(), stuffed.multiplier(), 0.0);
    }

    @Test
    void zeroExpectedMealsIsAlwaysBasicEvenWithCustomThresholds() {
        CateringEvaluation r = EV.evaluateByCounts(0, 5, 5, 5);
        assertEquals(MealTier.BASIC, r.tier());
        assertEquals(CateringServiceEvaluator.REASON_NO_EXPECTED_MEALS, r.reason());
        assertEquals(0, r.expectedMeals());
        assertEquals(5, r.servedMeals());
        assertEquals(0.0, r.totalCoverage(), 0.0);
        assertEquals(0.0, r.topCoverage(), 0.0);
        assertEquals(0.6, r.multiplier(), 1e-12);

        // Even with every numeric threshold at 0, "no meal due" can never be TOP.
        CateringServiceEvaluator lenient = new CateringServiceEvaluator(
                settings(0, 0.0, 0.0, 0.6, 1.0, 3.0),
                new CateringServiceEvaluator.Thresholds(0.0, 0.0, 0.0));
        CateringEvaluation stillBasic = lenient.evaluateByCounts(0, 3, 3, 3);
        assertEquals(MealTier.BASIC, stillBasic.tier());
        assertEquals(CateringServiceEvaluator.REASON_NO_EXPECTED_MEALS, stillBasic.reason());
    }

    // ------------------------------------------------------------------ configurable thresholds

    @Test
    void qualityThresholdsAreConfigurable() {
        // 5 expected, 4 served (coverage 0.8), 3 quality-or-better (quality ratio 0.75), no top.
        assertEquals(MealTier.QUALITY, EV.evaluateByCounts(5, 4, 3, 0).tier());

        CateringServiceEvaluator strictCoverage = new CateringServiceEvaluator(FreightSettings.DEFAULTS,
                new CateringServiceEvaluator.Thresholds(0.9, 0.5));
        assertEquals(MealTier.BASIC, strictCoverage.evaluateByCounts(5, 4, 3, 0).tier());

        CateringServiceEvaluator strictRatio = new CateringServiceEvaluator(FreightSettings.DEFAULTS,
                new CateringServiceEvaluator.Thresholds(0.6, 0.8));
        assertEquals(MealTier.BASIC, strictRatio.evaluateByCounts(5, 4, 3, 0).tier());

        CateringServiceEvaluator relaxed = new CateringServiceEvaluator(FreightSettings.DEFAULTS,
                new CateringServiceEvaluator.Thresholds(0.5, 0.5));
        CateringEvaluation lowerBar = relaxed.evaluateByCounts(5, 3, 2, 0); // coverage 0.6, ratio 0.667
        assertEquals(MealTier.QUALITY, lowerBar.tier());
        assertEquals(1.0, lowerBar.multiplier(), 1e-12);
    }

    @Test
    void topThresholdsComeFromFreightSettings() {
        // 560 blocks -> 2 expected meals; 1 top + 1 quality: coverage 1.0, top ratio 0.5.
        List<MealTier> twoMeals = List.of(TOP, QUALITY);
        CateringEvaluation defaultSettings = EV.evaluate(560.0, twoMeals);
        assertEquals(2, defaultSettings.expectedMeals());
        assertEquals(MealTier.QUALITY, defaultSettings.tier()); // 2 expected < 4

        FreightSettings shorterTop = settings(2, 0.5, 0.5, 0.6, 1.0, 3.0);
        CateringEvaluation custom = new CateringServiceEvaluator(shorterTop).evaluate(560.0, twoMeals);
        assertEquals(MealTier.TOP, custom.tier());
        assertEquals(3.0, custom.multiplier(), 1e-12);

        // 840 blocks -> 3 expected, 2 served (coverage 0.667) fails a 0.9 coverage requirement for TOP.
        FreightSettings stricterCoverage = settings(2, 0.9, 0.5, 0.6, 1.0, 3.0);
        CateringEvaluation fallback = new CateringServiceEvaluator(stricterCoverage).evaluate(840.0, twoMeals);
        assertEquals(MealTier.QUALITY, fallback.tier());
        assertEquals(1.0, fallback.multiplier(), 1e-12);
    }

    @Test
    void optionalTopCoverageThresholdCanTightenTop() {
        // 4 expected, 4 served, 3 top: coverage 1.0, top ratio 0.75, top coverage 0.75.
        assertEquals(MealTier.TOP, EV.evaluateByCounts(4, 4, 4, 3).tier());

        CateringServiceEvaluator requiresHighTopCoverage = new CateringServiceEvaluator(FreightSettings.DEFAULTS,
                new CateringServiceEvaluator.Thresholds(0.6, 0.5, 0.9));
        CateringEvaluation r = requiresHighTopCoverage.evaluateByCounts(4, 4, 4, 3);
        assertEquals(0.75, r.topCoverage(), 1e-12);
        assertEquals(MealTier.QUALITY, r.tier()); // falls back to QUALITY, not BASIC
        assertEquals(1.0, r.multiplier(), 1e-12);
        assertEquals(MealTier.TOP, requiresHighTopCoverage.evaluateByCounts(4, 4, 4, 4).tier());
    }

    @Test
    void exactBoundaryValuesPassAndJustBelowDoNot() {
        // 10 expected; 8 top meals served -> total coverage is exactly the 0.8 threshold.
        CateringEvaluation exactCoverage = EV.evaluateByCounts(10, 8, 8, 8);
        assertEquals(0.8, exactCoverage.totalCoverage(), 1e-12);
        assertEquals(MealTier.TOP, exactCoverage.tier());

        // 10 expected; 10 served, 6 top -> top ratio is exactly the 0.6 threshold.
        CateringEvaluation exactTopRatio = EV.evaluateByCounts(10, 10, 7, 6);
        assertEquals(1.0, exactTopRatio.totalCoverage(), 0.0);
        assertEquals(0.6, exactTopRatio.topRatio(), 1e-12);
        assertEquals(MealTier.TOP, exactTopRatio.tier());

        // Coverage 0.7: TOP fails, QUALITY still met (coverage 0.7 >= 0.6, quality ratio 1.0).
        CateringEvaluation lowCoverage = EV.evaluateByCounts(10, 7, 7, 7);
        assertEquals(0.7, lowCoverage.totalCoverage(), 1e-12);
        assertEquals(MealTier.QUALITY, lowCoverage.tier());

        // Top ratio 0.5: coverage 1.0, but TOP fails -> QUALITY.
        CateringEvaluation lowTopRatio = EV.evaluateByCounts(10, 10, 10, 5);
        assertEquals(0.5, lowTopRatio.topRatio(), 1e-12);
        assertEquals(MealTier.QUALITY, lowTopRatio.tier());

        // Exactly 4 expected meals with full top service is the minimum long-haul TOP.
        assertEquals(MealTier.TOP, EV.evaluateByCounts(4, 4, 4, 4).tier());
        // 3 expected meals never reach TOP, even with perfect top service.
        assertEquals(MealTier.QUALITY, EV.evaluateByCounts(3, 3, 3, 3).tier());
    }

    @Test
    void multipliersComeFromFreightSettings() {
        FreightSettings custom = settings(4, 0.8, 0.6, 0.5, 1.2, 3.5);
        CateringServiceEvaluator ev = new CateringServiceEvaluator(custom);

        CateringEvaluation basic = ev.evaluateByCounts(10, 0, 0, 0);
        assertEquals(MealTier.BASIC, basic.tier());
        assertEquals(0.5, basic.multiplier(), 1e-12);

        CateringEvaluation quality = ev.evaluateByCounts(10, 10, 5, 0); // quality ratio 0.5
        assertEquals(MealTier.QUALITY, quality.tier());
        assertEquals(1.2, quality.multiplier(), 1e-12);

        CateringEvaluation top = ev.evaluateByCounts(10, 10, 10, 8);
        assertEquals(MealTier.TOP, top.tier());
        assertEquals(3.5, top.multiplier(), 1e-12);
    }

    // ------------------------------------------------------------------ API equivalence and validation

    @Test
    void evaluateByCountsMatchesMealListEvaluation() {
        List<MealTier> list = List.of(TOP, TOP, TOP, QUALITY);
        CateringEvaluation fromList = EV.evaluate(1120.0, list);
        CateringEvaluation fromCounts = EV.evaluateByCounts(4, 4, 4, 3);
        assertEquals(fromCounts, fromList);
        assertEquals(fromList, EV.evaluate(1120.0, TOP, TOP, TOP, QUALITY)); // varargs overload
        assertEquals(MealTier.TOP, fromList.tier());
        assertEquals(3.0, fromList.multiplier(), 1e-12);
    }

    @Test
    void invalidRouteDistanceAndCountsAreRejected() {
        List<MealTier> none = List.of();
        assertThrows(IllegalArgumentException.class, () -> EV.evaluate(-1.0, none));
        assertThrows(IllegalArgumentException.class, () -> EV.evaluate(Double.NaN, none));
        assertThrows(IllegalArgumentException.class, () -> EV.evaluate(Double.POSITIVE_INFINITY, none));
        assertThrows(IllegalArgumentException.class, () -> EV.expectedMeals(-0.1));
        assertThrows(NullPointerException.class, () -> EV.evaluate(280.0, (List<MealTier>) null));
        assertThrows(IllegalArgumentException.class, () -> EV.evaluate(280.0, Arrays.asList(TOP, null)));
        assertThrows(IllegalArgumentException.class, () -> EV.evaluate(280.0, TOP, null));

        assertThrows(IllegalArgumentException.class, () -> EV.evaluateByCounts(-1, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> EV.evaluateByCounts(4, -1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> EV.evaluateByCounts(4, 4, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> EV.evaluateByCounts(4, 4, 4, -1));
        assertThrows(IllegalArgumentException.class, () -> EV.evaluateByCounts(4, 2, 3, 0)); // quality > served
        assertThrows(IllegalArgumentException.class, () -> EV.evaluateByCounts(4, 4, 2, 3)); // top > quality
    }

    @Test
    void invalidConstructorArgumentsAreRejected() {
        assertThrows(NullPointerException.class, () -> new CateringServiceEvaluator(null));
        assertThrows(NullPointerException.class,
                () -> new CateringServiceEvaluator(FreightSettings.DEFAULTS, null));
        assertThrows(IllegalArgumentException.class, () -> new CateringServiceEvaluator(FreightSettings.DEFAULTS,
                CateringServiceEvaluator.Thresholds.DEFAULTS, 0.0, 200));
        assertThrows(IllegalArgumentException.class, () -> new CateringServiceEvaluator(FreightSettings.DEFAULTS,
                CateringServiceEvaluator.Thresholds.DEFAULTS, -28.0, 200));
        assertThrows(IllegalArgumentException.class, () -> new CateringServiceEvaluator(FreightSettings.DEFAULTS,
                CateringServiceEvaluator.Thresholds.DEFAULTS, Double.NaN, 200));
        assertThrows(IllegalArgumentException.class, () -> new CateringServiceEvaluator(FreightSettings.DEFAULTS,
                CateringServiceEvaluator.Thresholds.DEFAULTS, 28.0, 0));
        assertThrows(IllegalArgumentException.class, () -> new CateringServiceEvaluator(FreightSettings.DEFAULTS,
                CateringServiceEvaluator.Thresholds.DEFAULTS, 28.0, -5));
        assertThrows(IllegalArgumentException.class,
                () -> new CateringServiceEvaluator.Thresholds(-0.1, 0.5));
        assertThrows(IllegalArgumentException.class,
                () -> new CateringServiceEvaluator.Thresholds(0.5, 1.1));
        assertThrows(IllegalArgumentException.class,
                () -> new CateringServiceEvaluator.Thresholds(0.5, 0.5, Double.NaN));
        assertThrows(IllegalArgumentException.class,
                () -> CateringServiceEvaluator.expectedMeals(100.0, 0.0, 200));
        assertThrows(IllegalArgumentException.class,
                () -> CateringServiceEvaluator.expectedMeals(100.0, 28.0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> CateringServiceEvaluator.expectedMeals(-1.0, 28.0, 200));
    }

    @Test
    void evaluationRecordRejectsInvalidValues() {
        assertThrows(NullPointerException.class,
                () -> new CateringEvaluation(null, 1, 0, 0, 0, 0, 0, 0.6, "x"));
        assertThrows(NullPointerException.class,
                () -> new CateringEvaluation(MealTier.BASIC, 1, 0, 0, 0, 0, 0, 0.6, null));
        assertThrows(IllegalArgumentException.class,
                () -> new CateringEvaluation(MealTier.BASIC, -1, 0, 0, 0, 0, 0, 0.6, "x"));
        assertThrows(IllegalArgumentException.class,
                () -> new CateringEvaluation(MealTier.BASIC, 1, 0, 1.5, 0, 0, 0, 0.6, "x"));
        assertThrows(IllegalArgumentException.class,
                () -> new CateringEvaluation(MealTier.BASIC, 1, 0, 0, 0, 0, 0, -1.0, "x"));
    }
}

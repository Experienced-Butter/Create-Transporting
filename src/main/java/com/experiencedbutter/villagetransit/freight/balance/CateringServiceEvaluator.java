package com.experiencedbutter.villagetransit.freight.balance;

import com.experiencedbutter.villagetransit.freight.FreightSettings;

import java.util.List;
import java.util.Objects;

/**
 * Pure passenger catering service grading for v0.4 (rules section 6.2).
 *
 * <p>The grade depends on how far the traveller actually travelled and on how
 * many meals of each tier were served during the trip:</p>
 * <ul>
 *   <li>{@code expectedMeals} comes from the travelled distance using the same
 *       conversion as the full-value meal allowance in {@code food.MealAllowance}:
 *       {@code floor(routeDistance / (fullMealSpeed * feedIntervalTicks / 20) + 1e-9)}.
 *       The formula is copied here because {@code MealAllowance} pulls in the
 *       Minecraft-aware config class; this class stays plain Java for unit tests.</li>
 *   <li>{@code totalCoverage = min(1, servedMeals / expectedMeals)} (0 when expectedMeals == 0).</li>
 *   <li>{@code qualityRatio = min(1, qualityOrBetterMeals / max(1, servedMeals))}.</li>
 *   <li>{@code topRatio = min(1, topMeals / max(1, servedMeals))}.</li>
 *   <li>{@code topCoverage = min(1, topMeals / expectedMeals)} (0 when expectedMeals == 0).</li>
 * </ul>
 *
 * <p>Tier rules, evaluated in this order:</p>
 * <ol>
 *   <li>{@code expectedMeals <= 0} (no meal was due, e.g. a very short hop) -&gt; BASIC.</li>
 *   <li>TOP when {@code expectedMeals >= settings.topCateringMinExpectedMeals()}
 *       <em>and</em> {@code totalCoverage >= settings.topCateringMinCoverage()}
 *       <em>and</em> {@code topRatio >= settings.topCateringMinTopRatio()}
 *       <em>and</em> {@code topCoverage >= thresholds.topMinTopCoverage()}.</li>
 *   <li>QUALITY when {@code totalCoverage >= thresholds.qualityMinCoverage()}
 *       <em>and</em> {@code qualityRatio >= thresholds.qualityMinQualityRatio()}.</li>
 *   <li>Otherwise BASIC.</li>
 * </ol>
 *
 * <p>Because TOP requires both a minimum number of expected meals and a minimum
 * top ratio over everything served, a short trip cannot reach TOP with a single
 * top meal, and a single top meal at the end of a long trip cannot reach TOP
 * either (it fails the ratio). Over-feeding is capped: coverage and top coverage
 * saturate at 1 and extra plain meals only dilute the ratios.</p>
 *
 * <p>The default thresholds are 4 expected meals, 0.8 total coverage and 0.6 top
 * ratio (from {@link FreightSettings#DEFAULTS}) plus 0.6 total coverage and 0.5
 * quality-or-better ratio for QUALITY. Output multipliers are read from the
 * settings ({@code passengerBasicMultiplier}, {@code passengerQualityMultiplier},
 * {@code passengerTopMultiplier}; defaults 0.6 / 1.0 / 3.0).</p>
 */
public final class CateringServiceEvaluator {

    /** Default train speed in blocks/second used for expected meals (mirrors catering.fullMealSpeed). */
    public static final double DEFAULT_FULL_MEAL_SPEED = 28.0d;
    /** Default feeding period in ticks (mirrors food.feedIntervalTicks, 200 ticks = 10 s). */
    public static final int DEFAULT_FEED_INTERVAL_TICKS = 200;

    /** Default minimum total coverage for QUALITY. */
    public static final double DEFAULT_QUALITY_MIN_COVERAGE = 0.6d;
    /** Default minimum share of QUALITY-or-better meals among all served meals for QUALITY. */
    public static final double DEFAULT_QUALITY_MIN_QUALITY_RATIO = 0.5d;
    /** Default minimum top coverage; 0 means "not enforced separately" (top ratio already guards it). */
    public static final double DEFAULT_TOP_MIN_TOP_COVERAGE = 0.0d;

    private static final double TICKS_PER_SECOND = 20.0d;
    private static final double EXPECTED_MEALS_EPSILON = 1e-9d;

    public static final String REASON_NO_EXPECTED_MEALS = "NO_EXPECTED_MEALS";
    public static final String REASON_TOP_THRESHOLDS_MET = "TOP_THRESHOLDS_MET";
    public static final String REASON_QUALITY_THRESHOLDS_MET = "QUALITY_THRESHOLDS_MET";
    public static final String REASON_BELOW_QUALITY_THRESHOLDS = "BELOW_QUALITY_THRESHOLDS";

    /**
     * Tunable thresholds that are not already part of {@link FreightSettings}.
     *
     * @param qualityMinCoverage      minimum total coverage for QUALITY (default 0.6)
     * @param qualityMinQualityRatio  minimum QUALITY-or-better share of served meals for QUALITY
     *                                (default 0.5; TOP meals count as quality-or-better)
     * @param topMinTopCoverage       minimum top coverage (topMeals / expectedMeals) additionally
     *                                required for TOP; default 0.0 = rely on the top ratio
     */
    public record Thresholds(double qualityMinCoverage, double qualityMinQualityRatio,
                             double topMinTopCoverage) {

        public static final Thresholds DEFAULTS = new Thresholds(
                DEFAULT_QUALITY_MIN_COVERAGE, DEFAULT_QUALITY_MIN_QUALITY_RATIO, DEFAULT_TOP_MIN_TOP_COVERAGE);

        public Thresholds {
            requireUnitInterval(qualityMinCoverage, "qualityMinCoverage");
            requireUnitInterval(qualityMinQualityRatio, "qualityMinQualityRatio");
            requireUnitInterval(topMinTopCoverage, "topMinTopCoverage");
        }

        /** Convenience constructor with the optional top coverage guard disabled. */
        public Thresholds(double qualityMinCoverage, double qualityMinQualityRatio) {
            this(qualityMinCoverage, qualityMinQualityRatio, DEFAULT_TOP_MIN_TOP_COVERAGE);
        }
    }

    private final FreightSettings settings;
    private final Thresholds thresholds;
    private final double fullMealSpeed;
    private final int feedIntervalTicks;

    public CateringServiceEvaluator(FreightSettings settings) {
        this(settings, Thresholds.DEFAULTS, DEFAULT_FULL_MEAL_SPEED, DEFAULT_FEED_INTERVAL_TICKS);
    }

    public CateringServiceEvaluator(FreightSettings settings, Thresholds thresholds) {
        this(settings, thresholds, DEFAULT_FULL_MEAL_SPEED, DEFAULT_FEED_INTERVAL_TICKS);
    }

    public CateringServiceEvaluator(FreightSettings settings, Thresholds thresholds,
                                    double fullMealSpeed, int feedIntervalTicks) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.thresholds = Objects.requireNonNull(thresholds, "thresholds");
        if (!Double.isFinite(fullMealSpeed) || fullMealSpeed <= 0.0d) {
            throw new IllegalArgumentException("fullMealSpeed must be finite and > 0: " + fullMealSpeed);
        }
        if (feedIntervalTicks <= 0) {
            throw new IllegalArgumentException("feedIntervalTicks must be > 0: " + feedIntervalTicks);
        }
        this.fullMealSpeed = fullMealSpeed;
        this.feedIntervalTicks = feedIntervalTicks;
    }

    /** Evaluator with the default freight settings, thresholds and meal distance conversion. */
    public static CateringServiceEvaluator withDefaults() {
        return new CateringServiceEvaluator(FreightSettings.DEFAULTS);
    }

    public FreightSettings settings() {
        return settings;
    }

    public Thresholds thresholds() {
        return thresholds;
    }

    /**
     * Number of meals due for {@code routeDistance} blocks, using this evaluator's
     * speed and feeding interval. Same formula as {@code MealAllowance.fullMeals}:
     * {@code floor((distance / speed) / (feedIntervalTicks / 20.0) + 1e-9)}.
     *
     * @throws IllegalArgumentException if the distance is negative, NaN or infinite
     */
    public int expectedMeals(double routeDistance) {
        return expectedMeals(routeDistance, fullMealSpeed, feedIntervalTicks);
    }

    /** Static form of {@link #expectedMeals(double)} with explicit conversion parameters. */
    public static int expectedMeals(double routeDistance, double fullMealSpeed, int feedIntervalTicks) {
        if (!Double.isFinite(routeDistance) || routeDistance < 0.0d) {
            throw new IllegalArgumentException("routeDistance must be finite and >= 0: " + routeDistance);
        }
        if (!Double.isFinite(fullMealSpeed) || fullMealSpeed <= 0.0d) {
            throw new IllegalArgumentException("fullMealSpeed must be finite and > 0: " + fullMealSpeed);
        }
        if (feedIntervalTicks <= 0) {
            throw new IllegalArgumentException("feedIntervalTicks must be > 0: " + feedIntervalTicks);
        }
        if (!(routeDistance > 0.0d)) {
            return 0;
        }
        double travelSeconds = routeDistance / fullMealSpeed;
        double intervalSeconds = feedIntervalTicks / TICKS_PER_SECOND;
        return (int) Math.floor(travelSeconds / intervalSeconds + EXPECTED_MEALS_EPSILON);
    }

    /**
     * Grades a trip from its actual travelled distance and the meals served during it.
     * The order of the list is irrelevant: only counts per tier matter (the rules
     * cannot tell when a meal was served, so TOP is guarded by coverage and ratio).
     *
     * @param routeDistance actual travelled distance in blocks; finite and &gt;= 0
     * @param meals         served meals in any order; may be empty, must not be null or contain null
     */
    public CateringEvaluation evaluate(double routeDistance, List<MealTier> meals) {
        Objects.requireNonNull(meals, "meals");
        int expected = expectedMeals(routeDistance);
        int served = meals.size();
        int qualityOrBetter = 0;
        int top = 0;
        for (MealTier meal : meals) {
            if (meal == null) {
                throw new IllegalArgumentException("meals must not contain null");
            }
            if (meal.isQualityOrBetter()) {
                qualityOrBetter++;
            }
            if (meal == MealTier.TOP) {
                top++;
            }
        }
        return evaluateByCounts(expected, served, qualityOrBetter, top);
    }

    /** Varargs convenience overload of {@link #evaluate(double, List)}. */
    public CateringEvaluation evaluate(double routeDistance, MealTier... meals) {
        Objects.requireNonNull(meals, "meals");
        int qualityOrBetter = 0;
        int top = 0;
        for (MealTier meal : meals) {
            if (meal == null) {
                throw new IllegalArgumentException("meals must not contain null");
            }
            if (meal.isQualityOrBetter()) {
                qualityOrBetter++;
            }
            if (meal == MealTier.TOP) {
                top++;
            }
        }
        return evaluateByCounts(expectedMeals(routeDistance), meals.length, qualityOrBetter, top);
    }

    /**
     * Grades a trip from aggregate counts.
     *
     * @param expectedMeals        meals due for the travelled distance; &gt;= 0 (0 means none due)
     * @param servedMeals          total meals served; &gt;= 0
     * @param qualityOrBetterMeals served meals of tier QUALITY or TOP (TOP included); 0..servedMeals
     * @param topMeals             served meals of tier TOP; 0..qualityOrBetterMeals
     * @throws IllegalArgumentException for negative or inconsistent counts
     */
    public CateringEvaluation evaluateByCounts(int expectedMeals, int servedMeals,
                                               int qualityOrBetterMeals, int topMeals) {
        if (expectedMeals < 0) {
            throw new IllegalArgumentException("expectedMeals must be >= 0: " + expectedMeals);
        }
        if (servedMeals < 0) {
            throw new IllegalArgumentException("servedMeals must be >= 0: " + servedMeals);
        }
        if (qualityOrBetterMeals < 0) {
            throw new IllegalArgumentException("qualityOrBetterMeals must be >= 0: " + qualityOrBetterMeals);
        }
        if (topMeals < 0) {
            throw new IllegalArgumentException("topMeals must be >= 0: " + topMeals);
        }
        if (qualityOrBetterMeals > servedMeals) {
            throw new IllegalArgumentException(
                    "qualityOrBetterMeals (" + qualityOrBetterMeals + ") must not exceed servedMeals (" + servedMeals + ")");
        }
        if (topMeals > qualityOrBetterMeals) {
            throw new IllegalArgumentException(
                    "topMeals (" + topMeals + ") must not exceed qualityOrBetterMeals (" + qualityOrBetterMeals + ")");
        }

        double totalCoverage = ratioOrZero(servedMeals, expectedMeals);
        double qualityRatio = ratioOrZero(qualityOrBetterMeals, servedMeals);
        double topRatio = ratioOrZero(topMeals, servedMeals);
        double topCoverage = ratioOrZero(topMeals, expectedMeals);

        MealTier tier;
        String reason;
        if (expectedMeals <= 0) {
            tier = MealTier.BASIC;
            reason = REASON_NO_EXPECTED_MEALS;
        } else {
            boolean topMet = expectedMeals >= settings.topCateringMinExpectedMeals()
                    && totalCoverage >= settings.topCateringMinCoverage()
                    && topRatio >= settings.topCateringMinTopRatio()
                    && topCoverage >= thresholds.topMinTopCoverage();
            boolean qualityMet = totalCoverage >= thresholds.qualityMinCoverage()
                    && qualityRatio >= thresholds.qualityMinQualityRatio();
            if (topMet) {
                tier = MealTier.TOP;
                reason = REASON_TOP_THRESHOLDS_MET;
            } else if (qualityMet) {
                tier = MealTier.QUALITY;
                reason = REASON_QUALITY_THRESHOLDS_MET;
            } else {
                tier = MealTier.BASIC;
                reason = REASON_BELOW_QUALITY_THRESHOLDS;
            }
        }

        double multiplier = switch (tier) {
            case BASIC -> settings.passengerBasicMultiplier();
            case QUALITY -> settings.passengerQualityMultiplier();
            case TOP -> settings.passengerTopMultiplier();
        };
        return new CateringEvaluation(tier, expectedMeals, servedMeals, totalCoverage, qualityRatio,
                topRatio, topCoverage, multiplier, reason);
    }

    private static double clamp01(double value) {
        return Math.max(0.0d, Math.min(1.0d, value));
    }

    private static double ratioOrZero(int numerator, int denominator) {
        return denominator <= 0 ? 0.0d : clamp01((double) numerator / denominator);
    }

    private static void requireUnitInterval(double value, String name) {
        if (Double.isNaN(value) || value < 0.0d || value > 1.0d) {
            throw new IllegalArgumentException(name + " must be in [0, 1]: " + value);
        }
    }
}

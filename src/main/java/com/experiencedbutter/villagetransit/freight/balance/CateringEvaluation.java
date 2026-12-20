package com.experiencedbutter.villagetransit.freight.balance;

import java.util.Objects;

/**
 * Result of grading the catering service of one passenger trip (v0.4 rules section 6.2).
 *
 * <p>All ratios are clamped to [0, 1] and are capped: feeding more meals than the
 * trip requires can never push a ratio above 1 nor stack the multiplier. The
 * {@code multiplier} is only the target reward multiplier for the achieved tier;
 * this record never touches any wallet.</p>
 *
 * @param tier            achieved service tier (BASIC / QUALITY / TOP)
 * @param expectedMeals   number of meals expected for the actual travelled distance
 * @param servedMeals     number of meals actually served (may exceed expectedMeals)
 * @param totalCoverage   min(1, servedMeals / expectedMeals); 0 when expectedMeals == 0
 * @param qualityRatio    min(1, qualityOrBetterMeals / servedMeals); 0 when servedMeals == 0
 * @param topRatio        min(1, topMeals / servedMeals); 0 when servedMeals == 0
 * @param topCoverage     min(1, topMeals / expectedMeals); 0 when expectedMeals == 0
 * @param multiplier      target multiplier of the tier (basic / quality / top, defaults 0.6 / 1.0 / 3.0)
 * @param reason          machine-readable reason code (see constants on {@link CateringServiceEvaluator})
 */
public record CateringEvaluation(
        MealTier tier,
        int expectedMeals,
        int servedMeals,
        double totalCoverage,
        double qualityRatio,
        double topRatio,
        double topCoverage,
        double multiplier,
        String reason
) {
    private static final double EPS = 1e-9d;

    public CateringEvaluation {
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(reason, "reason");
        if (expectedMeals < 0) {
            throw new IllegalArgumentException("expectedMeals must be >= 0: " + expectedMeals);
        }
        if (servedMeals < 0) {
            throw new IllegalArgumentException("servedMeals must be >= 0: " + servedMeals);
        }
        requireUnitInterval(totalCoverage, "totalCoverage");
        requireUnitInterval(qualityRatio, "qualityRatio");
        requireUnitInterval(topRatio, "topRatio");
        requireUnitInterval(topCoverage, "topCoverage");
        if (!Double.isFinite(multiplier) || multiplier < 0.0d) {
            throw new IllegalArgumentException("multiplier must be finite and >= 0: " + multiplier);
        }
    }

    private static void requireUnitInterval(double value, String name) {
        if (Double.isNaN(value) || value < -EPS || value > 1.0d + EPS) {
            throw new IllegalArgumentException(name + " must be in [0, 1]: " + value);
        }
    }
}

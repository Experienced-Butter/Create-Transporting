package com.experiencedbutter.villagetransit.freight.balance;

/**
 * Per-portion meal tier used by the v0.4 passenger catering service grading.
 *
 * <p>Kept in the {@code freight.balance} package so the pure balance rules do not
 * depend on the Minecraft-aware {@code food} package. {@code QUALITY} and above
 * count towards the "quality or better" ratio.</p>
 */
public enum MealTier {
    /** Plain / ordinary food: counts towards coverage only. */
    BASIC,
    /** Quality meal: counts towards coverage and the quality-or-better ratio. */
    QUALITY,
    /** Top-tier meal or fine drink: counts towards coverage, quality ratio and top ratio. */
    TOP;

    /** True for QUALITY and TOP. */
    public boolean isQualityOrBetter() {
        return this != BASIC;
    }
}

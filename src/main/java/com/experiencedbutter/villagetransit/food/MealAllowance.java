package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.config.VTConfig;

import java.util.List;

/**
 * Distance-based meal payout allowance.
 *
 * <p>The old flat "first 3 portions per traveller per trip" cap made long railway lines relatively less
 * valuable than short ones. Instead, the number of full-value portions is derived from the total
 * origin-to-destination distance: the number of feeding rounds a train running the whole way at full speed
 * would fit into that distance. Meals beyond that allowance are still eaten and paid, but at a configurable
 * ratio (default 0.5 = half value).</p>
 */
public final class MealAllowance {

    private MealAllowance() {
    }

    /** Number of full-value portions for a trip of {@code distance} blocks at {@code speedBlocksPerSecond}. */
    public static int fullMeals(double distance, double speedBlocksPerSecond, int feedIntervalTicks) {
        if (!(distance > 0.0) || !(speedBlocksPerSecond > 0.0) || feedIntervalTicks <= 0) {
            return 0;
        }
        double travelSeconds = distance / speedBlocksPerSecond;
        double intervalSeconds = feedIntervalTicks / 20.0;
        return (int) Math.floor(travelSeconds / intervalSeconds + 1e-9);
    }

    /**
     * Pays the recorded portions (in chronological order): the first {@link #fullMeals} portions at 100%,
     * every later portion multiplied by {@code overAllowanceRatio}.
     */
    public static long payout(List<Integer> portions, double distance, double speedBlocksPerSecond,
                              int feedIntervalTicks, double overAllowanceRatio) {
        if (portions == null || portions.isEmpty()) {
            return 0L;
        }
        int full = fullMeals(distance, speedBlocksPerSecond, feedIntervalTicks);
        double ratio = Math.max(0.0, Math.min(1.0, overAllowanceRatio));
        long total = 0L;
        for (int i = 0; i < portions.size(); i++) {
            Integer value = portions.get(i);
            if (value == null) {
                continue;
            }
            total += i < full ? value.longValue() : Math.round(value * ratio);
        }
        return total;
    }

    /** Convenience overload using the current server config. */
    public static long payout(List<Integer> portions, double distance) {
        return payout(portions, distance, VTConfig.cateringFullMealSpeed(),
                VTConfig.foodFeedIntervalTicks(), VTConfig.cateringOverAllowanceRatio());
    }
}
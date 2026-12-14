package com.experiencedbutter.villagetransit.aviation;

/**
 * Pure decision rules of the aviation economy. Kept free of Minecraft types so they can be unit-tested.
 */
public final class AviationRules {

    private AviationRules() {
    }

    /** A structure is an aircraft when its sampled clearance is strictly above the threshold. */
    public static boolean isAircraft(double maxClearance, int threshold) {
        return maxClearance > threshold;
    }

    /**
     * Route factor for aviation: the train route fatigue is softened by {@code scale}.
     * {@code scale = 0} disables fatigue for aviation, {@code scale = 1} equals the train curve.
     */
    public static double scaledRouteFactor(double trainFactor, double scale) {
        if (scale <= 0.0) {
            return 1.0;
        }
        if (scale >= 1.0) {
            return trainFactor;
        }
        return 1.0 - (1.0 - trainFactor) * scale;
    }

    /**
     * Full-cycle speed bonus: {@code 1 + bonus * (1 - e^(-(v-6)/16))}, clamped to {@code [1, 1 + bonus]}.
     *
     * @param ticks    whole dock-to-dock cycle in game ticks (at least 1 second is assumed)
     * @param distance average trip distance in blocks
     * @param bonus    maximum bonus (0 disables)
     */
    public static double speedFactor(long ticks, double distance, double bonus) {
        if (bonus <= 0.0 || distance <= 0.0) {
            return 1.0;
        }
        double seconds = Math.max(1.0, ticks / 20.0);
        double speed = distance / seconds;
        if (speed <= 6.0) {
            return 1.0;
        }
        double factor = 1.0 + bonus * (1.0 - Math.exp(-(speed - 6.0) / 16.0));
        return Math.min(1.0 + bonus, factor);
    }

    /**
     * Splits a total payout between the owner and the riders on board.
     *
     * <ul>
     *   <li>No riders: owner receives everything (and the rider parts are zero).</li>
     *   <li>Riders with an owner: owner gets {@code round(total * ownerShare)}, riders share the rest
     *       equally and the rounding remainder goes to the owner.</li>
     *   <li>Riders without an owner (unnamed structure, {@code requireNameplateOwner = false}):
     *       riders receive everything.</li>
     * </ul>
     *
     * @return {@code long[]{ownerTotal, eachRider, remainderToOwner}}
     */
    public static long[] splitTotal(long total, double ownerShare, boolean hasOwner, int riders) {
        if (riders <= 0) {
            return new long[] {total, 0L, 0L};
        }
        long owner = hasOwner ? Math.round(total * ownerShare) : 0L;
        long pool = total - owner;
        long each = pool / riders;
        long remainder = pool - each * riders;
        return new long[] {owner, each, remainder};
    }
}

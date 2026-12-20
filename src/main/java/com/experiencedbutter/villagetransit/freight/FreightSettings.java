package com.experiencedbutter.villagetransit.freight;

/**
 * Pure configuration values for the v0.4 freight system. All defaults mirror
 * {@code v0.4-RULES.md} and are intentionally decoupled from Minecraft so the
 * rules can be unit-tested without loading a world.
 *
 * <p>Times are wall-clock milliseconds so cooldowns / package expiry keep running
 * while chunks are unloaded or the server is offline. Order processing itself is
 * tick based ({@link #orderCycleTicks}).</p>
 */
public record FreightSettings(
        long nameCooldownMillis,
        long packageTimeoutMillis,
        long addressQuarantineMillis,
        long orderCycleTicks,
        int villageOutboundQueueLimit,
        int villageVillageAutoReissueLimit,
        double carrierPenaltyFreightMultiplier,
        double structureDriverPenaltyShare,
        int orderMaxLines,
        long maxUnitPrice,
        long maxOrderValue,
        double passengerBasicMultiplier,
        double passengerQualityMultiplier,
        double passengerTopMultiplier,
        int topCateringMinExpectedMeals,
        double topCateringMinCoverage,
        double topCateringMinTopRatio
) {
    public static final long DAY_MILLIS = 24L * 60L * 60L * 1000L;

    /** Defaults from v0.4-RULES.md. */
    public static final FreightSettings DEFAULTS = new FreightSettings(
            DAY_MILLIS,
            DAY_MILLIS,
            DAY_MILLIS,
            1200L,
            1024,
            1,
            2.0d,
            0.8d,
            8,
            2000L,
            100_000L,
            0.6d,
            1.0d,
            3.0d,
            4,
            0.8d,
            0.6d
    );

    public FreightSettings {
        requirePositive(nameCooldownMillis, "nameCooldownMillis");
        requirePositive(packageTimeoutMillis, "packageTimeoutMillis");
        requirePositive(addressQuarantineMillis, "addressQuarantineMillis");
        requirePositive(orderCycleTicks, "orderCycleTicks");
        if (villageOutboundQueueLimit < 0) {
            throw new IllegalArgumentException("villageOutboundQueueLimit must be >= 0");
        }
        if (villageVillageAutoReissueLimit < 0) {
            throw new IllegalArgumentException("villageVillageAutoReissueLimit must be >= 0");
        }
        requireNonNegative(carrierPenaltyFreightMultiplier, "carrierPenaltyFreightMultiplier");
        if (structureDriverPenaltyShare < 0.0d || structureDriverPenaltyShare > 1.0d) {
            throw new IllegalArgumentException("structureDriverPenaltyShare must be in [0, 1]");
        }
        if (orderMaxLines < 1) {
            throw new IllegalArgumentException("orderMaxLines must be >= 1");
        }
        if (maxUnitPrice < 0 || maxOrderValue < 0) {
            throw new IllegalArgumentException("price caps must be >= 0");
        }
        if (passengerBasicMultiplier < 0 || passengerQualityMultiplier < 0 || passengerTopMultiplier < 0) {
            throw new IllegalArgumentException("passenger multipliers must be >= 0");
        }
        if (topCateringMinExpectedMeals < 0) {
            throw new IllegalArgumentException("topCateringMinExpectedMeals must be >= 0");
        }
        requireUnitInterval(topCateringMinCoverage, "topCateringMinCoverage");
        requireUnitInterval(topCateringMinTopRatio, "topCateringMinTopRatio");
    }

    /** Share of a structure penalty charged to the structure owner (complement of the driver share). */
    public double structureOwnerPenaltyShare() {
        return 1.0d - structureDriverPenaltyShare;
    }

    private static void requirePositive(long value, String name) {
        if (value <= 0L) {
            throw new IllegalArgumentException(name + " must be > 0");
        }
    }

    private static void requireNonNegative(double value, String name) {
        if (Double.isNaN(value) || value < 0.0d) {
            throw new IllegalArgumentException(name + " must be >= 0");
        }
    }

    private static void requireUnitInterval(double value, String name) {
        if (Double.isNaN(value) || value < 0.0d || value > 1.0d) {
            throw new IllegalArgumentException(name + " must be in [0, 1]");
        }
    }
}

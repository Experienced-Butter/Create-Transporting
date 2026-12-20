package com.experiencedbutter.villagetransit.freight.balance;

import com.experiencedbutter.villagetransit.economy.RewardMath;

import java.util.Objects;

/**
 * Pure freight fare rules for v0.4 (rules section 6.1).
 *
 * <p>An order's freight fare uses the exact same distance curve, free distance,
 * route-fatigue factor and base fare as the passenger reward ({@link RewardMath}),
 * multiplied by a freight rate coefficient (default {@code 1.0}). The fare is
 * settled <strong>once per order</strong>: partial deliveries, split packages and
 * duplicate old/new packages never recalculate or re-charge it. There is
 * intentionally no per-package or per-item API here.</p>
 *
 * <p>Formula (identical to {@link RewardMath#payout} with patience base 1.0 and
 * patience per point 0.0, so no patience multiplier is applied):</p>
 * <pre>
 * distanceMultiplier = distance &lt;= freeDistance ? 1.0
 *     : 1.0 + cap * (1.0 - exp(-(distance - freeDistance) / max(1, distanceK)))
 * raw    = baseFare * distanceMultiplier * routeFactor * freightMultiplier
 * fare   = max(0, round(raw))        // Math.round, same as RewardMath
 * </pre>
 *
 * <p>This class only computes the freight fee. It does not apply the 2x reissue
 * failure penalty ({@code CarrierPenalty}) and it does not compute passenger
 * rewards. It is free of Minecraft types so it can be unit tested on a plain JVM.</p>
 */
public final class FreightFareCalculator {

    /** Passenger reference base fare ({@code reward.baseTravel} = 20 cents). */
    public static final double DEFAULT_BASE_FARE = 20.0d;
    /** No distance bonus at or below this many blocks (same as {@code reward.freeDistance}). */
    public static final int DEFAULT_FREE_DISTANCE = 256;
    /** Saturation constant of the distance curve (same as {@code reward.distanceK}). */
    public static final int DEFAULT_DISTANCE_K = 256;
    /** Maximum distance bonus multiplier (same as {@code reward.capTravel}). */
    public static final double DEFAULT_DISTANCE_BONUS_CAP = 2.0d;
    /** Freight rate coefficient: 1.0 = same price as an equivalent passenger trip. */
    public static final double DEFAULT_FREIGHT_MULTIPLIER = 1.0d;

    /**
     * Route-fatigue factor semantics: 1.0 = fresh route, 0.0 = fully fatigued / free.
     * Values below 0 are rejected; values above 1.0 are clamped to 1.0 because a
     * fatigued route must never pay more than a fresh one.
     */
    public static final double ROUTE_FACTOR_MIN = 0.0d;
    public static final double ROUTE_FACTOR_MAX = 1.0d;

    /**
     * Explicitly configurable fare inputs. All values are validated so a bad
     * config fails fast instead of silently producing negative or NaN fares.
     */
    public record Config(double baseFare, int freeDistance, int distanceK,
                         double distanceBonusCap, double freightMultiplier) {

        /** Passenger-aligned defaults (base 20, free 256, k 256, cap 2.0, multiplier 1.0). */
        public static final Config DEFAULTS = new Config(
                DEFAULT_BASE_FARE, DEFAULT_FREE_DISTANCE, DEFAULT_DISTANCE_K,
                DEFAULT_DISTANCE_BONUS_CAP, DEFAULT_FREIGHT_MULTIPLIER);

        public Config {
            if (!Double.isFinite(baseFare) || baseFare < 0.0d) {
                throw new IllegalArgumentException("baseFare must be finite and >= 0: " + baseFare);
            }
            if (freeDistance < 0) {
                throw new IllegalArgumentException("freeDistance must be >= 0: " + freeDistance);
            }
            if (distanceK < 1) {
                throw new IllegalArgumentException("distanceK must be >= 1: " + distanceK);
            }
            if (!Double.isFinite(distanceBonusCap) || distanceBonusCap < 0.0d) {
                throw new IllegalArgumentException("distanceBonusCap must be finite and >= 0: " + distanceBonusCap);
            }
            if (!Double.isFinite(freightMultiplier) || freightMultiplier < 0.0d) {
                throw new IllegalArgumentException("freightMultiplier must be finite and >= 0: " + freightMultiplier);
            }
        }

        /** Returns a copy with only the freight rate coefficient replaced. */
        public Config withFreightMultiplier(double multiplier) {
            return new Config(baseFare, freeDistance, distanceK, distanceBonusCap, multiplier);
        }
    }

    private final Config config;

    public FreightFareCalculator(Config config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    /** Calculator with the passenger-aligned default config (freight multiplier 1.0). */
    public static FreightFareCalculator withDefaults() {
        return new FreightFareCalculator(Config.DEFAULTS);
    }

    /** Calculator using the default passenger parameters and a custom freight multiplier. */
    public static FreightFareCalculator withFreightMultiplier(double freightMultiplier) {
        return new FreightFareCalculator(Config.DEFAULTS.withFreightMultiplier(freightMultiplier));
    }

    public Config config() {
        return config;
    }

    /**
     * Freight fee for one order with a fresh route ({@code routeFactor = 1.0}).
     * Call this once per order at settlement; never per package or per item.
     */
    public long freightFee(double distance) {
        return freightFee(distance, ROUTE_FACTOR_MAX);
    }

    /**
     * Freight fee for one order.
     *
     * @param distance     actual route distance in blocks; must be finite and &gt;= 0
     *                     (0 is valid and pays the base fare without any distance bonus)
     * @param routeFactor  route-fatigue factor in [0, 1]; 1.0 = fresh route.
     *                     Negative / non-finite values are rejected, values &gt; 1.0 are clamped to 1.0
     * @return non-negative fare in the same currency unit as the passenger reward (cents)
     */
    public long freightFee(double distance, double routeFactor) {
        return freightFee(distance, routeFactor, config);
    }

    /** Pure static form of {@link #freightFee(double, double)}. */
    public static long freightFee(double distance, double routeFactor, Config config) {
        Objects.requireNonNull(config, "config");
        if (!Double.isFinite(distance) || distance < 0.0d) {
            throw new IllegalArgumentException("distance must be finite and >= 0: " + distance);
        }
        double factor = normalizeRouteFactor(routeFactor);
        // Delegates to RewardMath so the distance curve stays identical to the passenger reward.
        double distanceMult = RewardMath.distanceMultiplier(
                distance, config.freeDistance(), config.distanceK(), config.distanceBonusCap());
        double value = config.baseFare() * distanceMult * factor * config.freightMultiplier();
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("freight fare overflowed for distance=" + distance);
        }
        return Math.max(0L, Math.round(value));
    }

    /** The distance bonus multiplier this calculator applies (1.0 up to and including the free distance). */
    public double distanceMultiplier(double distance) {
        if (!Double.isFinite(distance) || distance < 0.0d) {
            throw new IllegalArgumentException("distance must be finite and >= 0: " + distance);
        }
        return RewardMath.distanceMultiplier(
                distance, config.freeDistance(), config.distanceK(), config.distanceBonusCap());
    }

    /**
     * Validates and clamps a route-fatigue factor to [{@link #ROUTE_FACTOR_MIN}, {@link #ROUTE_FACTOR_MAX}].
     * Negative, NaN or infinite input is rejected; anything above 1.0 is treated as a fresh route.
     */
    public static double normalizeRouteFactor(double routeFactor) {
        if (!Double.isFinite(routeFactor) || routeFactor < ROUTE_FACTOR_MIN) {
            throw new IllegalArgumentException(
                    "routeFactor must be finite and >= " + ROUTE_FACTOR_MIN + ": " + routeFactor);
        }
        return Math.min(ROUTE_FACTOR_MAX, routeFactor);
    }
}

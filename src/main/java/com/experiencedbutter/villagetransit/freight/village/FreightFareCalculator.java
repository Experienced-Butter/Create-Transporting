package com.experiencedbutter.villagetransit.freight.village;

import java.util.Objects;
import java.util.Set;

/**
 * Pure freight-fare maths (v0.4-RULES 6.1). The fare uses the same shape as
 * the passenger payout formula in {@code economy/RewardMath} (base fare ×
 * distance curve with a free-distance dead zone × route fatigue), multiplied by
 * a freight rate factor (default 1.0):
 *
 * <pre>
 *   fare = baseFare
 *        * freightMultiplier
 *        * (1 + distanceCap * (1 - exp(-(distance - freeDistance) / distanceK)))   [0 extra within freeDistance]
 *        * max(fatigueFloor, 1 / (1 + fatigue / fatigueK))                          [1 when fatigue disabled]
 * </pre>
 *
 * <p>Distance is in blocks and fatigue is the same repeated-route fatigue
 * figure used by the passenger economy. The fare is <b>per order</b>: the API
 * has no package count, so splitting an order into several packages or having
 * old and new packages arrive never multiplies the fare. Use
 * {@link #settleOnce(String, long, Set)} to guarantee a single credit per order
 * id across repeated delivery callbacks; the village-to-village reissue penalty
 * is {@code 2 × fare} via {@link #penalty(long, double)}.</p>
 *
 * <p>No Minecraft types are referenced; the passenger economy layer can feed
 * its real base fare / distance / fatigue parameters into {@link Parameters}.</p>
 */
public final class FreightFareCalculator {

    /**
     * Fare parameters.
     *
     * @param baseFare            base fare per order, {@code >= 0}
     * @param freightMultiplier   freight rate factor (default 1.0), {@code >= 0}
     * @param freeDistance        dead zone in blocks: no distance bonus up to here, {@code >= 0}
     * @param distanceK           distance curve scale, {@code >= 1}
     * @param distanceCap         maximum extra distance multiplier (e.g. 0.75 -> up to 1.75x), {@code >= 0}
     * @param routeFatigueEnabled false -> fatigue ignored (factor 1.0)
     * @param routeFatigueK       fatigue scale, {@code > 0}
     * @param routeFatigueFloor   lowest fatigue factor, in {@code [0, 1]}
     */
    public record Parameters(
            long baseFare,
            double freightMultiplier,
            int freeDistance,
            int distanceK,
            double distanceCap,
            boolean routeFatigueEnabled,
            double routeFatigueK,
            double routeFatigueFloor
    ) {
        public Parameters {
            if (baseFare < 0L) {
                throw new IllegalArgumentException("baseFare must be >= 0");
            }
            requireNonNegativeFinite(freightMultiplier, "freightMultiplier");
            if (freeDistance < 0) {
                throw new IllegalArgumentException("freeDistance must be >= 0");
            }
            if (distanceK < 1) {
                throw new IllegalArgumentException("distanceK must be >= 1");
            }
            requireNonNegativeFinite(distanceCap, "distanceCap");
            if (!(routeFatigueK > 0.0d) || Double.isInfinite(routeFatigueK)) {
                throw new IllegalArgumentException("routeFatigueK must be a finite number > 0");
            }
            if (Double.isNaN(routeFatigueFloor) || routeFatigueFloor < 0.0d || routeFatigueFloor > 1.0d) {
                throw new IllegalArgumentException("routeFatigueFloor must be in [0, 1]");
            }
        }

        /** Defaults: base fare 40, freight multiplier 1.0, free 100 blocks, K 400, cap 0.75, fatigue K 5 / floor 0.35. */
        public static Parameters defaults() {
            return defaults(1.0d);
        }

        public static Parameters defaults(double freightMultiplier) {
            return new Parameters(40L, freightMultiplier, 100, 400, 0.75d, true, 5.0d, 0.35d);
        }
    }

    private final Parameters parameters;

    public FreightFareCalculator(Parameters parameters) {
        this.parameters = Objects.requireNonNull(parameters, "parameters");
    }

    public static FreightFareCalculator withDefaults() {
        return new FreightFareCalculator(Parameters.defaults());
    }

    public static FreightFareCalculator withDefaults(double freightMultiplier) {
        return new FreightFareCalculator(Parameters.defaults(freightMultiplier));
    }

    public Parameters parameters() {
        return parameters;
    }

    /**
     * Distance multiplier with a free-distance dead zone. {@code distance <= freeDistance}
     * yields exactly 1.0; beyond it the multiplier grows monotonically and is
     * bounded by {@code 1 + distanceCap}.
     *
     * @throws IllegalArgumentException if distance is negative, NaN or infinite
     */
    public static double distanceMultiplier(double distance, int freeDistance, int distanceK, double distanceCap) {
        requireNonNegativeFinite(distance, "distance");
        if (freeDistance < 0) {
            throw new IllegalArgumentException("freeDistance must be >= 0");
        }
        if (distanceK < 1) {
            throw new IllegalArgumentException("distanceK must be >= 1");
        }
        requireNonNegativeFinite(distanceCap, "distanceCap");
        if (distance <= freeDistance) {
            return 1.0d;
        }
        double excess = distance - freeDistance;
        return 1.0d + distanceCap * (1.0d - Math.exp(-excess / Math.max(1, distanceK)));
    }

    /**
     * Repeated-route fatigue factor in {@code [floor, 1.0]}; exactly 1.0 when
     * fatigue is disabled or zero.
     *
     * @throws IllegalArgumentException if fatigue is negative / NaN / infinite or parameters are invalid
     */
    public static double routeFactor(double fatigue, boolean enabled, double k, double floor) {
        requireNonNegativeFinite(fatigue, "fatigue");
        if (!(k > 0.0d) || Double.isInfinite(k)) {
            throw new IllegalArgumentException("fatigue k must be a finite number > 0");
        }
        if (Double.isNaN(floor) || floor < 0.0d || floor > 1.0d) {
            throw new IllegalArgumentException("fatigue floor must be in [0, 1]");
        }
        if (!enabled) {
            return 1.0d;
        }
        return Math.max(floor, 1.0d / (1.0d + fatigue / k));
    }

    /** Per-order fare on this route (once per order, independent of package count). */
    public long orderFare(double distance, double routeFatigue) {
        return orderFare(parameters, distance, routeFatigue);
    }

    /** Per-order fare with explicit parameters. */
    public static long orderFare(Parameters parameters, double distance, double routeFatigue) {
        Objects.requireNonNull(parameters, "parameters");
        double distanceFactor = distanceMultiplier(distance, parameters.freeDistance(), parameters.distanceK(),
                parameters.distanceCap());
        double fatigueFactor = routeFactor(routeFatigue, parameters.routeFatigueEnabled(),
                parameters.routeFatigueK(), parameters.routeFatigueFloor());
        double value = (double) parameters.baseFare()
                * parameters.freightMultiplier()
                * distanceFactor
                * fatigueFactor;
        if (!(value > 0.0d)) {
            return 0L;
        }
        return Math.max(0L, Math.round(value));
    }

    /**
     * Penalty derived from an already computed order fare, e.g. the
     * village-to-village first-carrier penalty {@code 2 × fare}.
     */
    public static long penalty(long orderFare, double penaltyMultiplier) {
        if (orderFare < 0L) {
            throw new IllegalArgumentException("orderFare must be >= 0");
        }
        requireNonNegativeFinite(penaltyMultiplier, "penaltyMultiplier");
        double value = (double) orderFare * penaltyMultiplier;
        if (!(value > 0.0d)) {
            return 0L;
        }
        return Math.round(value);
    }

    /**
     * Credits {@code orderFare} at most once per order id: adds the normalized
     * id to {@code settledOrderIds} and returns {@code orderFare} the first
     * time, {@code 0} for every later call (duplicate packages, partial
     * deliveries, old/new packages arriving together).
     */
    public static long settleOnce(String orderId, long orderFare, Set<String> settledOrderIds) {
        if (orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException("orderId must not be blank");
        }
        if (orderFare < 0L) {
            throw new IllegalArgumentException("orderFare must be >= 0");
        }
        Objects.requireNonNull(settledOrderIds, "settledOrderIds");
        if (!settledOrderIds.add(orderId.trim())) {
            return 0L;
        }
        return orderFare;
    }

    private static void requireNonNegativeFinite(double value, String name) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0.0d) {
            throw new IllegalArgumentException(name + " must be a finite number >= 0");
        }
    }
}

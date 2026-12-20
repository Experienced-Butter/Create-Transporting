package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.economy.RewardMath;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FreightFareCalculatorTest {

    @Test
    void distanceMultiplierHasFreeDeadZoneThenGrowsTowardsCap() {
        assertEquals(1.0d, FreightFareCalculator.distanceMultiplier(0, 100, 400, 0.75d), 1e-12);
        assertEquals(1.0d, FreightFareCalculator.distanceMultiplier(100, 100, 400, 0.75d), 1e-12);
        double justOver = FreightFareCalculator.distanceMultiplier(101, 100, 400, 0.75d);
        double mid = FreightFareCalculator.distanceMultiplier(600, 100, 400, 0.75d);
        double far = FreightFareCalculator.distanceMultiplier(5000, 100, 400, 0.75d);
        assertTrue(justOver > 1.0d);
        assertTrue(mid > justOver);
        assertTrue(far > mid);
        assertTrue(far <= 1.75d + 1e-12);
        assertTrue(FreightFareCalculator.distanceMultiplier(1.0e9d, 100, 400, 0.75d) <= 1.75d + 1e-12);
        // zero distance cap: no bonus at any distance
        assertEquals(1.0d, FreightFareCalculator.distanceMultiplier(10_000, 100, 400, 0.0d), 1e-12);
    }

    @Test
    void routeFactorHandlesFatigueToggleAndFloor() {
        assertEquals(1.0d, FreightFareCalculator.routeFactor(0, true, 5.0d, 0.35d), 1e-12);
        assertEquals(0.5d, FreightFareCalculator.routeFactor(5, true, 5.0d, 0.35d), 1e-12);
        assertEquals(0.35d, FreightFareCalculator.routeFactor(10_000, true, 5.0d, 0.35d), 1e-12);
        assertEquals(1.0d, FreightFareCalculator.routeFactor(10_000, false, 5.0d, 0.35d), 1e-12);
    }

    @Test
    void orderFareUsesBaseFreightMultiplierDistanceAndFatigue() {
        FreightFareCalculator calc = FreightFareCalculator.withDefaults();
        // Inside free distance, fresh route: exactly the base fare.
        assertEquals(40L, calc.orderFare(0, 0));
        assertEquals(40L, calc.orderFare(100, 0));
        // Freight multiplier scales linearly.
        assertEquals(60L, FreightFareCalculator.withDefaults(1.5d).orderFare(100, 0));
        // Longer route costs more.
        long mid = calc.orderFare(600, 0);
        long far = calc.orderFare(2000, 0);
        assertTrue(mid > 40L && far > mid);
        assertEquals(Math.round(40.0d * FreightFareCalculator.distanceMultiplier(600, 100, 400, 0.75d)), mid);
        // Fatigue halves the fare at fatigue == k (5) and bottoms out at the floor (0.35 -> 14).
        assertEquals(20L, calc.orderFare(100, 5.0d));
        assertEquals(14L, calc.orderFare(100, 1_000_000d));
        // Zero base fare stays zero.
        FreightFareCalculator zeroBase = new FreightFareCalculator(new FreightFareCalculator.Parameters(
                0L, 1.0d, 100, 400, 0.75d, true, 5.0d, 0.35d));
        assertEquals(0L, zeroBase.orderFare(10_000, 0));
    }

    @Test
    void fareMatchesThePassengerRewardMathCurve() {
        // Same distance curve / fatigue curve as economy/RewardMath with equal parameters.
        for (double distance : new double[]{0, 50, 100, 250, 1000, 8000}) {
            assertEquals(RewardMath.distanceMultiplier(distance, 100, 400, 0.75d),
                    FreightFareCalculator.distanceMultiplier(distance, 100, 400, 0.75d), 1e-12);
        }
        for (double fatigue : new double[]{0, 2, 5, 30}) {
            assertEquals(RewardMath.routeFactor(fatigue, true, 5.0d, 0.35d),
                    FreightFareCalculator.routeFactor(fatigue, true, 5.0d, 0.35d), 1e-12);
        }
        // Full formula equals RewardMath.payout with base=40, multiplier 1.0 and no patience bonus.
        double distance = 900;
        double fatigue = 4;
        long expected = Math.round(40.0d
                * RewardMath.distanceMultiplier(distance, 100, 400, 0.75d)
                * RewardMath.routeFactor(fatigue, true, 5.0d, 0.35d));
        assertEquals(expected, FreightFareCalculator.withDefaults().orderFare(distance, fatigue));
    }

    @Test
    void fareIsPerOrderAndSettledAtMostOncePerOrderId() {
        FreightFareCalculator calc = FreightFareCalculator.withDefaults();
        long fare = calc.orderFare(700, 3);
        // No package-count input exists: repeated calls for the same route give one identical per-order fare.
        assertEquals(fare, calc.orderFare(700, 3));

        Set<String> settled = new HashSet<>();
        assertEquals(fare, FreightFareCalculator.settleOnce("order-1", fare, settled));
        assertEquals(0L, FreightFareCalculator.settleOnce("order-1", fare, settled),
                "second package / partial delivery of the same order must not pay freight again");
        assertEquals(0L, FreightFareCalculator.settleOnce(" order-1 ", fare, settled));
        assertEquals(fare, FreightFareCalculator.settleOnce("order-2", fare, settled));
        assertEquals(2, settled.size());

        // Reissue failure penalty = 2x order fare.
        assertEquals(fare * 2L, FreightFareCalculator.penalty(fare, 2.0d));
        assertEquals(0L, FreightFareCalculator.penalty(0L, 2.0d));
        assertThrows(IllegalArgumentException.class, () -> FreightFareCalculator.penalty(-1L, 2.0d));
    }

    @Test
    void invalidInputsAreRejected() {
        FreightFareCalculator calc = FreightFareCalculator.withDefaults();
        assertThrows(IllegalArgumentException.class, () -> calc.orderFare(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> calc.orderFare(Double.NaN, 0));
        assertThrows(IllegalArgumentException.class, () -> calc.orderFare(100, -1));
        assertThrows(IllegalArgumentException.class, () -> FreightFareCalculator.distanceMultiplier(-5, 100, 400, 0.75d));

        assertThrows(IllegalArgumentException.class,
                () -> new FreightFareCalculator.Parameters(-1L, 1.0d, 100, 400, 0.75d, true, 5.0d, 0.35d));
        assertThrows(IllegalArgumentException.class,
                () -> new FreightFareCalculator.Parameters(40L, -1.0d, 100, 400, 0.75d, true, 5.0d, 0.35d));
        assertThrows(IllegalArgumentException.class,
                () -> new FreightFareCalculator.Parameters(40L, 1.0d, 100, 0, 0.75d, true, 5.0d, 0.35d));
        assertThrows(IllegalArgumentException.class,
                () -> new FreightFareCalculator.Parameters(40L, 1.0d, 100, 400, 0.75d, true, 0.0d, 0.35d));
        assertThrows(IllegalArgumentException.class,
                () -> new FreightFareCalculator.Parameters(40L, 1.0d, 100, 400, 0.75d, true, 5.0d, 1.5d));
        assertThrows(IllegalArgumentException.class, () -> FreightFareCalculator.settleOnce(" ", 10, new HashSet<>()));
        assertThrows(IllegalArgumentException.class, () -> FreightFareCalculator.settleOnce("o", -1, new HashSet<>()));
        assertThrows(NullPointerException.class, () -> FreightFareCalculator.settleOnce("o", 10, null));
    }
}

package com.experiencedbutter.villagetransit.freight.balance;

import com.experiencedbutter.villagetransit.economy.RewardMath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure tests for the v0.4 freight fare rules; run on a plain JVM without Minecraft.
 */
class FreightFareCalculatorTest {

    private static final FreightFareCalculator DEFAULTS = FreightFareCalculator.withDefaults();

    // ------------------------------------------------------------------ defaults and curve

    @Test
    void defaultsArePassengerAlignedAndExplicitlyConfigurable() {
        FreightFareCalculator.Config c = FreightFareCalculator.Config.DEFAULTS;
        assertEquals(20.0, c.baseFare(), 0.0);
        assertEquals(256, c.freeDistance());
        assertEquals(256, c.distanceK());
        assertEquals(2.0, c.distanceBonusCap(), 0.0);
        assertEquals(1.0, c.freightMultiplier(), 0.0);
        assertEquals(c, DEFAULTS.config());

        FreightFareCalculator.Config custom = new FreightFareCalculator.Config(35.0, 100, 50, 1.5, 0.8);
        assertEquals(0.8, custom.freightMultiplier(), 0.0);
        assertEquals(0.8, custom.withFreightMultiplier(0.8).freightMultiplier(), 0.0);
        assertEquals(35.0, custom.withFreightMultiplier(1.0).baseFare(), 0.0);
    }

    @Test
    void zeroAndShortDistancesPayOnlyTheBaseFare() {
        assertEquals(1.0, DEFAULTS.distanceMultiplier(0.0), 0.0);
        assertEquals(1.0, DEFAULTS.distanceMultiplier(50.0), 0.0);
        assertEquals(1.0, DEFAULTS.distanceMultiplier(256.0), 0.0);
        assertEquals(20L, DEFAULTS.freightFee(0.0));
        assertEquals(20L, DEFAULTS.freightFee(50.0));
        assertEquals(20L, DEFAULTS.freightFee(256.0));
        assertEquals(20L, DEFAULTS.freightFee(256.0, 1.0));
    }

    @Test
    void distanceBonusStartsAfterTheFreeDistanceAndGrows() {
        double near = DEFAULTS.distanceMultiplier(512.0);
        double far = DEFAULTS.distanceMultiplier(4096.0);
        assertTrue(near > 1.0);
        assertTrue(far > near);
        assertEquals(45L, DEFAULTS.freightFee(512.0));
        assertTrue(DEFAULTS.freightFee(4096.0) > DEFAULTS.freightFee(512.0));
    }

    @Test
    void longHaulSaturatesAtTheCap() {
        double cap = 1.0 + FreightFareCalculator.Config.DEFAULTS.distanceBonusCap();
        double huge = DEFAULTS.distanceMultiplier(1_000_000.0);
        assertTrue(huge <= cap + 1e-9);
        assertEquals(cap, huge, 1e-9);
        assertEquals(60L, DEFAULTS.freightFee(50_000.0));
        assertTrue(DEFAULTS.freightFee(1_000_000.0) <= Math.round(20.0 * cap));
    }

    @Test
    void roundingUsesMathRoundLikeRewardMath() {
        assertEquals(20L, DEFAULTS.freightFee(257.0));
        assertEquals(Math.round(20.0 * RewardMath.distanceMultiplier(1000.0, 256, 256, 2.0)),
                DEFAULTS.freightFee(1000.0));
        assertEquals(58L, DEFAULTS.freightFee(1000.0));
        assertEquals(20L, DEFAULTS.freightFee(0.0));
    }

    // ------------------------------------------------------------------ route factor and multiplier

    @Test
    void routeFactorScalesTheFareAndNeverExceedsAFreshRoute() {
        long fresh = DEFAULTS.freightFee(512.0, 1.0);
        assertEquals(45L, fresh);
        assertEquals(23L, DEFAULTS.freightFee(512.0, 0.5)); // 45.2848 * 0.5 = 22.6424 -> 23
        assertEquals(0L, DEFAULTS.freightFee(512.0, 0.0));
        assertEquals(fresh, DEFAULTS.freightFee(512.0, 1.5));
        assertEquals(fresh, DEFAULTS.freightFee(512.0, 10.0));
        assertEquals(1.0, FreightFareCalculator.normalizeRouteFactor(2.0), 0.0);
        assertEquals(0.8, FreightFareCalculator.normalizeRouteFactor(0.8), 0.0);
        assertEquals(0.0, FreightFareCalculator.normalizeRouteFactor(0.0), 0.0);
    }

    @Test
    void freightMultiplierScalesTheFare() {
        FreightFareCalculator x125 = FreightFareCalculator.withFreightMultiplier(1.25);
        assertEquals(1.25, x125.config().freightMultiplier(), 0.0);
        assertEquals(25L, x125.freightFee(100.0));
        assertEquals(57L, x125.freightFee(512.0)); // 45.2848 * 1.25 = 56.606 -> 57
        assertEquals(0L, FreightFareCalculator.withFreightMultiplier(0.0).freightFee(4096.0));

        FreightFareCalculator.Config configured = new FreightFareCalculator.Config(20.0, 256, 256, 2.0, 0.5);
        assertEquals(23L, new FreightFareCalculator(configured).freightFee(512.0));
    }

    @Test
    void customConfigIsExplicitlyHonoured() {
        FreightFareCalculator calc = new FreightFareCalculator(
                new FreightFareCalculator.Config(35.0, 100, 50, 1.5, 0.8));
        assertEquals(28L, calc.freightFee(100.0)); // 35 base * 1.0 distance * 0.8 multiplier
        double dm = RewardMath.distanceMultiplier(600.0, 100, 50, 1.5);
        long expected = Math.round(35.0 * dm * 1.0 * 0.8);
        assertEquals(expected, calc.freightFee(600.0));
        assertEquals(70L, calc.freightFee(600.0));
        assertEquals(56L, calc.freightFee(600.0, 0.8));
    }

    @Test
    void zeroFareInputsNeverProduceNegativeOrNonZeroFare() {
        FreightFareCalculator freeBase = new FreightFareCalculator(
                new FreightFareCalculator.Config(0.0, 256, 256, 2.0, 1.0));
        assertEquals(0L, freeBase.freightFee(10_000.0));
        assertEquals(0L, DEFAULTS.freightFee(10_000.0, 0.0));
        assertTrue(DEFAULTS.freightFee(1000.0, 0.3) >= 0L);
    }

    // ------------------------------------------------------------------ agreement with RewardMath

    @Test
    void matchesRewardMathForEquivalentPassengerConditions() {
        int[] distances = {0, 100, 256, 257, 512, 1000, 4096, 50_000};
        double[] factors = {1.0, 0.8, 0.5, 0.2};
        FreightFareCalculator calc = FreightFareCalculator.withDefaults();
        for (int d : distances) {
            for (double rf : factors) {
                long reward = RewardMath.payout(20.0, 0, d, rf, 256, 256, 2.0, 1.0, 0.0);
                assertEquals(reward, calc.freightFee(d, rf), "distance=" + d + " routeFactor=" + rf);
            }
        }
    }

    @Test
    void matchesRewardMathDistanceCurveAndRouteFatigueFactor() {
        double fatigueFactor = RewardMath.routeFactor(1.0, true, 4.0, 0.2);
        assertEquals(0.8, fatigueFactor, 1e-12);
        assertEquals(RewardMath.payout(20.0, 0, 1000, fatigueFactor, 256, 256, 2.0, 1.0, 0.0),
                DEFAULTS.freightFee(1000.0, fatigueFactor));
        for (int d : new int[]{0, 256, 300, 1000, 8000}) {
            assertEquals(RewardMath.distanceMultiplier(d, 256, 256, 2.0),
                    DEFAULTS.distanceMultiplier(d), 0.0);
        }
    }

    // ------------------------------------------------------------------ defensive validation

    @Test
    void invalidDistanceAndRouteFactorAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> DEFAULTS.freightFee(-1.0));
        assertThrows(IllegalArgumentException.class, () -> DEFAULTS.freightFee(-0.001, 1.0));
        assertThrows(IllegalArgumentException.class, () -> DEFAULTS.freightFee(Double.NaN, 1.0));
        assertThrows(IllegalArgumentException.class, () -> DEFAULTS.freightFee(Double.POSITIVE_INFINITY, 1.0));
        assertThrows(IllegalArgumentException.class, () -> DEFAULTS.freightFee(100.0, -0.1));
        assertThrows(IllegalArgumentException.class, () -> DEFAULTS.freightFee(100.0, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> DEFAULTS.freightFee(100.0, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> DEFAULTS.distanceMultiplier(-5.0));
        assertThrows(NullPointerException.class, () -> new FreightFareCalculator(null));
        assertThrows(NullPointerException.class, () -> FreightFareCalculator.freightFee(100.0, 1.0, null));
    }

    @Test
    void invalidConfigIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new FreightFareCalculator.Config(-1.0, 256, 256, 2.0, 1.0));
        assertThrows(IllegalArgumentException.class,
                () -> new FreightFareCalculator.Config(Double.NaN, 256, 256, 2.0, 1.0));
        assertThrows(IllegalArgumentException.class,
                () -> new FreightFareCalculator.Config(20.0, -1, 256, 2.0, 1.0));
        assertThrows(IllegalArgumentException.class,
                () -> new FreightFareCalculator.Config(20.0, 256, 0, 2.0, 1.0));
        assertThrows(IllegalArgumentException.class,
                () -> new FreightFareCalculator.Config(20.0, 256, 256, -0.5, 1.0));
        assertThrows(IllegalArgumentException.class,
                () -> new FreightFareCalculator.Config(20.0, 256, 256, 2.0, -0.1));
        assertThrows(IllegalArgumentException.class,
                () -> new FreightFareCalculator.Config(20.0, 256, 256, 2.0, Double.POSITIVE_INFINITY));
    }
}

package com.experiencedbutter.villagetransit.aviation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure rules of the aviation economy; runs without Minecraft on the classpath. */
class AviationRulesTest {

    @Test
    void classificationUsesStrictlyGreaterThanThreshold() {
        assertFalse(AviationRules.isAircraft(30.0, 30));
        assertFalse(AviationRules.isAircraft(10.0, 30));
        assertTrue(AviationRules.isAircraft(30.1, 30));
        assertTrue(AviationRules.isAircraft(64.0, 30));
    }

    @Test
    void scaledRouteFactorKeepsEndsAndSoftensMiddle() {
        assertEquals(1.0, AviationRules.scaledRouteFactor(0.5, 0.0), 1e-9);
        assertEquals(0.5, AviationRules.scaledRouteFactor(0.5, 1.0), 1e-9);
        assertEquals(0.8, AviationRules.scaledRouteFactor(0.5, 0.4), 1e-9);
        assertEquals(1.0, AviationRules.scaledRouteFactor(1.0, 0.4), 1e-9);
    }

    @Test
    void speedFactorIsOneWhenDisabledOrSlow() {
        assertEquals(1.0, AviationRules.speedFactor(20, 1000, 0.0), 1e-9);
        // 6 blocks per second or slower gets nothing
        assertEquals(1.0, AviationRules.speedFactor(200, 60, 0.6), 1e-9);
        assertEquals(1.0, AviationRules.speedFactor(20, 6, 0.6), 1e-9);
    }

    @Test
    void speedFactorGrowsWithSpeedAndRespectsCap() {
        double slow = AviationRules.speedFactor(400, 600, 0.6);
        double fast = AviationRules.speedFactor(200, 2400, 0.6);
        assertTrue(fast > slow, "faster cycle must pay at least as much");
        assertTrue(slow >= 1.0);
        assertTrue(fast <= 1.6 + 1e-9, "cap is 1 + bonus");
        // extremely fast approaches the cap
        double extreme = AviationRules.speedFactor(20, 100000, 0.6);
        assertEquals(1.6, extreme, 1e-3);
    }

    @Test
    void speedFactorAssumesAtLeastOneSecond() {
        // zero ticks must not divide by zero
        double factor = AviationRules.speedFactor(0, 100, 0.6);
        assertTrue(factor >= 1.0 && factor <= 1.6);
    }

    @Test
    void noRidersPaysOwnerEverything() {
        long[] split = AviationRules.splitTotal(1000, 0.6, true, 0);
        assertEquals(1000, split[0]);
        assertEquals(0, split[1]);
        assertEquals(0, split[2]);
    }

    @Test
    void ownerAndRidersShareWithRemainderToOwner() {
        long[] split = AviationRules.splitTotal(101, 0.6, true, 2);
        assertEquals(61, split[0]);   // round(101 * 0.6) = 61
        assertEquals(20, split[1]);   // remaining 40 split by 2
        assertEquals(0, split[2]);
        // uneven pool: 30 total, owner 60% -> 18, pool 12, 5 riders -> 2 each, remainder 2
        long[] uneven = AviationRules.splitTotal(30, 0.6, true, 5);
        assertEquals(18, uneven[0]);
        assertEquals(2, uneven[1]);
        assertEquals(2, uneven[2]);
        assertEquals(30, uneven[0] + uneven[1] * 5 + uneven[2]);
    }

    @Test
    void ridersWithoutOwnerReceiveEverything() {
        long[] split = AviationRules.splitTotal(90, 0.6, false, 3);
        assertEquals(0, split[0]);
        assertEquals(30, split[1]);
        assertEquals(0, split[2]);
    }
}

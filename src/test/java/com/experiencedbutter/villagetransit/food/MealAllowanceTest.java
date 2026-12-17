package com.experiencedbutter.villagetransit.food;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure tests for the distance-based full-value meal allowance (replaces the old flat per-trip cap). */
class MealAllowanceTest {

    @Test
    void fullMealsAreDerivedFromDistanceAtFullTrainSpeed() {
        // 28 blocks/s, feed interval 200 ticks = 10 s -> one full-value portion per 280 blocks.
        assertEquals(0, MealAllowance.fullMeals(279.0, 28.0, 200));
        assertEquals(1, MealAllowance.fullMeals(280.0, 28.0, 200));
        assertEquals(2, MealAllowance.fullMeals(560.0, 28.0, 200));
        assertEquals(3, MealAllowance.fullMeals(1000.0, 28.0, 200));
        assertEquals(10, MealAllowance.fullMeals(2800.0, 28.0, 200));
        assertEquals(0, MealAllowance.fullMeals(0.0, 28.0, 200));
        assertEquals(0, MealAllowance.fullMeals(1000.0, 0.0, 200));
    }

    @Test
    void portionsBeyondTheFullAllowanceUseTheConfiguredRatio() {
        List<Integer> portions = List.of(10, 20, 30, 40);
        // 560 blocks = 2 full portions at 28 blocks/s / 200 ticks.
        assertEquals(65, MealAllowance.payout(portions, 560.0, 28.0, 200, 0.5));
        assertEquals(48, MealAllowance.payout(portions, 560.0, 28.0, 200, 0.25));
        assertEquals(100, MealAllowance.payout(portions, 560.0, 28.0, 200, 1.0));
        assertEquals(30, MealAllowance.payout(portions, 560.0, 28.0, 200, 0.0));
        // Long trip: every portion is within the full allowance.
        assertEquals(100, MealAllowance.payout(portions, 2800.0, 28.0, 200, 0.5));
        // Very short trip: no full portions at all, all portions get the ratio.
        assertEquals(50, MealAllowance.payout(portions, 100.0, 28.0, 200, 0.5));
        assertEquals(0, MealAllowance.payout(List.of(), 560.0, 28.0, 200, 0.5));
    }
}
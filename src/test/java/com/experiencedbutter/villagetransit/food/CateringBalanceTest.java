package com.experiencedbutter.villagetransit.food;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CateringBalanceTest {

    private static final CateringBalance.Settings CFG = new CateringBalance.Settings(
            1.0, 24.0, 30.0, 240.0, 20.0, 0.15, 4.0, 0.25, 4, 24.0, 60, 2.0);

    private static CateringBalance.MealInput food(int nutrition, float sat, double complexity) {
        return new CateringBalance.MealInput(nutrition, sat, List.of(), complexity, 1, false);
    }

    @Test
    void fillUsesNutritionPlusRestoredSaturation() {
        // bread: 5 nutrition, saturation modifier 0.6 -> restored 5*0.6*2 = 6 -> fill 11
        CateringBalance.Breakdown b = CateringBalance.evaluate(food(5, 0.6F, 0.0), CFG);
        assertEquals(11.0, b.fill(), 1e-6);
        assertEquals(11.0, b.fillValue(), 1e-6);
        assertEquals(11, b.finalValue());
    }

    @Test
    void fillIsCappedSoPlainHighHungerFoodCannotDominate() {
        // 12 nutrition, 1.0 modifier -> fill 36, capped at 24
        CateringBalance.Breakdown b = CateringBalance.evaluate(food(12, 1.0F, 0.0), CFG);
        assertEquals(36.0, b.fill(), 1e-6);
        assertEquals(24.0, b.fillValue(), 1e-6);
        assertEquals(24, b.finalValue());
    }

    @Test
    void complexityMultipliesOnlyFillNotEffects() {
        CateringBalance.MealInput input = new CateringBalance.MealInput(5, 0.6F,
                List.of(new FoodEffect("minecraft:regeneration", 600, 0, 1.0F)), 2.0, 1, false);
        CateringBalance.Breakdown b = CateringBalance.evaluate(input, CFG);
        assertEquals(1.30, b.complexityMultiplier(), 1e-9);
        // fill 11 * 1.3 = 14.3 + effect regen 4 per 30s * (600/20=30s ->1 unit) = 4
        assertEquals(4.0, b.effectValue(), 1e-6);
        assertEquals(Math.round(14.3 + 4.0), b.finalValue());
    }

    @Test
    void effectScalesWithDurationAmplifierAndChance() {
        CateringBalance.Settings cfg = CFG;
        // regeneration 4 per 30 s unit; 120 s = 4 units -> 16; amp 1 -> x2 = 32; chance 0.5 -> 16
        double v = CateringBalance.effectValue(
                new FoodEffect("minecraft:regeneration", 2400, 1, 0.5F), cfg, Map.of());
        assertEquals(16.0, v, 1e-6);
    }

    @Test
    void longEffectsAreTruncatedByDurationCap() {
        double capped = CateringBalance.effectValue(
                new FoodEffect("minecraft:speed", 20 * 60 * 60, 0, 1.0F), CFG, Map.of());
        // 240 s cap / 30 s = 8 units * 1.5 = 12
        assertEquals(12.0, capped, 1e-6);
    }

    @Test
    void instantEffectsIgnoreDuration() {
        double heal = CateringBalance.effectValue(
                new FoodEffect("minecraft:instant_health", 1, 1, 1.0F), CFG, Map.of());
        assertEquals(8.0, heal, 1e-6); // 4 * (1+1)
        double damage = CateringBalance.effectValue(
                new FoodEffect("minecraft:instant_damage", 1, 0, 1.0F), CFG, Map.of());
        assertEquals(-4.0, damage, 1e-6);
    }

    @Test
    void harmfulEffectsReduceButNeverBelowZeroForFood() {
        CateringBalance.MealInput input = new CateringBalance.MealInput(2, 0.1F,
                List.of(new FoodEffect("minecraft:poison", 20 * 120, 1, 1.0F)), 0.0, 1, false);
        CateringBalance.Breakdown b = CateringBalance.evaluate(input, CFG);
        assertTrue(b.effectValue() < 0);
        assertTrue(b.finalValue() >= 0);
    }

    @Test
    void effectSumIsClampedToTotalCap() {
        CateringBalance.MealInput input = new CateringBalance.MealInput(5, 0.6F, List.of(
                new FoodEffect("minecraft:regeneration", 20 * 600, 3, 1.0F),
                new FoodEffect("minecraft:strength", 20 * 600, 3, 1.0F)), 0.0, 1, false);
        CateringBalance.Breakdown b = CateringBalance.evaluate(input, CFG);
        assertEquals(20.0, b.effectValue(), 1e-6);
        assertEquals(31, b.finalValue()); // 11 + 20
    }

    @Test
    void overridesReplaceDefaultWeights() {
        double base = CateringBalance.effectValue(
                new FoodEffect("minecraft:speed", 600, 0, 1.0F), CFG, Map.of());
        double overridden = CateringBalance.effectValue(
                new FoodEffect("minecraft:speed", 600, 0, 1.0F), CFG, Map.of("minecraft:speed", 10.0));
        assertEquals(1.5, base, 1e-6);
        assertEquals(10.0, overridden, 1e-6);
    }

    @Test
    void alcoholQualityMultipliesFill() {
        CateringBalance.MealInput input = new CateringBalance.MealInput(4, 0.3F, List.of(), 0.0, 3, true);
        CateringBalance.Breakdown b = CateringBalance.evaluate(input, CFG);
        assertEquals(1.5, b.qualityMultiplier(), 1e-9); // 1 + 0.25*(3-1)
        // fill = 4 + 4*0.3*2 = 6.4 -> *1.5 = 9.6, below floor 24 -> floored to 24
        assertEquals(24, b.finalValue());
    }

    @Test
    void alcoholNeverDropsBelowFloorEvenWithBadEffects() {
        CateringBalance.MealInput input = new CateringBalance.MealInput(4, 0.3F, List.of(
                new FoodEffect("minecraft:poison", 20 * 120, 1, 1.0F),
                new FoodEffect("minecraft:blindness", 20 * 60, 0, 1.0F)), 0.0, 1, true);
        CateringBalance.Breakdown b = CateringBalance.evaluate(input, CFG);
        assertTrue(b.effectValue() < 0);
        assertEquals(24, b.finalValue()); // floor
        // plain sandwich-like food without effects is 24 at most, so alcohol is never below a plain food
        assertTrue(b.finalValue() >= CateringBalance.evaluate(food(10, 0.7F, 0.0), CFG).finalValue());
    }

    @Test
    void nonAlcoholIsNotFloored() {
        CateringBalance.MealInput input = new CateringBalance.MealInput(2, 0.1F,
                List.of(new FoodEffect("minecraft:poison", 20 * 120, 1, 1.0F)), 0.0, 1, false);
        assertTrue(CateringBalance.evaluate(input, CFG).finalValue() < 24);
    }

    @Test
    void goodAlcoholExceedsFloorThroughQualityAndEffects() {
        CateringBalance.MealInput input = new CateringBalance.MealInput(6, 0.6F,
                List.of(new FoodEffect("minecraft:regeneration", 20 * 60, 0, 1.0F)), 1.0, 4, true);
        CateringBalance.Breakdown b = CateringBalance.evaluate(input, CFG);
        // fill = 6 + 7.2 = 13.2 * complexity 1.15 * quality 1.75 = 26.565 + regen 8
        assertTrue(b.finalValue() > 34);
        assertTrue(b.finalValue() <= CFG.maxMealValue());
    }

    @Test
    void finalValueRespectsAbsoluteCap() {
        CateringBalance.Settings small = new CateringBalance.Settings(
                10.0, 24.0, 30.0, 240.0, 20.0, 5.0, 4.0, 1.0, 4, 24.0, 60, 2.0);
        CateringBalance.MealInput input = new CateringBalance.MealInput(12, 1.0F,
                List.of(new FoodEffect("minecraft:regeneration", 20 * 300, 2, 1.0F)), 4.0, 4, true);
        assertEquals(60, CateringBalance.evaluate(input, small).finalValue());
    }

    @Test
    void pickRiderPrefersUnservedSameCarriageThenFewestServedThenOrder() {
        int[] carriage = {0, 0, 1};
        int[] servedTimes = {0, 1, 0};
        boolean[] servedThisRound = {false, false, false};
        // shelf in carriage 0: candidates 1 (same carriage, served 1x) and 0 (same carriage, 0x) and 2 (other)
        // same carriage > other, so index 0 (fewest served among same carriage)
        assertEquals(0, CateringBalance.pickRider(carriage, servedTimes, servedThisRound, 0));
        servedThisRound[0] = true;
        // now index 1 (same carriage) wins over index 2 (other carriage)
        assertEquals(1, CateringBalance.pickRider(carriage, servedTimes, servedThisRound, 0));
        servedThisRound[1] = true;
        assertEquals(2, CateringBalance.pickRider(carriage, servedTimes, servedThisRound, 0));
        servedThisRound[2] = true;
        assertEquals(-1, CateringBalance.pickRider(carriage, servedTimes, servedThisRound, 0));
    }

    @Test
    void pickRiderBalancesAcrossRoundsWhenNoCarriageMatches() {
        int[] carriage = {0, 1, 2};
        int[] servedTimes = {2, 0, 1};
        boolean[] servedThisRound = {false, false, false};
        assertEquals(1, CateringBalance.pickRider(carriage, servedTimes, servedThisRound, -1));
    }

    @Test
    void parseOverridesIgnoresMalformedEntries() {
        Map<String, Double> map = CateringBalance.parseOverrides(List.of("a:b=2.5", "bad", "c:d=x", "=3"));
        assertEquals(1, map.size());
        assertEquals(2.5, map.get("a:b"), 1e-9);
    }

    @Test
    void unknownEffectIsWorthless() {
        assertEquals(0.0, CateringBalance.effectValue(
                new FoodEffect("somemod:mystery", 20 * 60, 0, 1.0F), CFG, Map.of()), 1e-9);
    }
}
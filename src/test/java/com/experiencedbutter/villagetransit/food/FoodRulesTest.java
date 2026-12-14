package com.experiencedbutter.villagetransit.food;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FoodRulesTest {

    @Test
    void eternalSteakIsNeverSupported() {
        assertFalse(FoodRules.isSupported("artifacts:eternal_steak", List.of()));
        assertFalse(FoodRules.isSupported("artifacts:eternal_steak", List.of("minecraft:bread")));
        assertTrue(FoodRules.isSupported("minecraft:bread", List.of()));
    }

    @Test
    void taggedBlacklistIsRespected() {
        assertFalse(FoodRules.isSupported("minecraft:cake", List.of("minecraft:cake")));
        assertTrue(FoodRules.isSupported("minecraft:cake", List.of("minecraft:bread")));
        assertFalse(FoodRules.isSupported(null, List.of()));
        assertFalse(FoodRules.isSupported("  ", List.of()));
    }

    @Test
    void portionFallsBackToBlockItem() {
        assertEquals("farmersdelight:roast_chicken", FoodRules.resolvePortionItem("farmersdelight:roast_chicken", "farmersdelight:roast_chicken_block"));
        assertEquals("kaleidoscope:plate", FoodRules.resolvePortionItem(null, "kaleidoscope:plate"));
        assertEquals("kaleidoscope:plate", FoodRules.resolvePortionItem("", "kaleidoscope:plate"));
        assertNull(FoodRules.resolvePortionItem(null, null));
    }

    @Test
    void containerPriorityOrder() {
        assertEquals("minecraft:bowl", FoodRules.pickContainer("minecraft:bowl", "minecraft:bucket", "mod:bottle"));
        assertEquals("minecraft:glass_bottle", FoodRules.pickContainer(null, "minecraft:glass_bottle", "mod:bottle"));
        assertEquals("mod:bottle", FoodRules.pickContainer(null, "", "mod:bottle"));
        assertNull(FoodRules.pickContainer(null, null, null));
    }

    @Test
    void mealScoreIsPlaceholderAndNonNegative() {
        assertEquals(0, FoodRules.mealScore(0, 0.0F, 0));
        assertEquals(12, FoodRules.mealScore(6, 3.0F, 0));   // 6 + 6
        assertEquals(20, FoodRules.mealScore(6, 3.0F, 2));   // 6 + 6 + 8
        assertEquals(0, FoodRules.mealScore(-5, -2.0F, -1));
    }

    @Test
    void canEatRespectsAlwaysEatAndHunger() {
        assertTrue(FoodRules.canEat(10, 20, false));
        assertFalse(FoodRules.canEat(20, 20, false));
        assertTrue(FoodRules.canEat(20, 20, true));
    }
}
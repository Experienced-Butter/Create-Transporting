package com.experiencedbutter.villagetransit.food;

/** One status effect a food applies on consumption (mirrors the vanilla food effect entry). */
public record FoodEffect(String effectId, int durationTicks, int amplifier, float chance) {

    public FoodEffect {
        chance = chance <= 0.0F ? 1.0F : Math.min(1.0F, chance);
    }
}
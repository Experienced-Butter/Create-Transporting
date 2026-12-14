package com.experiencedbutter.villagetransit.food;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FoodProfileTest {

    @Test
    void simpleProfileHasDefaults() {
        FoodProfile profile = FoodProfile.simple("minecraft:bread", 5, 0.6F);
        assertEquals("minecraft:bread", profile.itemId());
        assertEquals(5, profile.nutrition());
        assertEquals(0.6F, profile.saturation(), 1e-6);
        assertFalse(profile.canAlwaysEat());
        assertFalse(profile.drink());
        assertTrue(profile.effects().isEmpty());
        assertEquals(null, profile.containerItemId());
        assertEquals(null, profile.sourceItemId());
        assertFalse(profile.hasCodeDrivenEffects());
    }

    @Test
    void withersReplaceOnlyOneField() {
        FoodProfile base = new FoodProfile("mod:stew", 8, 0.7F, true, false,
                List.of(new FoodEffect("minecraft:regeneration", 100, 0, 0.5F)), null, null, null);
        FoodProfile withContainer = base.withContainer("minecraft:bowl");
        assertEquals("minecraft:bowl", withContainer.containerItemId());
        assertEquals(base.effects(), withContainer.effects());
        assertEquals(base.nutrition(), withContainer.nutrition());
        FoodProfile withSource = withContainer.withSource("mod:stew_block");
        assertEquals("mod:stew_block", withSource.sourceItemId());
        assertEquals("minecraft:bowl", withSource.containerItemId());
        FoodProfile withAdapter = withSource.withAdapter("vinery_apply_effects");
        assertTrue(withAdapter.hasCodeDrivenEffects());
        assertFalse(base.hasCodeDrivenEffects());
    }

    @Test
    void effectsListIsDefensivelyCopied() {
        List<FoodEffect> mutable = new java.util.ArrayList<>();
        mutable.add(new FoodEffect("minecraft:speed", 200, 0, 1.0F));
        FoodProfile profile = new FoodProfile("mod:tea", 1, 0.0F, false, true, mutable, null, null, null);
        mutable.clear();
        assertEquals(1, profile.effects().size());
    }

    @Test
    void effectChanceIsNormalised() {
        assertEquals(1.0F, new FoodEffect("minecraft:poison", 100, 0, 0.0F).chance(), 1e-6);
        assertEquals(1.0F, new FoodEffect("minecraft:poison", 100, 0, 2.0F).chance(), 1e-6);
        assertEquals(0.25F, new FoodEffect("minecraft:poison", 100, 0, 0.25F).chance(), 1e-6);
    }
}
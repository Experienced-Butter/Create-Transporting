package com.experiencedbutter.villagetransit.food;

import java.util.List;

/**
 * Everything the catering system needs to know about one edible portion item.
 *
 * <p>Pure data: no Minecraft types, so the rules that consume it can be unit-tested. The Minecraft side fills it
 * from {@code DataComponents.FOOD} plus the mod adapters described in {@code FOOD-SPEC.md}.</p>
 *
 * @param itemId            the portion item's registry id
 * @param nutrition         hunger points restored
 * @param saturation        saturation points restored (1.21.1 FoodProperties.saturation is already the total saturation, e.g. bread = 6.0, not a modifier)
 * @param canAlwaysEat      edible with a full hunger bar
 * @param drink             true for potion-like/drink items (consumption sound/animation hint)
 * @param effects           effect entries applied on consumption
 * @param containerItemId   item returned after eating (glass bottle, bowl, bucket), or null
 * @param sourceItemId      when this portion comes from a placeable dish, the original block item id, else null
 * @param effectAdapter     adapter key when the effects are applied by code rather than data (e.g. vinery drink), else null
 */
public record FoodProfile(String itemId, int nutrition, float saturation, boolean canAlwaysEat, boolean drink,
                          List<FoodEffect> effects, String containerItemId, String sourceItemId,
                          String effectAdapter) {

    public FoodProfile {
        effects = effects == null ? List.of() : List.copyOf(effects);
    }

    public static FoodProfile simple(String itemId, int nutrition, float saturation) {
        return new FoodProfile(itemId, nutrition, saturation, false, false, List.of(), null, null, null);
    }

    public boolean hasCodeDrivenEffects() {
        return effectAdapter != null && !effectAdapter.isBlank();
    }

    public FoodProfile withContainer(String container) {
        return new FoodProfile(itemId, nutrition, saturation, canAlwaysEat, drink, effects, container, sourceItemId,
                effectAdapter);
    }

    public FoodProfile withSource(String source) {
        return new FoodProfile(itemId, nutrition, saturation, canAlwaysEat, drink, effects, containerItemId, source,
                effectAdapter);
    }

    public FoodProfile withAdapter(String adapter) {
        return new FoodProfile(itemId, nutrition, saturation, canAlwaysEat, drink, effects, containerItemId,
                sourceItemId, adapter);
    }
}
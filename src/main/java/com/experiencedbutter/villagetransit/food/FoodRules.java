package com.experiencedbutter.villagetransit.food;

import java.util.Collection;
import java.util.List;

/**
 * Pure rules of the catering system (no Minecraft types) so they can be unit-tested.
 */
public final class FoodRules {

    /** Default ids that look edible but are not consumed by the player, so they must not enter the system. */
    public static final List<String> DEFAULT_BLACKLIST = List.of(
            "artifacts:eternal_steak"
    );

    private FoodRules() {
    }

    /** An item is usable when it is not blacklisted (datapack tag or built-in default). */
    public static boolean isSupported(String itemId, Collection<String> taggedBlacklist) {
        if (itemId == null || itemId.isBlank()) {
            return false;
        }
        if (DEFAULT_BLACKLIST.contains(itemId)) {
            return false;
        }
        return taggedBlacklist == null || !taggedBlacklist.contains(itemId);
    }

    /**
     * Portion resolution (口径 A): a placeable dish contributes its single-serving item when the mod exposes one,
     * otherwise the block item itself is one portion.
     */
    public static String resolvePortionItem(String servingItemId, String blockItemId) {
        if (servingItemId != null && !servingItemId.isBlank()) {
            return servingItemId;
        }
        return blockItemId;
    }

    /**
     * Container resolution order: FOOD.usingConvertsTo -> item crafting remainder -> mod adapter.
     */
    public static String pickContainer(String usingConvertsTo, String craftingRemainder, String adapterContainer) {
        if (usingConvertsTo != null && !usingConvertsTo.isBlank()) {
            return usingConvertsTo;
        }
        if (craftingRemainder != null && !craftingRemainder.isBlank()) {
            return craftingRemainder;
        }
        if (adapterContainer != null && !adapterContainer.isBlank()) {
            return adapterContainer;
        }
        return null;
    }

    /**
     * Placeholder meal score used until balance is designed: nutrition + 2 x saturation + 4 per effect.
     * The result is a non-negative integer.
     */
    public static int mealScore(int nutrition, float saturation, int effectCount) {
        int base = Math.max(0, nutrition);
        int sat = Math.max(0, Math.round(saturation * 2.0F));
        int eff = Math.max(0, effectCount) * 4;
        return base + sat + eff;
    }

    /** Whether a player with the given hunger state may eat this food from a shelf. */
    public static boolean canEat(int foodLevel, int maxFoodLevel, boolean canAlwaysEat) {
        return canAlwaysEat || foodLevel < maxFoodLevel;
    }

    /** Whether the blacklist is respected when building the profile: null-safe convenience. */
    public static boolean hasWateryOrEmptyContainer(String containerItemId) {
        return containerItemId == null || containerItemId.isBlank();
    }
}
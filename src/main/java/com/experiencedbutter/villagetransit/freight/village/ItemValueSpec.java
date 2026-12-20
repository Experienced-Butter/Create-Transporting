package com.experiencedbutter.villagetransit.freight.village;

import java.util.Locale;
import java.util.Objects;

/**
 * Static value description of one item type in the {@link FreightCatalog}.
 * Prices are derived from this spec by {@link RarityPricing}; the spec itself
 * only carries the uncapped base value and the classification.
 *
 * @param itemId        namespaced item id (e.g. {@code minecraft:iron_axe}); trimmed
 *                      and lower-cased
 * @param tier          rarity tier
 * @param category      functional category (drives category multiplier / tool premium)
 * @param baseUnitPrice uncapped base unit value {@code >= 0} (0 means "worthless")
 */
public record ItemValueSpec(String itemId, ItemTier tier, ItemCategory category, long baseUnitPrice) {

    public ItemValueSpec {
        if (itemId == null || itemId.isBlank()) {
            throw new IllegalArgumentException("itemId must not be blank");
        }
        itemId = itemId.trim().toLowerCase(Locale.ROOT);
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(category, "category");
        if (baseUnitPrice < 0L) {
            throw new IllegalArgumentException("baseUnitPrice must be >= 0");
        }
    }

    public static ItemValueSpec of(String itemId, ItemTier tier, ItemCategory category, long baseUnitPrice) {
        return new ItemValueSpec(itemId, tier, category, baseUnitPrice);
    }
}

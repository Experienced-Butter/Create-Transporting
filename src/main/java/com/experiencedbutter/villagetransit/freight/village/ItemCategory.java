package com.experiencedbutter.villagetransit.freight.village;

import java.util.Locale;

/**
 * Functional category of a freight item (v0.4-RULES 5.5). The category
 * multiplier plus the tool processing premium ({@link RarityPricing}) makes
 * crafted tools/armour more valuable than the raw materials they are made of.
 *
 * <p>Armour and other crafted equipment are priced as {@link #TOOL} so they
 * receive the same processing premium.</p>
 */
public enum ItemCategory {
    RAW_MATERIAL("raw_material", 1.0d),
    /** Crafted tools, equipment and armour: gets the tool processing premium. */
    TOOL("tool", 1.5d),
    FOOD("food", 1.15d),
    FUEL("fuel", 1.1d),
    /** Produce grown or gathered by the village (crops, wool, fish...). */
    VILLAGE_PRODUCE("village_produce", 1.0d),
    /** Crafted / processed goods (planks products, paper, books, bricks, dyes...). */
    PROCESSED("processed", 1.35d),
    OTHER("other", 1.2d);

    private final String id;
    private final double defaultMultiplier;

    ItemCategory(String id, double defaultMultiplier) {
        this.id = id;
        this.defaultMultiplier = defaultMultiplier;
    }

    public String id() {
        return id;
    }

    /** Default category multiplier used by {@link RarityPricing.Config#defaults}. */
    public double defaultMultiplier() {
        return defaultMultiplier;
    }

    /** Parses a category id; unknown input yields {@link #OTHER}. */
    public static ItemCategory fromId(String raw) {
        if (raw == null) {
            return OTHER;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (ItemCategory category : values()) {
            if (category.id.equals(key)) {
                return category;
            }
        }
        return OTHER;
    }
}

package com.experiencedbutter.villagetransit.freight.village;

import java.util.Locale;

/**
 * Rarity tier of a freight item (v0.4-RULES 5.5). The tier multiplier scales
 * the item's base unit price before caps are applied.
 */
public enum ItemTier {
    COMMON("common", 1.0d),
    UNCOMMON("uncommon", 1.6d),
    RARE("rare", 2.6d),
    EPIC("epic", 4.0d);

    private final String id;
    private final double defaultMultiplier;

    ItemTier(String id, double defaultMultiplier) {
        this.id = id;
        this.defaultMultiplier = defaultMultiplier;
    }

    public String id() {
        return id;
    }

    /** Default price multiplier used by {@link RarityPricing.Config#defaults}. */
    public double defaultMultiplier() {
        return defaultMultiplier;
    }

    /** Parses a tier id; unknown input yields {@link #COMMON}. */
    public static ItemTier fromId(String raw) {
        if (raw == null) {
            return COMMON;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (ItemTier tier : values()) {
            if (tier.id.equals(key)) {
                return tier;
            }
        }
        return COMMON;
    }
}

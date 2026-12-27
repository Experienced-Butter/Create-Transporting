package com.experiencedbutter.villagetransit.freight.village;

import java.util.Locale;

/**
 * One item line of a template: which item and the base quantity range for one
 * order before population batch scaling and price-cap trimming.
 *
 * @param itemId       namespaced item id (trimmed, lower-cased)
 * @param minQuantity  base minimum quantity, {@code >= 1}
 * @param maxQuantity  base maximum quantity, {@code >= minQuantity}
 */
public record TemplateEntry(String itemId, int minQuantity, int maxQuantity) {

    public TemplateEntry {
        if (itemId == null || itemId.isBlank()) {
            throw new IllegalArgumentException("itemId must not be blank");
        }
        itemId = itemId.trim().toLowerCase(Locale.ROOT);
        if (minQuantity < 1) {
            throw new IllegalArgumentException("minQuantity must be >= 1");
        }
        if (maxQuantity < minQuantity) {
            throw new IllegalArgumentException("maxQuantity must be >= minQuantity");
        }
    }

    public static TemplateEntry of(String itemId, int minQuantity, int maxQuantity) {
        return new TemplateEntry(itemId, minQuantity, maxQuantity);
    }
}

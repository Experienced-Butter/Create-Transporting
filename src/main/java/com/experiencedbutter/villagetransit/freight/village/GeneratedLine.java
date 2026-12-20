package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.freight.OrderLine;

import java.util.Locale;

/**
 * One priced line of a {@link GeneratedOrder}.
 *
 * @param itemId    namespaced item id (trimmed, lower-cased)
 * @param quantity  units requested, {@code >= 1}
 * @param unitPrice capped unit price for the order's pricing side
 * @param lineTotal {@code unitPrice * quantity}; must match exactly
 */
public record GeneratedLine(String itemId, int quantity, long unitPrice, long lineTotal) {

    public GeneratedLine {
        if (itemId == null || itemId.isBlank()) {
            throw new IllegalArgumentException("itemId must not be blank");
        }
        itemId = itemId.trim().toLowerCase(Locale.ROOT);
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be > 0");
        }
        if (unitPrice < 0L) {
            throw new IllegalArgumentException("unitPrice must be >= 0");
        }
        long expected;
        try {
            expected = Math.multiplyExact(unitPrice, (long) quantity);
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("line total overflows long", overflow);
        }
        if (lineTotal != expected) {
            throw new IllegalArgumentException("lineTotal must equal unitPrice * quantity");
        }
    }

    /** Converts to the freight core line type (no delivered progress yet). */
    public OrderLine toOrderLine() {
        return OrderLine.of(itemId, quantity);
    }
}

package com.experiencedbutter.villagetransit.freight;

/** One required item line of a freight order, with partial-delivery progress. */
public record OrderLine(String itemId, int required, int delivered) {

    public OrderLine {
        if (itemId == null || itemId.isBlank()) {
            throw new IllegalArgumentException("itemId must not be blank");
        }
        itemId = itemId.trim();
        if (required <= 0) {
            throw new IllegalArgumentException("required must be > 0");
        }
        if (delivered < 0 || delivered > required) {
            throw new IllegalArgumentException("delivered must be in [0, required]");
        }
    }

    public static OrderLine of(String itemId, int required) {
        return new OrderLine(itemId, required, 0);
    }

    public int remaining() {
        return required - delivered;
    }

    public boolean satisfied() {
        return delivered >= required;
    }

    /**
     * Allocates up to {@code offered} items to this line. Items beyond the remaining
     * requirement are returned as excess (the sender bears over-delivery risk).
     */
    public Allocation allocate(int offered) {
        if (offered < 0) {
            throw new IllegalArgumentException("offered must be >= 0");
        }
        int accepted = Math.min(offered, remaining());
        int excess = offered - accepted;
        OrderLine updated = accepted == 0 ? this : new OrderLine(itemId, required, delivered + accepted);
        return new Allocation(accepted, excess, updated);
    }

    public record Allocation(int accepted, int excess, OrderLine updatedLine) {
    }
}

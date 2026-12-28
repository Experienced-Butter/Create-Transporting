package com.experiencedbutter.villagetransit.freight.box;

/**
 * Outcome of {@link ReceivingBox#receivePackage}.
 *
 * <p>On acceptance the package is in the box storage: {@code matched} tells whether
 * its address matched this box, {@code settlementAttempted} tells whether the
 * settlement callback was invoked (only for matched packages, exactly once), and
 * {@code settled}/{@code settlementFailure} report the callback outcome. On
 * rejection nothing was stored and no settlement callback was invoked.</p>
 *
 * @param accepted             whether the package was stored
 * @param reason               empty when accepted, otherwise {@code invalid_state},
 *                             {@code box_suspended}, {@code box_full}, {@code blank_id},
 *                             {@code blank_order_id}, {@code invalid_address},
 *                             {@code duplicate}, {@code invalid_request}
 * @param packageId            package id after trimming (echoed on rejection when provided)
 * @param matched              whether the package address matched the box (accepted only)
 * @param settlementAttempted  whether the settlement callback was invoked
 * @param settled              whether the settlement callback reported success
 * @param settlementFailure    settlement failure reason, empty when settled/unmatched/rejected
 * @param usedSlots            occupied slots after the call
 * @param remainingSlots       free slots after the call
 */
public record ReceiveResult(
        boolean accepted,
        String reason,
        String packageId,
        boolean matched,
        boolean settlementAttempted,
        boolean settled,
        String settlementFailure,
        int usedSlots,
        int remainingSlots
) {

    public ReceiveResult {
        reason = reason == null ? "" : reason;
        packageId = packageId == null ? "" : packageId;
        settlementFailure = settlementFailure == null ? "" : settlementFailure;
        if (accepted) {
            reason = "";
        } else if (reason.isEmpty()) {
            reason = "rejected";
        }
        if (!accepted && (matched || settlementAttempted || settled)) {
            throw new IllegalArgumentException("a rejected package cannot be matched or settled");
        }
        if (settled && (!settlementAttempted || !matched)) {
            throw new IllegalArgumentException("settled requires a matched package and a settlement attempt");
        }
        if (!settled && settlementFailure.isEmpty() && matched) {
            throw new IllegalArgumentException("a matched package that did not settle needs a failure reason");
        }
        if (usedSlots < 0 || remainingSlots < 0) {
            throw new IllegalArgumentException("slot counts must be >= 0");
        }
    }

    public static ReceiveResult rejected(String reason, String packageId, int usedSlots, int capacity) {
        int used = Math.max(0, usedSlots);
        int remaining = Math.max(0, capacity - used);
        String id = packageId == null ? "" : packageId.trim();
        return new ReceiveResult(false, reason, id, false, false, false, "", used, remaining);
    }

    public static ReceiveResult accepted(StoredPackage stored, boolean settlementAttempted,
                                         int usedSlots, int capacity) {
        int used = Math.max(0, usedSlots);
        int remaining = Math.max(0, capacity - used);
        return new ReceiveResult(true, "", stored.packageId(), stored.matched(), settlementAttempted,
                stored.settled(), stored.settlementFailure(), used, remaining);
    }
}

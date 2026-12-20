package com.experiencedbutter.villagetransit.freight.box;

/**
 * Result of one settlement attempt for an address-matched package.
 *
 * @param settled true when the service layer accepted the package for settlement
 * @param reason  empty on success, otherwise a failure reason such as
 *                {@code order_not_found}, {@code order_not_active},
 *                {@code already_settled}
 */
public record SettlementOutcome(boolean settled, String reason) {

    public SettlementOutcome {
        reason = reason == null ? "" : reason.trim();
        if (settled) {
            reason = "";
        } else if (reason.isEmpty()) {
            reason = "settlement_rejected";
        }
    }

    public static SettlementOutcome success() {
        return new SettlementOutcome(true, "");
    }

    public static SettlementOutcome failure(String reason) {
        return new SettlementOutcome(false, reason);
    }
}

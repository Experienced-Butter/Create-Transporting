package com.experiencedbutter.villagetransit.freight.service;

import com.experiencedbutter.villagetransit.freight.DeliveryResult;
import com.experiencedbutter.villagetransit.freight.OrderSettlement;
import com.experiencedbutter.villagetransit.freight.OrderStatus;

import java.util.Objects;
import java.util.Optional;

/**
 * Result of one package settlement attempt performed by
 * {@link FreightPackageSettlementService}.
 *
 * <p>Only the order-side bookkeeping is performed here: applying the package to the
 * order and computing the {@link OrderSettlement} payment matrix outcome. Wallet
 * transfers, package state transitions and item handling belong to the Minecraft
 * service layer and are intentionally not executed by the pure service.</p>
 *
 * @param settled     true when the package was accepted by the order (items consumed or
 *                    virtual waybill applied); false when rejected (order missing, not
 *                    active, empty/invalid contents, wrong virtual direction, bad id)
 * @param orderId     the order id the attempt targeted (empty string when null)
 * @param packageId   the package id the attempt used (empty string when null)
 * @param orderStatus the order's status after the attempt, or {@code null} when the order
 *                    was not found
 * @param completed   true when this attempt moved the order to COMPLETED
 * @param payment     the {@link OrderSettlement.Outcome} for this attempt; when the order
 *                    is not completed (or the attempt failed) this is
 *                    {@link OrderSettlement.Outcome#notPaid(String)} with a reason
 * @param reason      empty on success, otherwise the failure reason
 * @param delivery    the raw {@link DeliveryResult} from the order when the order was
 *                    found and the delivery was attempted; {@code null} when the order
 *                    was not found or the package id was rejected before delivery
 */
public record PackageSettlementResult(
        boolean settled,
        String orderId,
        String packageId,
        OrderStatus orderStatus,
        boolean completed,
        OrderSettlement.Outcome payment,
        String reason,
        DeliveryResult delivery
) {

    public PackageSettlementResult {
        orderId = orderId == null ? "" : orderId;
        packageId = packageId == null ? "" : packageId;
        reason = normalizeReason(reason, "", false);
        Objects.requireNonNull(payment, "payment");
        if (settled && !reason.isEmpty()) {
            throw new IllegalArgumentException("a settled result must not carry a failure reason");
        }
        if (!settled && reason.isEmpty()) {
            throw new IllegalArgumentException("a rejected settlement requires a non-blank reason");
        }
    }

    /** True when the order completed and the payment matrix says money is due. */
    public boolean paymentDue() {
        return settled && completed && payment.paid();
    }

    /** Raw delivery result, when a delivery was attempted. */
    public Optional<DeliveryResult> deliveryResult() {
        return Optional.ofNullable(delivery);
    }

    /** Creates a rejected result with a stable non-blank reason and no delivery payload. */
    public static PackageSettlementResult failure(String packageId, String orderId, OrderStatus orderStatus,
                                                  String reason) {
        String normalized = normalizeReason(reason, "settlement_rejected", true);
        return new PackageSettlementResult(false, orderId, packageId, orderStatus, false,
                OrderSettlement.Outcome.notPaid(normalized), normalized, null);
    }

    private static String normalizeReason(String reason, String fallback, boolean fallbackOnBlank) {
        if (reason == null) {
            return fallback;
        }
        if (fallbackOnBlank && reason.isBlank()) {
            return fallback;
        }
        return reason.trim();
    }
}

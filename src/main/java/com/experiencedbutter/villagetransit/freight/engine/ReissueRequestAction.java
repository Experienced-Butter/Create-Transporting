package com.experiencedbutter.villagetransit.freight.engine;

import com.experiencedbutter.villagetransit.freight.TradeEntityRef;

import java.util.Objects;
import java.util.Optional;

/**
 * Request to reissue a package for an order: a village's single automatic reissue for
 * village-to-village orders, or an organization's manual reissue for its own orders.
 * Whether the reissue is allowed is decided by the handler (trade direction rules).
 */
public record ReissueRequestAction(String orderId, TradeEntityRef requestedBy, String packageId)
        implements MarketAction {

    public static final String TYPE = MarketAction.REISSUE_REQUEST;

    public ReissueRequestAction {
        orderId = Args.requireText(orderId, "orderId");
        Objects.requireNonNull(requestedBy, "requestedBy");
        if (packageId != null) {
            String trimmed = packageId.trim();
            packageId = trimmed.isEmpty() ? null : trimmed;
        }
    }

    /** Reissue for the order's remaining demand without naming a failed package. */
    public static ReissueRequestAction of(String orderId, TradeEntityRef requestedBy) {
        return new ReissueRequestAction(orderId, requestedBy, null);
    }

    /** The expired / lost package being replaced, when the request names one. */
    public Optional<String> replacedPackageId() {
        return Optional.ofNullable(packageId);
    }

    @Override
    public String type() {
        return TYPE;
    }
}

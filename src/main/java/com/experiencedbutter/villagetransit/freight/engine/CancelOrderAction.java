package com.experiencedbutter.villagetransit.freight.engine;

import com.experiencedbutter.villagetransit.freight.TradeEntityRef;

import java.util.Objects;

/**
 * Request to cancel an order. Applied in FIFO order within the target cycle, so an
 * acceptance submitted before the cancellation wins and one submitted after it fails.
 */
public record CancelOrderAction(String orderId, TradeEntityRef requestedBy, String reason)
        implements MarketAction {

    public static final String TYPE = MarketAction.CANCEL_ORDER;

    public CancelOrderAction {
        orderId = Args.requireText(orderId, "orderId");
        Objects.requireNonNull(requestedBy, "requestedBy");
        reason = reason == null ? "" : reason.trim();
    }

    public static CancelOrderAction of(String orderId, TradeEntityRef requestedBy) {
        return new CancelOrderAction(orderId, requestedBy, "");
    }

    @Override
    public String type() {
        return TYPE;
    }
}

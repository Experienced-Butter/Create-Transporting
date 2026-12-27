package com.experiencedbutter.villagetransit.freight.engine;

/**
 * A market order operation that is queued and applied in a later processing cycle.
 *
 * <p>Four operation types are defined by the v0.4 rules and shipped as records:
 * {@link PostOrderAction} ({@link #POST_ORDER}), {@link AcceptOrderAction}
 * ({@link #ACCEPT_ORDER}), {@link CancelOrderAction} ({@link #CANCEL_ORDER}) and
 * {@link ReissueRequestAction} ({@link #REISSUE_REQUEST}). The interface stays open:
 * a caller may implement it with any other non-blank {@link #type()} and the engine
 * queues, orders, cancels and receipts it exactly the same way.</p>
 *
 * <p>Actions are immutable value objects; the engine never inspects or edits the
 * domain objects they carry. The {@link ActionHandler} decides what applying means.</p>
 */
public interface MarketAction {

    String POST_ORDER = "POST_ORDER";
    String ACCEPT_ORDER = "ACCEPT_ORDER";
    String CANCEL_ORDER = "CANCEL_ORDER";
    String REISSUE_REQUEST = "REISSUE_REQUEST";

    /** Action category, e.g. one of the constants above. Must not be null or blank. */
    String type();

    /** Order this action targets, or {@code null} when the action is not tied to one order. */
    default String orderId() {
        return null;
    }

    /** Short human-readable description useful for logs and diagnostics. */
    default String describe() {
        String order = orderId();
        return order == null || order.isBlank() ? type() : type() + "(" + order + ")";
    }
}

package com.experiencedbutter.villagetransit.freight.service;

import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.OrderStatus;
import com.experiencedbutter.villagetransit.freight.TradePolicy;
import com.experiencedbutter.villagetransit.freight.engine.AcceptOrderAction;
import com.experiencedbutter.villagetransit.freight.engine.ActionHandler;
import com.experiencedbutter.villagetransit.freight.engine.ApplyResult;
import com.experiencedbutter.villagetransit.freight.engine.CancelOrderAction;
import com.experiencedbutter.villagetransit.freight.engine.MarketAction;
import com.experiencedbutter.villagetransit.freight.engine.PostOrderAction;
import com.experiencedbutter.villagetransit.freight.engine.ReissueRequestAction;
import com.experiencedbutter.villagetransit.freight.state.FreightState;

import java.util.Objects;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * Pure-Java {@link ActionHandler} for the v0.4 freight order operations. It applies
 * queued {@link MarketAction}s to the shared {@link FreightState} on the calling
 * (server main) thread and never touches Minecraft classes.
 *
 * <h2>Operations</h2>
 * <ul>
 *   <li><b>POST_ORDER</b> – stores {@link PostOrderAction#order()} in the state.
 *       An order id that is already present fails with {@link #REASON_DUPLICATE_ORDER}.
 *       Success result: the order id ({@link String}).</li>
 *   <li><b>ACCEPT_ORDER</b> – locks an OPEN village demand to the organization via
 *       {@link FreightOrder#lockOrganization(String, java.util.Map)}.
 *       Failures: {@link #REASON_ORDER_NOT_FOUND}, {@link #REASON_ALREADY_LOCKED}
 *       (a seller / locked organization is already present), {@link #REASON_ORDER_NOT_OPEN}
 *       (cancelled, expired or otherwise not OPEN) and {@link #REASON_INVALID_WEIGHTS}
 *       (weights empty, negative or not summing to 10000 basis points; the
 *       {@link IllegalArgumentException} thrown by the domain is caught here and never
 *       escapes). Success result: the order id ({@link String}).</li>
 *   <li><b>CANCEL_ORDER</b> – calls {@link FreightOrder#cancel(long)} with
 *       {@code clock.getAsLong()} (the domain ignores the timestamp today, but the
 *       injected clock keeps the call deterministic for tests and future use).
 *       Failures: {@link #REASON_ORDER_NOT_FOUND} and {@link #REASON_ALREADY_CLOSED}
 *       (completed, cancelled or expired). Success result: the order id ({@link String}).</li>
 *   <li><b>REISSUE_REQUEST</b> – basic validation for this phase: unknown order →
 *       {@link #REASON_ORDER_NOT_FOUND}; order not active (completed / cancelled /
 *       expired) → {@link #REASON_ORDER_CLOSED}; direction whose
 *       {@link TradePolicy#manualReissueAllowed()} is false (village → village,
 *       village → organization) or an OPEN demand without a direction →
 *       {@link #REASON_MANUAL_REISSUE_NOT_ALLOWED}. Allowed directions (organization →
 *       village, organization ↔ organization) return an APPLIED result carrying a
 *       {@link ReissueAcceptance} with outcome {@link #RESULT_REISSUE_ACCEPTED} and
 *       {@code materialized = false}. <b>No replacement package is created, no order or
 *       package state is mutated and {@code onChanged} is not invoked.</b> Requester
 *       authorization (which organization may reissue) is intentionally not enforced
 *       in this phase; see the class report.</li>
 * </ul>
 *
 * <h2>Failure & exception policy</h2>
 * {@link #apply(MarketAction)} never lets a {@link RuntimeException} escape: unknown
 * action types and foreign {@link MarketAction} implementations reuse a known type
 * string without being one of the four records, null actions and unexpected runtime
 * failures all come back as {@link ApplyResult#failed(String)} (unexpected ones with
 * the prefix {@link #REASON_HANDLER_ERROR_PREFIX}). The only exception thrown by this
 * class is {@link NullPointerException} from the constructor for null required
 * arguments.
 *
 * <h2>Change notification</h2>
 * Every successful mutation (POST / ACCEPT / CANCEL) invokes {@code onChanged} once
 * after the state was mutated, so the Minecraft layer can mark its {@code SavedData}
 * dirty. Failures and the record-only REISSUE acceptance never invoke it. An exception
 * thrown by {@code onChanged} is swallowed so a listener bug can never turn an already
 * applied mutation into a reported failure.
 *
 * <p>Not thread-safe: intended for the server main thread (the
 * {@code MarketCycleEngine} calls it synchronously inside {@code tick}).</p>
 */
public final class FreightActionHandler implements ActionHandler {

    // ------------------------------------------------------------------ reason codes

    public static final String REASON_NULL_ACTION = "null_action";
    public static final String REASON_UNKNOWN_ACTION_TYPE = "unknown_action_type";
    public static final String REASON_INVALID_ACTION_PAYLOAD = "invalid_action_payload";
    public static final String REASON_DUPLICATE_ORDER = "duplicate_order";
    public static final String REASON_ORDER_NOT_FOUND = "order_not_found";
    public static final String REASON_ALREADY_LOCKED = "already_locked";
    public static final String REASON_ORDER_NOT_OPEN = "order_not_open";
    public static final String REASON_INVALID_WEIGHTS = "invalid_weights";
    public static final String REASON_ALREADY_CLOSED = "already_closed";
    public static final String REASON_ORDER_CLOSED = "order_closed";
    public static final String REASON_MANUAL_REISSUE_NOT_ALLOWED = "manual_reissue_not_allowed";
    /** Prefix of the failure reason used when an unexpected RuntimeException is caught. */
    public static final String REASON_HANDLER_ERROR_PREFIX = "handler_error: ";

    // ------------------------------------------------------------------ result codes

    /** {@link ReissueAcceptance#outcome()} of a manual reissue that passed validation. */
    public static final String RESULT_REISSUE_ACCEPTED = "reissue_accepted";

    private final FreightState state;
    private final LongSupplier clock;
    private final Runnable onChanged;

    public FreightActionHandler(FreightState state) {
        this(state, System::currentTimeMillis, null);
    }

    public FreightActionHandler(FreightState state, Runnable onChanged) {
        this(state, System::currentTimeMillis, onChanged);
    }

    /**
     * @param state     shared freight state to mutate, must not be null
     * @param clock     wall-clock source in epoch milliseconds for time-stamped
     *                  mutations, must not be null (default {@code System::currentTimeMillis})
     * @param onChanged invoked after every successful state mutation; {@code null} is
     *                  treated as a no-op
     */
    public FreightActionHandler(FreightState state, LongSupplier clock, Runnable onChanged) {
        this.state = Objects.requireNonNull(state, "state");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.onChanged = onChanged == null ? () -> { } : onChanged;
    }

    // ------------------------------------------------------------------ accessors

    public FreightState state() {
        return state;
    }

    public LongSupplier clock() {
        return clock;
    }

    // ------------------------------------------------------------------ ActionHandler

    @Override
    public ApplyResult apply(MarketAction action) {
        if (action == null) {
            return ApplyResult.failed(REASON_NULL_ACTION);
        }
        try {
            String type = action.type();
            if (type == null) {
                return ApplyResult.failed(REASON_UNKNOWN_ACTION_TYPE);
            }
            return switch (type) {
                case MarketAction.POST_ORDER -> handlePost(action);
                case MarketAction.ACCEPT_ORDER -> handleAccept(action);
                case MarketAction.CANCEL_ORDER -> handleCancel(action);
                case MarketAction.REISSUE_REQUEST -> handleReissue(action);
                default -> ApplyResult.failed(REASON_UNKNOWN_ACTION_TYPE);
            };
        } catch (RuntimeException e) {
            return ApplyResult.failed(describeHandlerError(e));
        }
    }

    // ------------------------------------------------------------------ handlers

    private ApplyResult handlePost(MarketAction action) {
        if (!(action instanceof PostOrderAction post)) {
            return ApplyResult.failed(REASON_INVALID_ACTION_PAYLOAD);
        }
        FreightOrder order = post.order();
        if (order == null) {
            return ApplyResult.failed(REASON_INVALID_ACTION_PAYLOAD);
        }
        if (state.order(order.id()).isPresent()) {
            return ApplyResult.failed(REASON_DUPLICATE_ORDER);
        }
        if (order.buyer().isVillage()
                && state.activeOrderCountForVillage(order.buyer().id())
                >= FreightWorldData.MAX_ACTIVE_VILLAGE_ORDERS) {
            return ApplyResult.failed("village_order_limit");
        }
        if (!state.putOrder(order)) {
            return ApplyResult.failed(REASON_DUPLICATE_ORDER);
        }
        notifyChanged();
        return ApplyResult.applied(order.id());
    }

    private ApplyResult handleAccept(MarketAction action) {
        if (!(action instanceof AcceptOrderAction accept)) {
            return ApplyResult.failed(REASON_INVALID_ACTION_PAYLOAD);
        }
        FreightOrder order = state.order(accept.orderId()).orElse(null);
        if (order == null) {
            return ApplyResult.failed(REASON_ORDER_NOT_FOUND);
        }
        if (order.lockedOrganizationId().isPresent()
                || (order.status() != OrderStatus.OPEN && order.buyer().isOrganization())) {
            return ApplyResult.failed(REASON_ALREADY_LOCKED);
        }
        if (order.status() != OrderStatus.OPEN) {
            return ApplyResult.failed(REASON_ORDER_NOT_OPEN);
        }
        final boolean locked;
        try {
            locked = order.lockOrganization(accept.organizationId(), accept.organizationWeightsBasisPoints());
        } catch (IllegalArgumentException e) {
            // Empty / non-positive / not-summing-to-10000 weights: domain rejection, never escape.
            return ApplyResult.failed(REASON_INVALID_WEIGHTS);
        }
        if (!locked) {
            // AcceptOrderAction guarantees a non-blank organization id, so a false return here
            // can only come from the order's state; classify it for the receipt.
            if (order.lockedOrganizationId().isPresent()
                    || (order.status() != OrderStatus.OPEN && order.buyer().isOrganization())) {
                return ApplyResult.failed(REASON_ALREADY_LOCKED);
            }
            return ApplyResult.failed(REASON_ORDER_NOT_OPEN);
        }
        notifyChanged();
        return ApplyResult.applied(order.id());
    }

    private ApplyResult handleCancel(MarketAction action) {
        if (!(action instanceof CancelOrderAction cancel)) {
            return ApplyResult.failed(REASON_INVALID_ACTION_PAYLOAD);
        }
        FreightOrder order = state.order(cancel.orderId()).orElse(null);
        if (order == null) {
            return ApplyResult.failed(REASON_ORDER_NOT_FOUND);
        }
        boolean cancelled = order.cancel(clock.getAsLong());
        if (!cancelled) {
            return ApplyResult.failed(REASON_ALREADY_CLOSED);
        }
        notifyChanged();
        return ApplyResult.applied(order.id());
    }

    private ApplyResult handleReissue(MarketAction action) {
        if (!(action instanceof ReissueRequestAction reissue)) {
            return ApplyResult.failed(REASON_INVALID_ACTION_PAYLOAD);
        }
        FreightOrder order = state.order(reissue.orderId()).orElse(null);
        if (order == null) {
            return ApplyResult.failed(REASON_ORDER_NOT_FOUND);
        }
        if (!order.isActive()) {
            return ApplyResult.failed(REASON_ORDER_CLOSED);
        }
        Optional<TradePolicy> policy = order.policy();
        if (policy.isEmpty() || !policy.get().manualReissueAllowed()) {
            // Village -> village and village -> organization cannot be reissued manually;
            // an OPEN village demand has no direction yet and therefore no reissue policy.
            return ApplyResult.failed(REASON_MANUAL_REISSUE_NOT_ALLOWED);
        }
        ReissueAcceptance acceptance = new ReissueAcceptance(RESULT_REISSUE_ACCEPTED, order.id(),
                reissue.requestedBy().id(), reissue.requestedBy().kind().name(), reissue.packageId(), false);
        // Record-only: no package is materialized and the state is unchanged.
        return ApplyResult.applied(acceptance);
    }

    // ------------------------------------------------------------------ internals

    private void notifyChanged() {
        try {
            onChanged.run();
        } catch (RuntimeException ignored) {
            // The state mutation already happened; a misbehaving listener must not fail the action.
        }
    }

    private static String describeHandlerError(RuntimeException e) {
        String message = e.getMessage();
        String name = e.getClass().getSimpleName();
        return REASON_HANDLER_ERROR_PREFIX + (message == null || message.isBlank() ? name : name + ": " + message);
    }
}

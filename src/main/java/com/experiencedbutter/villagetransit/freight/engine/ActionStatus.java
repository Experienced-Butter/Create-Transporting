package com.experiencedbutter.villagetransit.freight.engine;

/**
 * Lifecycle of a queued market order operation.
 *
 * <pre>
 *   PENDING --(cycle starts, handler runs)--> PROCESSING --> APPLIED | FAILED
 *   PENDING --(cancelPending)---------------> CANCELLED
 * </pre>
 *
 * <p>{@link #PROCESSING} is only observable while the {@link ActionHandler} is running
 * (for example from a re-entrant query inside the handler); once the handler returns the
 * action is terminal. A terminal action is never executed again.</p>
 */
public enum ActionStatus {
    /** Queued, waiting for its target processing cycle. Message: "等待处理". */
    PENDING,
    /** Currently being applied by the handler. Message: "处理中". */
    PROCESSING,
    /** Handler reported success. Message: "已生效". */
    APPLIED,
    /** Handler reported failure (or threw / returned null). Message: failure reason. */
    FAILED,
    /** Cancelled by the caller before it was ever processed. Message: "已取消". */
    CANCELLED;

    /** True for APPLIED, FAILED and CANCELLED: the action will never run and cannot be cancelled. */
    public boolean isTerminal() {
        return this == APPLIED || this == FAILED || this == CANCELLED;
    }

    /** True for APPLIED and FAILED: the handler was invoked and produced a result. */
    public boolean isHandled() {
        return this == APPLIED || this == FAILED;
    }
}

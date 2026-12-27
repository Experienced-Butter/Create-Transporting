package com.experiencedbutter.villagetransit.freight.engine;

import java.util.Objects;

/**
 * Result of {@link MarketCycleEngine#cancelPending(String)}.
 *
 * <p>Only PENDING actions can be cancelled. Everything else is rejected with a stable
 * machine-readable {@link #reason()} (see the {@code REASON_*} constants) and leaves the
 * action untouched.</p>
 */
public record CancelOutcome(boolean cancelled, String actionId, String reason, ActionStatus status,
                            ActionRecord action) {

    public static final String REASON_NOT_FOUND = "not_found";
    public static final String REASON_PROCESSING = "already_processing";
    public static final String REASON_ALREADY_APPLIED = "already_applied";
    public static final String REASON_ALREADY_FAILED = "already_failed";
    public static final String REASON_ALREADY_CANCELLED = "already_cancelled";

    public CancelOutcome {
        Objects.requireNonNull(actionId, "actionId");
        reason = reason == null ? "" : reason;
    }

    static CancelOutcome cancelled(ActionRecord record) {
        Objects.requireNonNull(record, "record");
        return new CancelOutcome(true, record.actionId(), "", ActionStatus.CANCELLED, record);
    }

    static CancelOutcome rejected(String actionId, ActionRecord current, String reason) {
        Objects.requireNonNull(reason, "reason");
        return new CancelOutcome(false, actionId, reason, current == null ? null : current.status(), current);
    }

    /** True when the action id exists (whether or not the cancellation succeeded). */
    public boolean found() {
        return action != null;
    }

    /** Human-readable feedback for GUIs. */
    public String message() {
        if (cancelled) {
            return MarketCycleEngine.MESSAGE_CANCELLED;
        }
        return switch (reason) {
            case REASON_NOT_FOUND -> "未找到该操作";
            case REASON_PROCESSING -> "操作正在处理中，无法取消";
            case REASON_ALREADY_APPLIED -> "操作已生效，无法取消";
            case REASON_ALREADY_FAILED -> "操作已失败，无法取消";
            case REASON_ALREADY_CANCELLED -> "操作已取消，无需重复取消";
            default -> reason;
        };
    }
}

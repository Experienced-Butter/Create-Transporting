package com.experiencedbutter.villagetransit.freight.engine;

/**
 * Outcome returned by an {@link ActionHandler} for one action.
 *
 * <p>Failures must carry a non-blank reason; the engine copies it into the action's
 * {@code message} (and into {@code result} when no failure payload is given). Success
 * may carry an arbitrary result object (for example the locked organization id, a new
 * package id, or a settlement summary).</p>
 */
public record ApplyResult(boolean success, String reason, Object result) {

    public ApplyResult {
        reason = reason == null ? "" : reason.trim();
        if (!success && reason.isEmpty()) {
            throw new IllegalArgumentException("a failed ApplyResult requires a non-blank reason");
        }
    }

    public static ApplyResult applied() {
        return new ApplyResult(true, "", null);
    }

    public static ApplyResult applied(Object result) {
        return new ApplyResult(true, "", result);
    }

    public static ApplyResult failed(String reason) {
        return new ApplyResult(false, reason, null);
    }

    public static ApplyResult failed(String reason, Object result) {
        return new ApplyResult(false, reason, result);
    }

    public boolean failed() {
        return !success;
    }
}

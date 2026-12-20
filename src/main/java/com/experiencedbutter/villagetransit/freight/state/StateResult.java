package com.experiencedbutter.villagetransit.freight.state;

/**
 * Outcome of a void {@link FreightState} operation (delete market, dissolve
 * organization, import an object). On failure {@code reason} is a stable
 * machine-readable code such as {@code not_found}, {@code not_owner},
 * {@code duplicate_id}, {@code name_in_use} or {@code unknown_organization}.
 */
public record StateResult(boolean success, String reason) {

    public StateResult {
        reason = reason == null ? "" : reason;
    }

    public static StateResult ok() {
        return new StateResult(true, "");
    }

    public static StateResult rejected(String reason) {
        return new StateResult(false, reason);
    }
}

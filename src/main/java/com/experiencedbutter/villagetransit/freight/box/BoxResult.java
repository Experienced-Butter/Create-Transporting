package com.experiencedbutter.villagetransit.freight.box;

/**
 * Outcome of a receiving-box lifecycle operation (bind / activate / rebind /
 * suspend / resume / rename / remove). Rejections carry a stable snake_case
 * {@code reason} plus the box status that remained in effect.
 *
 * @param accepted             whether the operation took effect
 * @param reason               empty when accepted, otherwise the rejection reason
 * @param status               box status after the call
 * @param fullAddress          box full address after the call, or null while unbound
 * @param quarantineUntilMillis quarantine end timestamp (0 unless QUARANTINE)
 */
public record BoxResult(
        boolean accepted,
        String reason,
        BoxStatus status,
        String fullAddress,
        long quarantineUntilMillis
) {

    public BoxResult {
        reason = reason == null ? "" : reason;
        if (accepted) {
            reason = "";
        } else if (reason.isEmpty()) {
            reason = "rejected";
        }
        if (status == null) {
            throw new IllegalArgumentException("status must not be null");
        }
        if (quarantineUntilMillis < 0L) {
            throw new IllegalArgumentException("quarantineUntilMillis must be >= 0");
        }
    }

    public static BoxResult accepted(BoxStatus status, String fullAddress, long quarantineUntilMillis) {
        return new BoxResult(true, "", status, fullAddress, quarantineUntilMillis);
    }

    public static BoxResult rejected(BoxStatus status, String fullAddress, long quarantineUntilMillis,
                                     String reason) {
        return new BoxResult(false, reason, status, fullAddress, quarantineUntilMillis);
    }
}

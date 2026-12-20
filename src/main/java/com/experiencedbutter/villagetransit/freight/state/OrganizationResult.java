package com.experiencedbutter.villagetransit.freight.state;

import com.experiencedbutter.villagetransit.freight.TradeOrganization;

import java.util.Objects;

/**
 * Result of {@link FreightState#createOrganization}. On success it carries the
 * new {@link TradeOrganization}; on failure {@code organization} is
 * {@code null} and {@code reason} is one of {@code invalid_id},
 * {@code invalid_name}, {@code invalid_request}, {@code duplicate_id},
 * {@code name_in_use} or {@code cooldown}.
 */
public record OrganizationResult(boolean success, TradeOrganization organization, String reason,
                                 long availableAtMillis) {

    public OrganizationResult {
        reason = reason == null ? "" : reason;
    }

    public static OrganizationResult ok(TradeOrganization organization) {
        return new OrganizationResult(true, Objects.requireNonNull(organization, "organization"), "", 0L);
    }

    public static OrganizationResult rejected(String reason, long availableAtMillis) {
        return new OrganizationResult(false, null, reason, availableAtMillis);
    }

    /** Id of the created organization, or an empty string on failure. */
    public String organizationId() {
        return organization == null ? "" : organization.id();
    }
}

package com.experiencedbutter.villagetransit.freight.service;

import java.util.Optional;

/**
 * Result payload of an accepted manual {@code REISSUE_REQUEST}
 * ({@link FreightActionHandler#RESULT_REISSUE_ACCEPTED}).
 *
 * <p>This phase only validates the direction rules and records the request. No
 * replacement package is created ({@link #materialized()} is always {@code false}),
 * no {@link com.experiencedbutter.villagetransit.freight.FreightPackage} is stored in
 * the state and the order is not modified. Later wiring must create the replacement
 * package when {@link #materialized()} would become {@code true}; the field exists so
 * callers can already tell "accepted" from "package actually materialized".</p>
 *
 * @param outcome           {@link FreightActionHandler#RESULT_REISSUE_ACCEPTED}
 * @param orderId           the order the request targets
 * @param requestedById     raw id of the requesting party (village or organization)
 * @param requestedByKind   {@code VILLAGE} or {@code ORGANIZATION}
 * @param replacedPackageId id of the expired/lost package being replaced, or {@code null}
 * @param materialized      {@code false}: no package was generated in this phase
 */
public record ReissueAcceptance(String outcome, String orderId, String requestedById, String requestedByKind,
                                String replacedPackageId, boolean materialized) {

    /** Only the outcome is trimmed. A blank package id means absent; nonblank ids are preserved verbatim. */
    public ReissueAcceptance {
        outcome = outcome == null ? "" : outcome.trim();
        orderId = orderId == null ? "" : orderId;
        requestedById = requestedById == null ? "" : requestedById;
        requestedByKind = requestedByKind == null ? "" : requestedByKind;
        if (replacedPackageId != null && replacedPackageId.isBlank()) {
            replacedPackageId = null;
        }
    }

    /** True when the outcome code is {@link FreightActionHandler#RESULT_REISSUE_ACCEPTED}. */
    public boolean accepted() {
        return FreightActionHandler.RESULT_REISSUE_ACCEPTED.equals(outcome);
    }

    /** The replaced package id when the request named one. */
    public Optional<String> replacedPackage() {
        return Optional.ofNullable(replacedPackageId);
    }
}

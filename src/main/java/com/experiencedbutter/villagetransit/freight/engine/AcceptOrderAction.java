package com.experiencedbutter.villagetransit.freight.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Request to accept / lock an open order for an organization. The weight snapshot is
 * taken when the action is applied (at the target cycle, not at submit time), so the
 * map is copied defensively here and the handler is expected to snapshot the
 * organization's live weights into {@link #organizationWeightsBasisPoints()} or pass
 * this copy to {@code FreightOrder.lockOrganization}.
 *
 * <p>Structural validation only: keys must be non-blank, weights must be &gt;= 0. Whether
 * the weights are acceptable (non-empty, summing to 10000) and whether the order is
 * still OPEN is decided by the handler with the real domain state.</p>
 */
public record AcceptOrderAction(String orderId, String organizationId,
                                Map<String, Integer> organizationWeightsBasisPoints) implements MarketAction {

    public static final String TYPE = MarketAction.ACCEPT_ORDER;

    public AcceptOrderAction {
        orderId = Args.requireText(orderId, "orderId");
        organizationId = Args.requireText(organizationId, "organizationId");
        Objects.requireNonNull(organizationWeightsBasisPoints, "organizationWeightsBasisPoints");
        Map<String, Integer> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : organizationWeightsBasisPoints.entrySet()) {
            String member = Args.requireText(entry.getKey(), "organizationWeightsBasisPoints key");
            Integer weight = entry.getValue();
            if (weight == null || weight < 0) {
                throw new IllegalArgumentException(
                        "organization weight for " + member + " must be >= 0");
            }
            copy.put(member, weight);
        }
        organizationWeightsBasisPoints = Collections.unmodifiableMap(copy);
    }

    @Override
    public String type() {
        return TYPE;
    }
}

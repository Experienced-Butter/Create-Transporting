package com.experiencedbutter.villagetransit.freight;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Outcome of feeding a package into an order. */
public record DeliveryResult(
        boolean accepted,
        String reason,
        String orderId,
        String packageId,
        Map<String, Integer> consumed,
        Map<String, Integer> excess,
        boolean completed,
        OrderStatus status,
        long settledAtMillis
) {
    public DeliveryResult {
        consumed = Collections.unmodifiableMap(new LinkedHashMap<>(consumed));
        excess = Collections.unmodifiableMap(new LinkedHashMap<>(excess));
    }

    public static DeliveryResult rejected(String reason, String orderId, String packageId, OrderStatus status,
                                          long nowMillis) {
        return new DeliveryResult(false, reason, orderId, packageId, Map.of(), Map.of(), false, status, nowMillis);
    }
}

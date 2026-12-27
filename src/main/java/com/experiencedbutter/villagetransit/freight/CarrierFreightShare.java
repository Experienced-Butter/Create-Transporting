package com.experiencedbutter.villagetransit.freight;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Splits the order freight fee among the carrier wallet recipients recorded in
 * {@link CarrierRef}. Manual players and train owners receive everything; physical
 * structures split driver / owner using {@link FreightSettings#structureDriverPenaltyShare()}
 * (same ratio as the penalty split). Missing driver or driver == owner pays the owner once.
 */
public final class CarrierFreightShare {

    private CarrierFreightShare() {
    }

    public record Split(long total, Map<String, Long> shares) {
        public Split {
            shares = Collections.unmodifiableMap(new LinkedHashMap<>(shares));
        }
    }

    public static Split calculate(FreightSettings settings, long freightFee, CarrierRef carrier) {
        if (settings == null || carrier == null || freightFee <= 0L) {
            return new Split(0L, Map.of());
        }
        Map<String, Long> shares = new LinkedHashMap<>();
        switch (carrier.kind()) {
            case MANUAL_PLAYER, TRAIN -> shares.put(carrier.actorId(), freightFee);
            case PHYSICAL_STRUCTURE -> {
                String owner = carrier.structureOwnerId();
                String driver = carrier.driverId();
                if (driver == null || driver.isBlank() || driver.equals(owner)) {
                    shares.put(owner, freightFee);
                } else {
                    long driverShare = Math.round(freightFee * settings.structureDriverPenaltyShare());
                    long ownerShare = freightFee - driverShare;
                    if (driverShare > 0L) {
                        shares.put(driver, driverShare);
                    }
                    if (ownerShare > 0L) {
                        shares.put(owner, ownerShare);
                    }
                }
            }
        }
        return new Split(freightFee, shares);
    }
}

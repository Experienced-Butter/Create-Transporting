package com.experiencedbutter.villagetransit.freight;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Village -> village reissue-failure penalty: freightFee * multiplier (default 2x).
 * The driver pays the main share of a physical-structure loss; the structure
 * owner pays the rest. If owner and driver are the same player the shares merge.
 */
public final class CarrierPenalty {

    private CarrierPenalty() {
    }

    public record Split(long totalPenalty, Map<String, Long> shares) {
        public Split {
            shares = Collections.unmodifiableMap(new LinkedHashMap<>(shares));
        }
    }

    public static Split calculate(FreightSettings settings, long freightFee, CarrierRef firstCarrier) {
        if (settings == null || firstCarrier == null || freightFee <= 0L) {
            return new Split(0L, Map.of());
        }
        long total = Math.round(freightFee * settings.carrierPenaltyFreightMultiplier());
        if (total <= 0L) {
            return new Split(0L, Map.of());
        }
        Map<String, Long> shares = new LinkedHashMap<>();
        switch (firstCarrier.kind()) {
            case MANUAL_PLAYER, TRAIN -> shares.put(firstCarrier.actorId(), total);
            case PHYSICAL_STRUCTURE -> {
                String owner = firstCarrier.structureOwnerId();
                String driver = firstCarrier.driverId();
                if (driver == null || driver.equals(owner)) {
                    shares.put(owner, total);
                } else {
                    long driverShare = Math.round(total * settings.structureDriverPenaltyShare());
                    long ownerShare = total - driverShare;
                    if (driverShare > 0L) {
                        shares.put(driver, driverShare);
                    }
                    if (ownerShare > 0L) {
                        shares.put(owner, ownerShare);
                    }
                }
            }
        }
        return new Split(total, shares);
    }
}

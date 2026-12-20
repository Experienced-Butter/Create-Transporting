package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Resolves the destination receiving-box addresses of a village for generated
 * orders. The pure domain layer has no registry access, so the integration
 * layer injects the real addresses from {@code AddressRegistry}; when none are
 * available the generator can fall back to {@link #placeholders()}.
 */
@FunctionalInterface
public interface VillageAddressResolver {

    /**
     * Delivery addresses (full {@code market/suffix} addresses) of the given
     * village's active receiving box(es). May return an empty set when the
     * village has no usable address; orders that need a delivery address are
     * then skipped.
     */
    Set<String> deliveryAddresses(VillageEconomicProfile village);

    /**
     * Placeholder resolver: for every joined market it derives the normalized
     * full address {@code market/villageId} using
     * {@link AddressRegistry#fullAddress(String, String)}. Markets whose name or
     * village id cannot form a valid address are skipped. These are stand-ins
     * only; the real integration should inject registered addresses.
     */
    static VillageAddressResolver placeholders() {
        return village -> {
            if (village == null) {
                return Set.of();
            }
            Set<String> out = new LinkedHashSet<>();
            for (String market : village.joinedMarkets()) {
                try {
                    out.add(AddressRegistry.fullAddress(market, village.villageId()));
                } catch (IllegalArgumentException ignored) {
                    // invalid market/village id combination: skip this placeholder
                }
            }
            return Collections.unmodifiableSet(out);
        };
    }
}

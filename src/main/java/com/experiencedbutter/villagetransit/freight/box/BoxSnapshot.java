package com.experiencedbutter.villagetransit.freight.box;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;

import java.util.List;

/**
 * Read-only snapshot of a receiving box for GUI rendering and serialization.
 *
 * <p>{@code marketName}, {@code suffix}, {@code fullAddress}, {@code mode}, {@code owner}
 * and {@code stationId} are null while the box is still {@link BoxStatus#UNBOUND}.
 * {@code quarantineUntilMillis} is non-zero only in {@link BoxStatus#QUARANTINE}.</p>
 */
public record BoxSnapshot(
        String boxId,
        String marketName,
        String suffix,
        String fullAddress,
        AddressRegistry.Mode mode,
        TradeEntityRef owner,
        String stationId,
        BoxStatus status,
        long createdAtMillis,
        long quarantineUntilMillis,
        int capacity,
        List<StoredPackage> storedPackages
) {

    public BoxSnapshot {
        storedPackages = storedPackages == null ? List.of() : List.copyOf(storedPackages);
    }

    public int storedCount() {
        return storedPackages.size();
    }

    public int matchedCount() {
        return (int) storedPackages.stream().filter(StoredPackage::matched).count();
    }

    public int mismatchedCount() {
        return storedPackages.size() - matchedCount();
    }
}

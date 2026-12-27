package com.experiencedbutter.villagetransit.freight;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * An order-bound package. New and old packages stay valid; settlement is capped
 * by the order's remaining requirements, never by voiding an old package.
 * Village -> village packages are virtual waybills without real items, so
 * intercepting one never yields goods. Only taking a package out of the origin
 * box starts the 24h timeout and records the first carrier.
 */
public final class FreightPackage {

    public enum State {
        /** Materialized in the origin receiving box for manual pickup or loading. */
        IN_BOX,
        /** Left the origin box / loaded on a train or structure. */
        IN_TRANSIT,
        DELIVERED,
        /** Timed out and auto-deleted (may trigger village auto reissue). */
        EXPIRED,
        /** Destroyed before timeout (lava, void, death, ...). */
        DESTROYED
    }

    private final String packageId;
    private final String orderId;
    private final String targetAddress;
    private final boolean virtual;
    private final Map<String, Integer> contents;
    private final long createdAtMillis;

    private State state;
    private Long inTransitAtMillis;
    private long expiresAtMillis;
    private CarrierRef firstCarrier;

    private FreightPackage(String packageId, String orderId, String targetAddress, boolean virtual,
                           Map<String, Integer> contents, long createdAtMillis, State state) {
        this.packageId = packageId;
        this.orderId = orderId;
        this.targetAddress = targetAddress;
        this.virtual = virtual;
        this.contents = contents;
        this.createdAtMillis = createdAtMillis;
        this.state = state;
    }

    public static FreightPackage inBox(String packageId, String orderId, String targetAddress, boolean virtual,
                                      Map<String, Integer> contents, long createdAtMillis) {
        if (packageId == null || packageId.isBlank() || orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException("packageId and orderId must not be blank");
        }
        if (targetAddress == null || targetAddress.isBlank()) {
            throw new IllegalArgumentException("targetAddress must not be blank");
        }
        Map<String, Integer> copy = new LinkedHashMap<>();
        if (contents != null) {
            for (var e : contents.entrySet()) {
                if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null || e.getValue() <= 0) {
                    throw new IllegalArgumentException("invalid package contents");
                }
                copy.put(e.getKey().trim(), e.getValue());
            }
        }
        if (virtual && !copy.isEmpty()) {
            throw new IllegalArgumentException("village -> village virtual packages must not contain real items");
        }
        if (!virtual && copy.isEmpty()) {
            throw new IllegalArgumentException("real packages need at least one item");
        }
        return new FreightPackage(packageId.trim(), orderId.trim(), targetAddress.trim(), virtual,
                Collections.unmodifiableMap(copy), createdAtMillis, State.IN_BOX);
    }

    /**
     * Restores a package with its persisted lifecycle state, timer and first-carrier
     * snapshot. Basic identity/contents validation is identical to {@link #inBox},
     * and state/timer combinations are checked so corrupted data is rejected:
     * <ul>
     *   <li>IN_BOX: no in-transit timestamp, no expiry, no first carrier.</li>
     *   <li>IN_TRANSIT / DELIVERED / EXPIRED: inTransitAtMillis present,
     *       expiresAtMillis greater than it, firstCarrier present.</li>
     *   <li>DESTROYED: either never left the origin box (no transit data) or
     *       was destroyed in transit (same transit data as IN_TRANSIT).</li>
     * </ul>
     */
    public static FreightPackage restore(String packageId, String orderId, String targetAddress, boolean virtual,
                                         Map<String, Integer> contents, long createdAtMillis, State state,
                                         Long inTransitAtMillis, long expiresAtMillis, CarrierRef firstCarrier) {
        if (state == null) {
            throw new IllegalArgumentException("state must not be null");
        }
        if (expiresAtMillis < 0L) {
            throw new IllegalArgumentException("expiresAtMillis must be >= 0");
        }
        FreightPackage pkg = inBox(packageId, orderId, targetAddress, virtual, contents, createdAtMillis);
        boolean hasTransit = inTransitAtMillis != null;
        switch (state) {
            case IN_BOX -> {
                if (hasTransit || expiresAtMillis != 0L || firstCarrier != null) {
                    throw new IllegalArgumentException(
                            "IN_BOX package must not have transit, expiry or carrier data");
                }
            }
            case IN_TRANSIT, EXPIRED -> requireTransitData(state, inTransitAtMillis, expiresAtMillis,
                    firstCarrier);
            case DELIVERED -> {
                // Legacy reconciliation may mark a package DELIVERED when its order completed while
                // the package record was still IN_BOX (no transit metadata). Accept that legacy shape;
                // packages that do carry any transit metadata must still be fully valid.
                if (hasTransit || expiresAtMillis != 0L || firstCarrier != null) {
                    requireTransitData(state, inTransitAtMillis, expiresAtMillis, firstCarrier);
                }
            }
            case DESTROYED -> {
                if (hasTransit) {
                    requireTransitData(state, inTransitAtMillis, expiresAtMillis, firstCarrier);
                } else if (expiresAtMillis != 0L || firstCarrier != null) {
                    throw new IllegalArgumentException(
                            "DESTROYED package without inTransitAtMillis must not have expiry or carrier data");
                }
            }
        }
        pkg.state = state;
        pkg.inTransitAtMillis = inTransitAtMillis;
        pkg.expiresAtMillis = expiresAtMillis;
        pkg.firstCarrier = firstCarrier;
        return pkg;
    }

    private static void requireTransitData(State state, Long inTransitAtMillis, long expiresAtMillis,
                                           CarrierRef firstCarrier) {
        if (inTransitAtMillis == null || expiresAtMillis <= inTransitAtMillis || firstCarrier == null) {
            throw new IllegalArgumentException(state + " package requires inTransitAtMillis, a later "
                    + "expiresAtMillis and a firstCarrier");
        }
    }

    /**
     * Takes the package out of the origin box; starts the 24h timer and records the
     * first carrier snapshot if none was recorded yet. Returns the snapshot.
     */
    public CarrierRef takeFromOrigin(CarrierRef carrier, long nowMillis, FreightSettings settings) {
        Objects.requireNonNull(carrier, "carrier");
        Objects.requireNonNull(settings, "settings");
        if (state != State.IN_BOX) {
            throw new IllegalStateException("package is not in the origin box: " + state);
        }
        if (targetAddress.isBlank()) {
            throw new IllegalStateException("package has no target address");
        }
        this.state = State.IN_TRANSIT;
        this.inTransitAtMillis = nowMillis;
        this.expiresAtMillis = nowMillis + settings.packageTimeoutMillis();
        if (this.firstCarrier == null) {
            this.firstCarrier = carrier;
        }
        return this.firstCarrier;
    }

    public boolean markDelivered(long nowMillis) {
        if (state != State.IN_TRANSIT) {
            return false;
        }
        this.state = State.DELIVERED;
        return true;
    }

    /** Legacy/reconciliation: a package belonging to a COMPLETED order is delivered even if it was still IN_BOX. */
    public boolean markDeliveredForCompletedOrder(long nowMillis) {
        if (state == State.IN_TRANSIT) {
            this.state = State.DELIVERED;
            return true;
        }
        if (state == State.IN_BOX) {
            // Keep persisted transit invariants valid for legacy IN_BOX -> DELIVERED reconciliation.
            this.inTransitAtMillis = nowMillis;
            this.expiresAtMillis = Long.MAX_VALUE;
            if (this.firstCarrier == null) this.firstCarrier = CarrierRef.manualPlayer("legacy_reconcile");
            this.state = State.DELIVERED;
            return true;
        }
        return false;
    }

    /** Called by the periodic expiry pass; deletes the package once its 24h timer elapsed. */
    public boolean expireIfDue(long nowMillis) {
        if (state == State.IN_TRANSIT && nowMillis >= expiresAtMillis) {
            this.state = State.EXPIRED;
            return true;
        }
        return false;
    }

    /**
     * Marks the package as having reached its destination mailbox. From this point on it must
     * never expire (unloaded receiving boxes keep it until a player or machine takes it).
     */
    public void markArrivedAtDestination() {
        if (state == State.IN_TRANSIT) {
            this.expiresAtMillis = Long.MAX_VALUE;
        }
    }

    public void markDestroyed() {
        if (state == State.IN_TRANSIT || state == State.IN_BOX) {
            this.state = State.DESTROYED;
        }
    }

    public boolean isTimedOut(long nowMillis) {
        return state == State.IN_TRANSIT && nowMillis >= expiresAtMillis;
    }

    public boolean isOpen() {
        return state == State.IN_BOX || state == State.IN_TRANSIT;
    }

    public String packageId() {
        return packageId;
    }

    public String orderId() {
        return orderId;
    }

    public String targetAddress() {
        return targetAddress;
    }

    public boolean virtual() {
        return virtual;
    }

    public Map<String, Integer> contents() {
        return contents;
    }

    public long createdAtMillis() {
        return createdAtMillis;
    }

    public State state() {
        return state;
    }

    public Optional<Long> inTransitAtMillis() {
        return Optional.ofNullable(inTransitAtMillis);
    }

    public long expiresAtMillis() {
        return expiresAtMillis;
    }

    public Optional<CarrierRef> firstCarrier() {
        return Optional.ofNullable(firstCarrier);
    }
}

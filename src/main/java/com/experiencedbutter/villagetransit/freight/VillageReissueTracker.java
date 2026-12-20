package com.experiencedbutter.villagetransit.freight;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Tracks the village -> village reissue chain per order:
 *  - first failed in-transit package: deleted, village auto-materializes exactly one replacement;
 *  - if the replacement also fails: charge the FIRST carrier (snapshot from the first package)
 *    freightFee * penaltyMultiplier (default 2x), never the replacement's carrier;
 *  - packages that were never taken from the origin box simply remain in the box (no expiry).
 *
 * <p>Players can never trigger this for village packages; only the village side does.</p>
 */
public final class VillageReissueTracker {

    public record Decision(boolean expired, boolean reissue, boolean penalize, String reason,
                           CarrierPenalty.Split penalty, String originalCarrierId) {
        public static Decision none(String reason) {
            return new Decision(false, false, false, reason, new CarrierPenalty.Split(0L, Map.of()), null);
        }
    }

    private static final class Record {
        CarrierRef firstCarrier;
        int reissuesUsed;

        Record(CarrierRef firstCarrier) {
            this.firstCarrier = firstCarrier;
        }
    }

    private final Map<String, Record> records = new HashMap<>();
    private final Set<String> processedPackages = new HashSet<>();

    /**
     * Call when a village -> village package timed out (or expired in the periodic pass).
     * The package must already be in the EXPIRED state (or due to expire).
     */
    public Decision onPackageExpired(FreightOrder order, FreightPackage pkg, long nowMillis, FreightSettings settings) {
        if (order == null || pkg == null || settings == null) {
            return Decision.none("invalid_request");
        }
        Optional<TradeDirection> direction = order.direction();
        if (direction.isEmpty() || direction.get() != TradeDirection.VILLAGE_TO_VILLAGE) {
            return Decision.none("not_village_to_village");
        }
        if (!order.id().equals(pkg.orderId())) {
            return Decision.none("order_mismatch");
        }
        if (!pkg.virtual()) {
            return Decision.none("not_virtual_package");
        }
        if (order.status() == OrderStatus.COMPLETED || order.status() == OrderStatus.CANCELLED
                || order.status() == OrderStatus.EXPIRED) {
            return Decision.none("order_closed");
        }
        if (pkg.state() != FreightPackage.State.EXPIRED) {
            if (pkg.state() == FreightPackage.State.IN_TRANSIT) {
                pkg.expireIfDue(nowMillis);
            }
            if (pkg.state() != FreightPackage.State.EXPIRED) {
                return Decision.none("package_not_expired");
            }
        }
        if (!processedPackages.add(pkg.packageId())) {
            return Decision.none("already_processed");
        }
        Record record = records.computeIfAbsent(order.id(), k -> new Record(pkg.firstCarrier().orElse(null)));
        if (record.firstCarrier == null && pkg.firstCarrier().isPresent()) {
            // First package might have expired before a carrier snapshot was recorded (should not happen in transit).
            record.firstCarrier = pkg.firstCarrier().orElse(null);
        }
        if (record.reissuesUsed < settings.villageVillageAutoReissueLimit()) {
            record.reissuesUsed++;
            return new Decision(true, true, false, "auto_reissue",
                    new CarrierPenalty.Split(0L, Map.of()),
                    record.firstCarrier == null ? null : record.firstCarrier.actorId());
        }
        CarrierRef liable = record.firstCarrier;
        if (liable == null) {
            // No carrier ever took the package: no one to charge, but do not reissue again.
            return new Decision(true, false, false, "no_carrier",
                    new CarrierPenalty.Split(0L, Map.of()), null);
        }
        CarrierPenalty.Split penalty = CarrierPenalty.calculate(settings, order.freightFee(), liable);
        return new Decision(true, false, true, "reissue_failed",
                penalty, liable.actorId());
    }

    public int reissuesUsed(String orderId) {
        Record record = records.get(orderId);
        return record == null ? 0 : record.reissuesUsed;
    }

    public Optional<CarrierRef> firstCarrier(String orderId) {
        Record record = records.get(orderId);
        return record == null ? Optional.empty() : Optional.ofNullable(record.firstCarrier);
    }

    public void clear(String orderId) {
        records.remove(orderId);
    }
}

package com.experiencedbutter.villagetransit.freight.box;

/**
 * Settlement callback invoked by {@link ReceivingBox#receivePackage} for a package
 * whose target address matches the box's current full address. It is invoked at
 * most once per received package, before the package is stored; auto-output never
 * settles again.
 *
 * <p>The service layer behind this callback owns order progress and payment
 * (package contents are not part of this pure domain model). It must be
 * idempotent/defensive: the receiving box stores the package even when settlement
 * fails and records the returned reason without swallowing the package.</p>
 */
@FunctionalInterface
public interface PackageSettlement {

    SettlementOutcome settle(String packageId, String orderId, boolean virtual);
}

package com.experiencedbutter.villagetransit.freight.box;

/**
 * Immutable snapshot of one package stored in a receiving box slot.
 *
 * <p>{@code matched} is decided once, when the package is received, by comparing
 * {@code targetAddress} with the box's full address at that moment. Renaming the
 * box suffix later does not rewrite packages that are already stored: old-address
 * packages in transit are not redirected and simply arrive as mismatched.</p>
 *
 * <p>{@code settled} is true only when the package was address-matched and the
 * settlement callback reported success. A matched package whose settlement failed
 * (or threw) is still stored with {@code matched=true}, {@code settled=false} and
 * a non-empty {@code settlementFailure}; the callback is never invoked again for
 * the same stored package.</p>
 *
 * @param packageId        unique package id (trimmed)
 * @param orderId          bound order id (trimmed)
 * @param targetAddress    package target address as written on the package (trimmed)
 * @param virtual          true for village -> village virtual waybills (no real items)
 * @param matched          whether targetAddress matched the box full address on arrival
 * @param settled          whether the settlement callback succeeded (only for matched)
 * @param settlementFailure failure reason when matched but not settled, otherwise empty
 * @param storedAtMillis   timestamp the package was placed into the box
 */
public record StoredPackage(
        String packageId,
        String orderId,
        String targetAddress,
        boolean virtual,
        boolean matched,
        boolean settled,
        String settlementFailure,
        long storedAtMillis
) {

    public StoredPackage {
        if (packageId == null || packageId.isBlank()) {
            throw new IllegalArgumentException("packageId must not be blank");
        }
        if (orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException("orderId must not be blank");
        }
        if (targetAddress == null || targetAddress.isBlank()) {
            throw new IllegalArgumentException("targetAddress must not be blank");
        }
        packageId = packageId.trim();
        orderId = orderId.trim();
        targetAddress = targetAddress.trim();
        settlementFailure = settlementFailure == null ? "" : settlementFailure.trim();
        if (settled && !matched) {
            throw new IllegalArgumentException("an unmatched package cannot be settled");
        }
        if (!matched && !settlementFailure.isEmpty()) {
            throw new IllegalArgumentException("an unmatched package must not carry a settlement failure");
        }
        if (settled && !settlementFailure.isEmpty()) {
            throw new IllegalArgumentException("a settled package must not carry a settlement failure");
        }
        if (matched && !settled && settlementFailure.isEmpty()) {
            throw new IllegalArgumentException(
                    "a matched package that is not settled needs a settlement failure reason");
        }
    }

    /** True when the package matched the box address but settlement did not succeed. */
    public boolean settlementFailed() {
        return matched && !settled;
    }
}

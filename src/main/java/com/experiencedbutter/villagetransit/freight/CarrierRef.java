package com.experiencedbutter.villagetransit.freight;

import java.util.Objects;

/**
 * Snapshot of the first carrier that takes a package out of the origin box.
 * Used only for the village -> village reissue-failure penalty; it does not
 * identify the sender of ordinary packages.
 */
public record CarrierRef(
        Kind kind,
        String actorId,
        String structureOwnerId,
        String driverId
) {
    public enum Kind {
        MANUAL_PLAYER,
        TRAIN,
        PHYSICAL_STRUCTURE
    }

    public CarrierRef {
        Objects.requireNonNull(kind, "kind");
        requireId(actorId, "actorId");
        actorId = actorId.trim();
        structureOwnerId = normalizeOptional(structureOwnerId);
        driverId = normalizeOptional(driverId);
        if (kind == Kind.PHYSICAL_STRUCTURE && structureOwnerId == null) {
            throw new IllegalArgumentException("structure carrier needs a structure owner");
        }
        if (kind != Kind.PHYSICAL_STRUCTURE && (structureOwnerId != null || driverId != null)) {
            throw new IllegalArgumentException("only structure carriers carry owner/driver fields");
        }
    }

    public static CarrierRef manualPlayer(String playerId) {
        return new CarrierRef(Kind.MANUAL_PLAYER, playerId, null, null);
    }

    public static CarrierRef train(String trainOwnerId) {
        return new CarrierRef(Kind.TRAIN, trainOwnerId, null, null);
    }

    public static CarrierRef structure(String structureOwnerId, String driverId) {
        String driver = normalizeOptional(driverId);
        return new CarrierRef(Kind.PHYSICAL_STRUCTURE, driver != null ? driver : structureOwnerId.trim(),
                structureOwnerId, driver);
    }

    public boolean hasDriver() {
        return kind == Kind.PHYSICAL_STRUCTURE && driverId != null;
    }

    private static void requireId(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }

    private static String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

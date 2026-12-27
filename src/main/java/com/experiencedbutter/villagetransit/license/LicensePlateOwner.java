package com.experiencedbutter.villagetransit.license;

import net.minecraft.core.BlockPos;

import java.util.UUID;

/**
 * Result of a license plate owner lookup.
 *
 * @param uuid    owner's player UUID (wallets and payouts are keyed by UUID, also while offline)
 * @param name    last known player name, may be empty if unknown
 * @param platePos position of the license plate block that carries the ownership;
 *                 {@code null} when the owner came from the legacy nameplate fallback
 */
public record LicensePlateOwner(UUID uuid, String name, BlockPos platePos) {

    public LicensePlateOwner {
        if (uuid == null) {
            throw new IllegalArgumentException("uuid");
        }
        name = name == null ? "" : name;
        platePos = platePos == null ? null : platePos.immutable();
    }

    /** True when this owner was resolved through the legacy Aeronautics/Sable nameplate fallback. */
    public boolean legacy() {
        return platePos == null;
    }

    public static LicensePlateOwner ofPlate(UUID uuid, String name, BlockPos platePos) {
        return new LicensePlateOwner(uuid, name, platePos);
    }

    /** Legacy nameplate match: only a player name is known, never a license plate block. */
    public static LicensePlateOwner ofLegacy(UUID uuid, String name) {
        return new LicensePlateOwner(uuid, name, null);
    }
}

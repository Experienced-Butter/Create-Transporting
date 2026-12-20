package com.experiencedbutter.villagetransit.freight.box;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;

import java.util.Objects;

/**
 * Resolved binding target of a receiving box: a Create train station or docking
 * connector that is connected to track and, through platform lamps, belongs to a
 * village station or an organization trade station.
 *
 * <p>The owner kind and the mode must always agree: a {@link AddressRegistry.Mode#VILLAGE}
 * target must be owned by a village and an {@link AddressRegistry.Mode#ORGANIZATION}
 * target by a player trade organization. A target may be reported as disconnected
 * ({@code connected == false}) so callers can distinguish "resolved but link lost"
 * from "unknown station"; binding requires {@code connected == true}.</p>
 *
 * <p>Pure domain type: the Minecraft integration layer builds instances from world
 * data and returns them through {@link BindingTargetResolver}.</p>
 */
public record BindingTarget(
        String stationId,
        TradeEntityRef owner,
        AddressRegistry.Mode mode,
        boolean connected
) {

    public BindingTarget {
        if (stationId == null || stationId.isBlank()) {
            throw new IllegalArgumentException("stationId must not be blank");
        }
        stationId = stationId.trim();
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(mode, "mode");
        if (!modeMatchesOwner(mode, owner)) {
            throw new IllegalArgumentException("mode " + mode + " does not match owner kind " + owner.kind());
        }
    }

    public static BindingTarget of(String stationId, TradeEntityRef owner, AddressRegistry.Mode mode,
                                   boolean connected) {
        return new BindingTarget(stationId, owner, mode, connected);
    }

    public static BindingTarget connected(String stationId, TradeEntityRef owner, AddressRegistry.Mode mode) {
        return new BindingTarget(stationId, owner, mode, true);
    }

    public static BindingTarget disconnected(String stationId, TradeEntityRef owner, AddressRegistry.Mode mode) {
        return new BindingTarget(stationId, owner, mode, false);
    }

    /** The receiving-box mode implied by an owner: villages use VILLAGE, organizations use ORGANIZATION. */
    public static AddressRegistry.Mode modeOf(TradeEntityRef owner) {
        Objects.requireNonNull(owner, "owner");
        return owner.isVillage() ? AddressRegistry.Mode.VILLAGE : AddressRegistry.Mode.ORGANIZATION;
    }

    public static boolean modeMatchesOwner(AddressRegistry.Mode mode, TradeEntityRef owner) {
        if (mode == null || owner == null) {
            return false;
        }
        return switch (mode) {
            case VILLAGE -> owner.isVillage();
            case ORGANIZATION -> owner.isOrganization();
        };
    }

    public BindingTarget withConnected(boolean connected) {
        return new BindingTarget(stationId, owner, mode, connected);
    }
}

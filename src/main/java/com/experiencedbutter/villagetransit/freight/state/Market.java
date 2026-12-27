package com.experiencedbutter.villagetransit.freight.state;

import com.experiencedbutter.villagetransit.freight.NameRegistry;

import java.text.Normalizer;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * A player-created market: a lightweight membership board and address namespace.
 *
 * <p>The market name is chosen at creation and can never change. This class
 * deliberately exposes no rename/setName API; changing the name requires
 * deleting the market and creating a new one, after which the old name stays
 * in the global 24h cooldown enforced by {@link NameRegistry}.</p>
 *
 * <p>{@link #name()} is the normalized display form ({@link Normalizer.Form#NFKC},
 * trimmed, whitespace collapsed) that is also stored in the {@link NameRegistry}
 * entry, and {@link #normalizedName()} is the comparison key returned by
 * {@link NameRegistry#normalize(String)}. Membership sets keep insertion order
 * and are exposed as unmodifiable views; mutate them through the
 * {@code join*}/{@code leave*} methods or, preferably, through
 * {@link FreightState} so reverse lookups stay in sync.</p>
 */
public final class Market {

    private final String id;
    private final String name;
    private final String normalizedName;
    private final String ownerPlayerId;
    private final long createdAtMillis;
    private final LinkedHashSet<String> memberOrganizationIds = new LinkedHashSet<>();
    private final LinkedHashSet<String> joinedVillageIds = new LinkedHashSet<>();
    private final Set<String> memberOrganizationIdsView;
    private final Set<String> joinedVillageIdsView;

    public Market(String id, String name, String ownerPlayerId, long createdAtMillis) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("market id must not be blank");
        }
        if (name == null) {
            throw new IllegalArgumentException("market name must not be null");
        }
        final String normalized;
        try {
            normalized = NameRegistry.normalize(name);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid market name: " + e.getMessage(), e);
        }
        if (ownerPlayerId == null || ownerPlayerId.isBlank()) {
            throw new IllegalArgumentException("ownerPlayerId must not be blank");
        }
        if (createdAtMillis < 0L) {
            throw new IllegalArgumentException("createdAtMillis must be >= 0");
        }
        this.id = id.trim();
        this.name = Normalizer.normalize(name, Normalizer.Form.NFKC).trim().replaceAll("\\s+", " ");
        this.normalizedName = normalized;
        this.ownerPlayerId = ownerPlayerId.trim();
        this.createdAtMillis = createdAtMillis;
        this.memberOrganizationIdsView = Collections.unmodifiableSet(memberOrganizationIds);
        this.joinedVillageIdsView = Collections.unmodifiableSet(joinedVillageIds);
    }

    /**
     * Restores a market from persisted data, re-validating the identity fields
     * and the membership collections. Null collections are treated as empty;
     * blank or duplicate ids are rejected.
     */
    public static Market restore(String id, String name, String ownerPlayerId, long createdAtMillis,
                                 Collection<String> memberOrganizationIds, Collection<String> joinedVillageIds) {
        Market market = new Market(id, name, ownerPlayerId, createdAtMillis);
        if (memberOrganizationIds != null) {
            for (String organizationId : memberOrganizationIds) {
                if (organizationId == null || organizationId.isBlank()) {
                    throw new IllegalArgumentException("memberOrganizationIds must not contain blank ids");
                }
                if (!market.memberOrganizationIds.add(organizationId.trim())) {
                    throw new IllegalArgumentException("duplicate member organization id: " + organizationId.trim());
                }
            }
        }
        if (joinedVillageIds != null) {
            for (String villageId : joinedVillageIds) {
                if (villageId == null || villageId.isBlank()) {
                    throw new IllegalArgumentException("joinedVillageIds must not contain blank ids");
                }
                if (!market.joinedVillageIds.add(villageId.trim())) {
                    throw new IllegalArgumentException("duplicate joined village id: " + villageId.trim());
                }
            }
        }
        return market;
    }

    public String id() {
        return id;
    }

    /** Display name (NFKC, trimmed, whitespace collapsed); immutable for the lifetime of the market. */
    public String name() {
        return name;
    }

    /** Normalized comparison key (see {@link NameRegistry#normalize(String)}). */
    public String normalizedName() {
        return normalizedName;
    }

    public String ownerPlayerId() {
        return ownerPlayerId;
    }

    public long createdAtMillis() {
        return createdAtMillis;
    }

    public Set<String> memberOrganizationIds() {
        return memberOrganizationIdsView;
    }

    public Set<String> joinedVillageIds() {
        return joinedVillageIdsView;
    }

    public boolean isOwner(String playerId) {
        return playerId != null && ownerPlayerId.equals(playerId.trim());
    }

    public boolean hasOrganization(String organizationId) {
        return organizationId != null && memberOrganizationIds.contains(organizationId.trim());
    }

    public boolean hasVillage(String villageId) {
        return villageId != null && joinedVillageIds.contains(villageId.trim());
    }

    /** Adds an organization as a member; returns false for blank or already-present ids. */
    public boolean joinOrganization(String organizationId) {
        if (organizationId == null || organizationId.isBlank()) {
            return false;
        }
        return memberOrganizationIds.add(organizationId.trim());
    }

    /** Removes an organization member; returns false when it was not a member. */
    public boolean leaveOrganization(String organizationId) {
        if (organizationId == null || organizationId.isBlank()) {
            return false;
        }
        return memberOrganizationIds.remove(organizationId.trim());
    }

    /** Lets a village join the market; returns false for blank or already-present ids. */
    public boolean joinVillage(String villageId) {
        if (villageId == null || villageId.isBlank()) {
            return false;
        }
        return joinedVillageIds.add(villageId.trim());
    }

    /** Removes a village from the market; returns false when it was not a member. */
    public boolean leaveVillage(String villageId) {
        if (villageId == null || villageId.isBlank()) {
            return false;
        }
        return joinedVillageIds.remove(villageId.trim());
    }
}

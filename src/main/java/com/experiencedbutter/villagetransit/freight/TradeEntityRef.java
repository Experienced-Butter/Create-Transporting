package com.experiencedbutter.villagetransit.freight;

import java.util.Objects;

/** A trading party: either a village (NPC) or a player trade organization. */
public record TradeEntityRef(Kind kind, String id) {

    public enum Kind {
        VILLAGE,
        ORGANIZATION
    }

    public TradeEntityRef {
        Objects.requireNonNull(kind, "kind");
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("trade entity id must not be blank");
        }
        id = id.trim();
    }

    public static TradeEntityRef village(String id) {
        return new TradeEntityRef(Kind.VILLAGE, id);
    }

    public static TradeEntityRef organization(String id) {
        return new TradeEntityRef(Kind.ORGANIZATION, id);
    }

    public boolean isVillage() {
        return kind == Kind.VILLAGE;
    }

    public boolean isOrganization() {
        return kind == Kind.ORGANIZATION;
    }
}

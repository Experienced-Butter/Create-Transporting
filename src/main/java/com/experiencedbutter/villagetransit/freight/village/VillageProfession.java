package com.experiencedbutter.villagetransit.freight.village;

import java.util.Locale;

/**
 * Village professions recognised by the order generator (v0.4-RULES 5.3).
 *
 * <p>Every constant carries a stable lowercase string id (also used for
 * persistence and for template lookups). {@link #fromId(String)} is lenient:
 * it trims, lower-cases, strips an optional {@code namespace:} prefix and maps
 * anything unknown (including modded professions without a template) to
 * {@link #NONE}, which is treated as a generic villager that only contributes
 * population and generic daily demand.</p>
 */
public enum VillageProfession {
    /** Unknown / unclassified (also the fallback of {@link #fromId(String)}). */
    NONE("none", false),
    /** Explicitly unemployed villager: labour pool, no produce. */
    UNEMPLOYED("unemployed", false),
    FARMER("farmer", true),
    FISHERMAN("fisherman", true),
    SHEPHERD("shepherd", true),
    BUTCHER("butcher", true),
    TOOLSMITH("toolsmith", true),
    WEAPONSMITH("weaponsmith", true),
    ARMORER("armorer", true),
    MASON("mason", true),
    FLETCHER("fletcher", true),
    CARTOGRAPHER("cartographer", true),
    LIBRARIAN("librarian", true),
    LEATHERWORKER("leatherworker", true),
    CLERIC("cleric", true),
    /** Nitwit: contributes population and generic demand only. */
    NITWIT("nitwit", false);

    private final String id;
    private final boolean employed;

    VillageProfession(String id, boolean employed) {
        this.id = id;
        this.employed = employed;
    }

    /** Stable lowercase id used in templates and persisted census data. */
    public String id() {
        return id;
    }

    /** True for professions that produce goods / run a trade template. */
    public boolean isEmployed() {
        return employed;
    }

    /** True for NONE / UNEMPLOYED / NITWIT: only population + generic demand. */
    public boolean isLaborPool() {
        return !employed;
    }

    /**
     * Parses a profession id. Never returns {@code null} and never throws:
     * unknown, blank or {@code null} input yields {@link #NONE}.
     */
    public static VillageProfession fromId(String raw) {
        if (raw == null) {
            return NONE;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        int colon = key.indexOf(':');
        if (colon >= 0) {
            key = key.substring(colon + 1);
        }
        if (key.isEmpty()) {
            return NONE;
        }
        for (VillageProfession profession : values()) {
            if (profession.id.equals(key)) {
                return profession;
            }
        }
        return NONE;
    }
}

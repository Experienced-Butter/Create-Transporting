package com.experiencedbutter.villagetransit.freight;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NameRegistryTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 1_000_000L;

    @Test
    void normalizationHandlesCaseSpacesAndFullWidth() {
        assertEquals("greenvale market", NameRegistry.normalize("  GreenVale   Market "));
        assertEquals("绿谷商会", NameRegistry.normalize("绿谷商会"));
        assertEquals("abc", NameRegistry.normalize("ＡＢＣ")); // full-width -> ASCII, lower-cased
        assertTrue(NameRegistry.normalize("  ＡＢＣ  ").equals(NameRegistry.normalize("abc")));
    }

    @Test
    void namesAreGloballyUniqueAcrossKinds() {
        NameRegistry registry = new NameRegistry();
        assertTrue(registry.reserve(NameRegistry.Kind.MARKET, "北境商会", "p1", T0, S).accepted());
        NameRegistry.Result same = registry.reserve(NameRegistry.Kind.ORGANIZATION, " 北境商会 ", "p2", T0, S);
        assertFalse(same.accepted());
        assertEquals("in_use", same.reason());
        assertTrue(registry.reserve(NameRegistry.Kind.ORGANIZATION, "金穗运输", "p2", T0, S).accepted());
        assertFalse(registry.reserve(NameRegistry.Kind.STATION, "金穗运输", "p3", T0, S).accepted());
        assertTrue(registry.reserve(NameRegistry.Kind.STATION, "north", "p3", T0, S).accepted());
    }

    @Test
    void releasedNameIsOnCooldownFor24Hours() {
        NameRegistry registry = new NameRegistry();
        registry.reserve(NameRegistry.Kind.MARKET, "北境商会", "p1", T0, S);
        NameRegistry.Result released = registry.release(NameRegistry.Kind.MARKET, "北境商会", "p1", T0 + 1000, S);
        assertTrue(released.accepted());
        long until = T0 + 1000 + S.nameCooldownMillis();
        assertEquals(until, released.availableAtMillis());

        NameRegistry.Result early = registry.reserve(NameRegistry.Kind.MARKET, "北境商会", "p9", until - 1, S);
        assertFalse(early.accepted());
        assertEquals("cooldown", early.reason());
        assertEquals(until, early.availableAtMillis());

        NameRegistry.Result after = registry.reserve(NameRegistry.Kind.ORGANIZATION, "北境商会", "p9", until, S);
        assertTrue(after.accepted());
    }

    @Test
    void marketNamesCanNeverBeRenamed() {
        NameRegistry registry = new NameRegistry();
        registry.reserve(NameRegistry.Kind.MARKET, "北境商会", "owner", T0, S);
        NameRegistry.Result result = registry.rename(NameRegistry.Kind.MARKET, "北境商会", "新商会", "owner", T0 + 5, S);
        assertFalse(result.accepted());
        assertEquals("market_name_immutable", result.reason());
        assertTrue(registry.find("北境商会").orElseThrow().active());
    }

    @Test
    void organizationRenamePutsOldNameOnCooldown() {
        NameRegistry registry = new NameRegistry();
        registry.reserve(NameRegistry.Kind.ORGANIZATION, "Old Org", "leader", T0, S);
        NameRegistry.Result result = registry.rename(NameRegistry.Kind.ORGANIZATION, "Old Org", "New Org", "leader", T0 + 10, S);
        assertTrue(result.accepted());
        assertEquals("new org", result.normalized());
        assertTrue(registry.find("New Org").orElseThrow().active());
        assertFalse(registry.isAvailable("Old Org", T0 + 10 + S.nameCooldownMillis() - 1));
        assertTrue(registry.isAvailable("Old Org", T0 + 10 + S.nameCooldownMillis()));

        NameRegistry.Result renameAgain = registry.rename(NameRegistry.Kind.ORGANIZATION, "New Org", "Old Org", "leader", T0 + 20, S);
        assertFalse(renameAgain.accepted());
        assertEquals("cooldown", renameAgain.reason());
    }

    @Test
    void nonOwnerCannotReleaseOrRename() {
        NameRegistry registry = new NameRegistry();
        registry.reserve(NameRegistry.Kind.STATION, "Green Station", "owner", T0, S);
        assertFalse(registry.release(NameRegistry.Kind.STATION, "Green Station", "stranger", T0 + 1, S).accepted());
        assertFalse(registry.rename(NameRegistry.Kind.STATION, "Green Station", "Other", "stranger", T0 + 1, S).accepted());
        assertTrue(registry.find("Green Station").orElseThrow().active());
    }

    @Test
    void namesWithSlashAreRejected() {
        NameRegistry registry = new NameRegistry();
        NameRegistry.Result result = registry.reserve(NameRegistry.Kind.MARKET, "a/b", "owner", T0, S);
        assertFalse(result.accepted());
        assertEquals("invalid_name", result.reason());
    }
}

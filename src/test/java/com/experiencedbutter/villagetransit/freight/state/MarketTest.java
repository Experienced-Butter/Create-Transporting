package com.experiencedbutter.villagetransit.freight.state;

import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.NameRegistry;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarketTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 1_000_000L;

    @Test
    void marketNormalizesNameAndHasNoRenameApi() {
        Market market = new Market("market-1", "  \uFF2E\uFF4F\uFF52\uFF54\uFF48   Market ", " owner-1 ", T0);
        assertEquals("market-1", market.id());
        assertEquals("North Market", market.name());
        assertEquals("north market", market.normalizedName());
        assertEquals("owner-1", market.ownerPlayerId());
        assertEquals(T0, market.createdAtMillis());
        assertTrue(market.isOwner(" owner-1 "));
        assertFalse(market.isOwner("owner-2"));
        assertFalse(market.isOwner(null));

        // The name is immutable and Market exposes no rename/setName method at all.
        for (Method method : Market.class.getMethods()) {
            String lower = method.getName().toLowerCase(Locale.ROOT);
            assertFalse(lower.contains("rename") || lower.equals("setname"),
                    "Market must not expose a rename API: " + method.getName());
        }
        // The name registry itself also refuses to rename a market entry.
        NameRegistry registry = new NameRegistry();
        assertTrue(registry.reserve(NameRegistry.Kind.MARKET, "North Market", "owner-1", T0, S).accepted());
        NameRegistry.Result rename = registry.rename(NameRegistry.Kind.MARKET, "North Market", "New Name",
                "owner-1", T0 + 1, S);
        assertFalse(rename.accepted());
        assertEquals("market_name_immutable", rename.reason());
        assertEquals("north market", market.normalizedName());
    }

    @Test
    void marketConstructorRejectsInvalidFields() {
        assertThrows(IllegalArgumentException.class, () -> new Market(" ", "North", "owner", T0));
        assertThrows(IllegalArgumentException.class, () -> new Market(null, "North", "owner", T0));
        assertThrows(IllegalArgumentException.class, () -> new Market("m", null, "owner", T0));
        assertThrows(IllegalArgumentException.class, () -> new Market("m", "   ", "owner", T0));
        assertThrows(IllegalArgumentException.class, () -> new Market("m", "a/b", "owner", T0));
        assertThrows(IllegalArgumentException.class, () -> new Market("m", "x".repeat(65), "owner", T0));
        assertThrows(IllegalArgumentException.class, () -> new Market("m", "North", " ", T0));
        assertThrows(IllegalArgumentException.class, () -> new Market("m", "North", null, T0));
        assertThrows(IllegalArgumentException.class, () -> new Market("m", "North", "owner", -1L));
    }

    @Test
    void marketMembershipJoinLeaveAndReadOnlyViews() {
        Market market = new Market("market-1", "North", "owner-1", T0);
        assertTrue(market.joinOrganization("org-1"));
        assertFalse(market.joinOrganization("org-1"));
        assertFalse(market.joinOrganization("  "));
        assertFalse(market.joinOrganization(null));
        assertTrue(market.joinOrganization(" org-2 "));
        assertTrue(market.joinVillage("village-a"));
        assertFalse(market.joinVillage("village-a"));
        assertFalse(market.joinVillage(""));
        assertFalse(market.joinVillage(null));
        assertTrue(market.joinVillage("village-b"));

        assertEquals(Set.of("org-1", "org-2"), market.memberOrganizationIds());
        assertEquals(List.of("org-1", "org-2"), new ArrayList<>(market.memberOrganizationIds()));
        assertEquals(List.of("village-a", "village-b"), new ArrayList<>(market.joinedVillageIds()));
        assertTrue(market.hasOrganization(" org-1 "));
        assertFalse(market.hasOrganization("org-3"));
        assertFalse(market.hasOrganization(null));
        assertTrue(market.hasVillage("village-b"));
        assertFalse(market.hasVillage("village-z"));

        assertThrows(UnsupportedOperationException.class, () -> market.memberOrganizationIds().add("org-3"));
        assertThrows(UnsupportedOperationException.class, () -> market.memberOrganizationIds().clear());
        assertThrows(UnsupportedOperationException.class, () -> market.joinedVillageIds().add("village-c"));

        assertTrue(market.leaveOrganization(" org-1 "));
        assertFalse(market.leaveOrganization("org-1"));
        assertFalse(market.leaveOrganization("org-404"));
        assertFalse(market.leaveOrganization(" "));
        assertFalse(market.leaveOrganization(null));
        assertEquals(Set.of("org-2"), market.memberOrganizationIds());
        assertTrue(market.leaveVillage("village-a"));
        assertFalse(market.leaveVillage("village-a"));
        assertFalse(market.leaveVillage(null));
        assertEquals(Set.of("village-b"), market.joinedVillageIds());
    }

    @Test
    void marketRestoreValidatesMembershipCollections() {
        Market restored = Market.restore(" m1 ", " north   market ", " owner ", T0,
                List.of("org-1", " org-2 "), List.of("village-a"));
        assertEquals("m1", restored.id());
        assertEquals("north market", restored.name());
        assertEquals("north market", restored.normalizedName());
        assertEquals("owner", restored.ownerPlayerId());
        assertEquals(T0, restored.createdAtMillis());
        assertEquals(List.of("org-1", "org-2"), new ArrayList<>(restored.memberOrganizationIds()));
        assertEquals(List.of("village-a"), new ArrayList<>(restored.joinedVillageIds()));

        Market noSets = Market.restore("m2", "South", "owner", T0, null, null);
        assertTrue(noSets.memberOrganizationIds().isEmpty());
        assertTrue(noSets.joinedVillageIds().isEmpty());

        assertThrows(IllegalArgumentException.class,
                () -> Market.restore("m", "n", "o", T0, List.of("org-1", "org-1"), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> Market.restore("m", "n", "o", T0, List.of(" "), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> Market.restore("m", "n", "o", T0, null, List.of("village-a", "village-a")));
        assertThrows(IllegalArgumentException.class,
                () -> Market.restore("m", "n", "o", T0, null, List.of("")));
        assertThrows(IllegalArgumentException.class,
                () -> Market.restore("m", "n", "o", -5L, null, null));
    }
}

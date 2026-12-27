package com.experiencedbutter.villagetransit.freight;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AddressRegistryTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 5_000_000L;
    private static final TradeEntityRef VILLAGE = TradeEntityRef.village("village-green");
    private static final TradeEntityRef ORG = TradeEntityRef.organization("org-gold");

    @Test
    void bindCreatesFullAddressWithImmutableMarketPrefix() {
        AddressRegistry registry = new AddressRegistry();
        var result = registry.bind("北境商会", " Green Station ", VILLAGE, AddressRegistry.Mode.VILLAGE, "station-1", T0, S);
        assertTrue(result.accepted());
        assertEquals("北境商会/green station", result.binding().fullAddress());
        assertEquals("北境商会", result.binding().market());
        assertEquals("green station", result.binding().suffix());
        assertEquals(AddressRegistry.State.ACTIVE, result.binding().state());
        assertTrue(registry.canReceive("北境商会/GREEN   STATION"));
    }

    @Test
    void modeMustMatchOwnerKind() {
        AddressRegistry registry = new AddressRegistry();
        assertFalse(registry.bind("M", "x", VILLAGE, AddressRegistry.Mode.ORGANIZATION, "s", T0, S).accepted());
        assertFalse(registry.bind("M", "x", ORG, AddressRegistry.Mode.VILLAGE, "s", T0, S).accepted());
    }

    @Test
    void suffixIsUniqueInsideMarketAcrossVillageAndOrganizationBoxes() {
        AddressRegistry registry = new AddressRegistry();
        assertTrue(registry.bind("North", "depot", VILLAGE, AddressRegistry.Mode.VILLAGE, "s1", T0, S).accepted());
        var clash = registry.bind("North", "DEPOT", ORG, AddressRegistry.Mode.ORGANIZATION, "s2", T0, S);
        assertFalse(clash.accepted());
        assertEquals("address_in_use", clash.reason());
        // Same suffix in another market is allowed because the full address differs.
        var otherMarket = registry.bind("South", "depot", ORG, AddressRegistry.Mode.ORGANIZATION, "s3", T0, S);
        assertTrue(otherMarket.accepted());
        assertEquals("south/depot", otherMarket.binding().fullAddress());
    }

    @Test
    void suspendKeepsReservationAndResumeRestoresActive() {
        AddressRegistry registry = new AddressRegistry();
        registry.bind("North", "depot", VILLAGE, AddressRegistry.Mode.VILLAGE, "s1", T0, S);
        assertTrue(registry.suspend("North/depot", T0 + 10).accepted());
        assertFalse(registry.canReceive("North/depot"));
        var blocked = registry.bind("North", "depot", ORG, AddressRegistry.Mode.ORGANIZATION, "s2", T0 + 20, S);
        assertFalse(blocked.accepted());
        assertTrue(registry.resume("North/depot", T0 + 30).accepted());
        assertTrue(registry.canReceive("North/depot"));
    }

    @Test
    void removedAddressIsQuarantinedFor24HoursThenReusable() {
        AddressRegistry registry = new AddressRegistry();
        registry.bind("North", "depot", VILLAGE, AddressRegistry.Mode.VILLAGE, "s1", T0, S);
        var removed = registry.remove("North/depot", T0 + 100, S);
        assertTrue(removed.accepted());
        assertEquals(AddressRegistry.State.QUARANTINE, removed.binding().state());
        long until = T0 + 100 + S.addressQuarantineMillis();
        assertEquals(until, removed.binding().quarantineUntilMillis());

        var early = registry.bind("North", "depot", ORG, AddressRegistry.Mode.ORGANIZATION, "s2", until - 1, S);
        assertFalse(early.accepted());
        assertEquals("address_quarantine", early.reason());

        var after = registry.bind("North", "depot", ORG, AddressRegistry.Mode.ORGANIZATION, "s2", until, S);
        assertTrue(after.accepted());
        assertEquals(AddressRegistry.State.ACTIVE, after.binding().state());
    }

    @Test
    void renameQuarantinesOldAddressAndBlocksCollisions() {
        AddressRegistry registry = new AddressRegistry();
        registry.bind("North", "old-name", VILLAGE, AddressRegistry.Mode.VILLAGE, "s1", T0, S);
        registry.bind("North", "taken", ORG, AddressRegistry.Mode.ORGANIZATION, "s2", T0, S);

        var collision = registry.rename("North/old-name", "taken", T0 + 10, S);
        assertFalse(collision.accepted());
        assertEquals("address_in_use", collision.reason());

        var renamed = registry.rename("North/old-name", "new-name", T0 + 20, S);
        assertTrue(renamed.accepted());
        assertEquals("north/new-name", renamed.binding().fullAddress());
        assertEquals(AddressRegistry.State.ACTIVE, renamed.binding().state());
        assertEquals(AddressRegistry.State.QUARANTINE, registry.find("North/old-name").orElseThrow().state());
        assertFalse(registry.bind("North", "old-name", ORG, AddressRegistry.Mode.ORGANIZATION, "s3",
                T0 + 20 + S.addressQuarantineMillis() - 1, S).accepted());
        assertTrue(registry.bind("North", "old-name", ORG, AddressRegistry.Mode.ORGANIZATION, "s3",
                T0 + 20 + S.addressQuarantineMillis(), S).accepted());
    }

    @Test
    void removedMarketQuarantinesAllItsAddresses() {
        AddressRegistry registry = new AddressRegistry();
        registry.bind("North", "a", VILLAGE, AddressRegistry.Mode.VILLAGE, "s1", T0, S);
        registry.bind("North", "b", ORG, AddressRegistry.Mode.ORGANIZATION, "s2", T0, S);
        registry.bind("South", "a", ORG, AddressRegistry.Mode.ORGANIZATION, "s3", T0, S);
        assertEquals(2, registry.removeMarket("North", T0 + 50, S));
        assertNotNull(registry.find("North/a").orElse(null));
        assertEquals(AddressRegistry.State.QUARANTINE, registry.find("North/a").orElseThrow().state());
        assertTrue(registry.canReceive("South/a"));
    }
}

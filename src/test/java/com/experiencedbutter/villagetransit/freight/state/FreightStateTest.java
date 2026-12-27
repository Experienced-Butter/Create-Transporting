package com.experiencedbutter.villagetransit.freight.state;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.CarrierRef;
import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.FreightPackage;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.NameRegistry;
import com.experiencedbutter.villagetransit.freight.OrderLine;
import com.experiencedbutter.villagetransit.freight.OrderStatus;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import com.experiencedbutter.villagetransit.freight.TradeOrganization;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FreightStateTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 1_000_000L;
    private static final TradeEntityRef VILLAGE_A = TradeEntityRef.village("village-a");
    private static final TradeEntityRef VILLAGE_B = TradeEntityRef.village("village-b");
    private static final TradeEntityRef ORG_1 = TradeEntityRef.organization("org-1");

    // ------------------------------------------------------------------ markets

    @Test
    void createMarketNormalizesNamesAndEnforcesUniqueness() {
        FreightState state = new FreightState();
        MarketResult first = state.createMarket("owner-1", "  North   Market ", T0, S);
        assertTrue(first.success());
        assertEquals("", first.reason());
        assertEquals(0L, first.availableAtMillis());
        assertEquals("market-1", first.marketId());
        Market north = first.market();
        assertNotNull(north);
        assertEquals("market-1", north.id());
        assertEquals("North Market", north.name());
        assertEquals("north market", north.normalizedName());
        assertEquals("owner-1", north.ownerPlayerId());
        assertEquals(T0, north.createdAtMillis());
        assertTrue(north.memberOrganizationIds().isEmpty());
        assertTrue(north.joinedVillageIds().isEmpty());

        NameRegistry.Entry entry = state.names().find("NORTH MARKET").orElseThrow();
        assertTrue(entry.active());
        assertEquals(NameRegistry.Kind.MARKET, entry.kind());
        assertEquals("owner-1", entry.ownerId());
        assertEquals("North Market", entry.displayName());

        MarketResult clash = state.createMarket("owner-2", "north market", T0 + 1, S);
        assertFalse(clash.success());
        assertEquals("name_in_use", clash.reason());
        assertNull(clash.market());
        assertEquals("", clash.marketId());
        assertEquals(Long.MAX_VALUE, clash.availableAtMillis());
        // Full-width/case variants normalize to the same key too.
        MarketResult fullWidth = state.createMarket("owner-2", "\uFF2E\uFF2F\uFF52\uFF54\uFF48 market", T0 + 2, S);
        assertFalse(fullWidth.success());
        assertEquals("name_in_use", fullWidth.reason());

        MarketResult south = state.createMarket("owner-2", "South Market", T0 + 3, S);
        assertTrue(south.success());
        assertEquals("market-2", south.marketId());
        assertEquals(2, state.markets().size());
        assertEquals(List.of("market-1", "market-2"), new ArrayList<>(state.markets().keySet()));
        assertSame(north, state.market("market-1").orElseThrow());
        assertSame(north, state.marketByName(" north   MARKET ").orElseThrow());
        assertSame(south.market(), state.marketByName("South Market").orElseThrow());
        assertTrue(state.marketByName("missing").isEmpty());
        assertTrue(state.marketByName(" ").isEmpty());
        assertTrue(state.marketByName(null).isEmpty());
        assertTrue(state.market("market-9").isEmpty());
        assertTrue(state.market(null).isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> state.markets().clear());
    }

    @Test
    void createMarketRejectsInvalidInputAndNamesHeldByOtherKinds() {
        FreightState state = new FreightState();
        assertEquals("invalid_name", state.createMarket("owner-1", "   ", T0, S).reason());
        assertEquals("invalid_name", state.createMarket("owner-1", "a/b", T0, S).reason());
        assertEquals("invalid_name", state.createMarket("owner-1", null, T0, S).reason());
        assertEquals("invalid_name", state.createMarket("owner-1", "x".repeat(65), T0, S).reason());
        assertEquals("invalid_request", state.createMarket(" ", "North", T0, S).reason());
        assertEquals("invalid_request", state.createMarket(null, "North", T0, S).reason());
        assertEquals("invalid_request", state.createMarket("owner-1", "North", -1L, S).reason());
        assertTrue(state.markets().isEmpty());
        assertTrue(state.names().snapshot().isEmpty());

        assertTrue(state.createOrganization("org-1", "Green Org", "leader", T0, S).success());
        MarketResult clash = state.createMarket("owner-1", "green org", T0 + 1, S);
        assertFalse(clash.success());
        assertEquals("name_in_use", clash.reason());
        assertTrue(state.markets().isEmpty());
        // The organization's active name entry was not disturbed.
        assertTrue(state.names().find("Green Org").orElseThrow().active());
    }

    @Test
    void deleteMarketIsOwnerOnlyAndNameCoolsDownBeforeRebuild() {
        FreightState state = new FreightState();
        Market market = state.createMarket("owner-1", "North Market", T0, S).market();
        assertNotNull(market);

        StateResult notOwner = state.deleteMarket(market.id(), "owner-2", T0 + 10, S);
        assertFalse(notOwner.success());
        assertEquals("not_owner", notOwner.reason());
        assertFalse(state.deleteMarket(market.id(), null, T0 + 10, S).success());
        assertTrue(state.market(market.id()).isPresent());
        assertTrue(state.names().find("North Market").orElseThrow().active());
        assertEquals("not_found", state.deleteMarket("market-99", "owner-1", T0 + 10, S).reason());
        assertEquals("not_found", state.deleteMarket(null, "owner-1", T0 + 10, S).reason());

        long deletedAt = T0 + 1_000L;
        StateResult deleted = state.deleteMarket(market.id(), " owner-1 ", deletedAt, S);
        assertTrue(deleted.success());
        assertEquals("", deleted.reason());
        assertTrue(state.market(market.id()).isEmpty());
        assertTrue(state.marketByName("North Market").isEmpty());
        NameRegistry.Entry cooling = state.names().find("North Market").orElseThrow();
        assertFalse(cooling.active());
        long until = deletedAt + S.nameCooldownMillis();
        assertEquals(until, cooling.cooldownUntilMillis());

        MarketResult early = state.createMarket("owner-9", "north market", until - 1, S);
        assertFalse(early.success());
        assertEquals("cooldown", early.reason());
        assertEquals(until, early.availableAtMillis());
        assertTrue(state.markets().isEmpty());

        MarketResult rebuilt = state.createMarket("owner-9", "  North   Market ", until, S);
        assertTrue(rebuilt.success());
        assertEquals("North Market", rebuilt.market().name());
        assertEquals("owner-9", rebuilt.market().ownerPlayerId());
        assertEquals(until, rebuilt.market().createdAtMillis());
        assertEquals("market-2", rebuilt.marketId());
        NameRegistry.Entry active = state.names().find("North Market").orElseThrow();
        assertTrue(active.active());
        assertEquals("owner-9", active.ownerId());
    }

    @Test
    void deletingMarketQuarantinesAddressesAndCleansMemberships() {
        FreightState state = new FreightState();
        Market north = state.createMarket("owner-1", "North Market", T0, S).market();
        state.createOrganization("org-1", "Green Org", "leader", T0, S);
        state.createOrganization("org-2", "Blue Org", "leader-2", T0, S);
        assertTrue(state.joinMarketAsOrganization(north.id(), "org-1"));
        assertTrue(state.joinMarketAsOrganization(north.id(), "org-2"));
        assertTrue(state.joinMarketAsVillage(north.id(), "village-a"));
        assertTrue(state.addresses().bind("North Market", "depot", VILLAGE_A, AddressRegistry.Mode.VILLAGE,
                "station-1", T0 + 1, S).accepted());
        assertTrue(state.addresses().bind("North Market", "guild", ORG_1, AddressRegistry.Mode.ORGANIZATION,
                "station-2", T0 + 2, S).accepted());
        assertTrue(state.addresses().suspend("north market/guild", T0 + 3).accepted());
        assertEquals(Set.of(north.id()), state.marketsOfOrganization("org-1"));
        assertEquals(Set.of(north.id()), state.marketsOfOrganization("org-2"));
        assertEquals(Set.of(north.id()), state.marketsOfVillage("village-a"));

        long deletedAt = T0 + 100L;
        assertTrue(state.deleteMarket(north.id(), "owner-1", deletedAt, S).success());
        assertTrue(state.market(north.id()).isEmpty());
        assertTrue(state.marketsOfOrganization("org-1").isEmpty());
        assertTrue(state.marketsOfOrganization("org-2").isEmpty());
        assertTrue(state.marketsOfVillage("village-a").isEmpty());
        // Organizations survive with their active names.
        assertTrue(state.organization("org-1").isPresent());
        assertTrue(state.organization("org-2").isPresent());
        assertTrue(state.names().find("Green Org").orElseThrow().active());
        assertTrue(state.names().find("Blue Org").orElseThrow().active());

        long quarantineUntil = deletedAt + S.addressQuarantineMillis();
        AddressRegistry.Binding depot = state.addresses().find("North Market/depot").orElseThrow();
        assertEquals(AddressRegistry.State.QUARANTINE, depot.state());
        assertEquals(quarantineUntil, depot.quarantineUntilMillis());
        AddressRegistry.Binding guild = state.addresses().find("North Market/guild").orElseThrow();
        assertEquals(AddressRegistry.State.QUARANTINE, guild.state());
        assertEquals(quarantineUntil, guild.quarantineUntilMillis());
        assertFalse(state.addresses().canReceive("North Market/depot"));

        long nameUntil = deletedAt + S.nameCooldownMillis();
        assertEquals(nameUntil, state.names().find("North Market").orElseThrow().cooldownUntilMillis());
        assertEquals(nameUntil, quarantineUntil);
        MarketResult earlyName = state.createMarket("owner-2", "North Market", nameUntil - 1, S);
        assertFalse(earlyName.success());
        assertEquals("cooldown", earlyName.reason());
        assertEquals(quarantineUntil, earlyName.availableAtMillis());
        assertFalse(state.addresses().bind("north market", "depot", VILLAGE_B, AddressRegistry.Mode.VILLAGE,
                "station-9", quarantineUntil - 1, S).accepted());

        // Once both windows elapsed the name can be recreated and the suffix rebound.
        MarketResult rebuilt = state.createMarket("owner-2", "North Market", nameUntil, S);
        assertTrue(rebuilt.success());
        assertEquals("market-2", rebuilt.marketId());
        assertTrue(state.marketsOfOrganization("org-1").isEmpty());
        AddressRegistry.Result rebound = state.addresses().bind("North Market", "depot", VILLAGE_B,
                AddressRegistry.Mode.VILLAGE, "station-9", quarantineUntil, S);
        assertTrue(rebound.accepted());
        assertEquals("north market/depot", rebound.binding().fullAddress());
        assertEquals(VILLAGE_B, rebound.binding().owner());
        assertEquals(AddressRegistry.State.ACTIVE, rebound.binding().state());
    }

    @Test
    void forceDeleteMarketSkipsOwnerCheckAndCleansUp() {
        FreightState state = new FreightState();
        Market market = state.createMarket("owner-1", "North", T0, S).market();
        state.createOrganization("org-1", "Green Org", "leader", T0, S);
        assertTrue(state.joinMarketAsOrganization(market.id(), "org-1"));
        assertTrue(state.addresses().bind("North", "depot", VILLAGE_A, AddressRegistry.Mode.VILLAGE,
                "station-1", T0 + 1, S).accepted());
        assertTrue(state.forceDeleteMarket(market.id(), T0 + 50, S).success());
        assertTrue(state.market(market.id()).isEmpty());
        assertTrue(state.marketsOfOrganization("org-1").isEmpty());
        assertFalse(state.names().find("North").orElseThrow().active());
        assertEquals(AddressRegistry.State.QUARANTINE,
                state.addresses().find("north/depot").orElseThrow().state());
        assertEquals("not_found", state.forceDeleteMarket(market.id(), T0 + 60, S).reason());
    }

    // ------------------------------------------------------------------ membership

    @Test
    void marketMembershipJoinLeaveAndReverseQueries() {
        FreightState state = new FreightState();
        Market north = state.createMarket("owner-1", "North Market", T0, S).market();
        Market south = state.createMarket("owner-1", "South Market", T0, S).market();
        assertNotNull(north);
        assertNotNull(south);
        state.createOrganization("org-1", "Green Org", "leader", T0, S);
        state.createOrganization("org-2", "Blue Org", "leader-2", T0, S);

        assertFalse(state.joinMarketAsOrganization("market-99", "org-1"));
        assertFalse(state.joinMarketAsOrganization(north.id(), "org-99"));
        assertFalse(state.joinMarketAsOrganization(null, "org-1"));
        assertFalse(state.joinMarketAsOrganization(north.id(), "  "));

        assertTrue(state.joinMarketAsOrganization(north.id(), "org-1"));
        assertFalse(state.joinMarketAsOrganization(north.id(), "org-1"));
        assertTrue(state.joinMarketAsOrganization(south.id(), "org-1"));
        assertTrue(state.joinMarketAsOrganization(south.id(), " org-2 "));
        assertEquals(List.of(north.id(), south.id()), new ArrayList<>(state.marketsOfOrganization("org-1")));
        assertEquals(Set.of(south.id()), state.marketsOfOrganization("org-2"));
        assertTrue(state.marketsOfOrganization("org-99").isEmpty());
        assertTrue(state.marketsOfOrganization(null).isEmpty());
        assertTrue(state.marketsOfOrganization(" ").isEmpty());
        assertEquals(Set.of("org-1"), north.memberOrganizationIds());
        assertEquals(Set.of("org-1", "org-2"), south.memberOrganizationIds());
        assertEquals(List.of("org-1"), new ArrayList<>(north.memberOrganizationIds()));

        assertTrue(state.leaveMarketAsOrganization(north.id(), "org-1"));
        assertFalse(state.leaveMarketAsOrganization(north.id(), "org-1"));
        assertFalse(state.leaveMarketAsOrganization(north.id(), "org-2"));
        assertFalse(state.leaveMarketAsOrganization("market-99", "org-1"));
        assertFalse(state.leaveMarketAsOrganization(north.id(), "org-99"));
        assertEquals(Set.of(south.id()), state.marketsOfOrganization("org-1"));
        assertFalse(north.memberOrganizationIds().contains("org-1"));

        assertFalse(state.joinMarketAsVillage("market-99", "village-a"));
        assertFalse(state.joinMarketAsVillage(north.id(), null));
        assertFalse(state.joinMarketAsVillage(north.id(), "  "));
        assertTrue(state.joinMarketAsVillage(north.id(), "village-a"));
        assertFalse(state.joinMarketAsVillage(north.id(), "village-a"));
        assertTrue(state.joinMarketAsVillage(south.id(), "village-a"));
        assertTrue(state.joinMarketAsVillage(south.id(), "village-b"));
        assertEquals(List.of(north.id(), south.id()), new ArrayList<>(state.marketsOfVillage("village-a")));
        assertEquals(Set.of(south.id()), state.marketsOfVillage("village-b"));
        assertTrue(state.marketsOfVillage("village-x").isEmpty());
        assertTrue(state.marketsOfVillage(null).isEmpty());
        assertTrue(state.leaveMarketAsVillage(north.id(), "village-a"));
        assertFalse(state.leaveMarketAsVillage(north.id(), "village-a"));
        assertFalse(state.leaveMarketAsVillage("market-99", "village-a"));
        assertFalse(state.leaveMarketAsVillage(north.id(), null));
        assertFalse(north.joinedVillageIds().contains("village-a"));
        assertEquals(Set.of(south.id()), state.marketsOfVillage("village-a"));

        assertThrows(UnsupportedOperationException.class, () -> state.marketsOfOrganization("org-1").add("market-1"));
        assertThrows(UnsupportedOperationException.class, () -> state.marketsOfVillage("village-a").add("market-1"));
    }

    // ------------------------------------------------------------------ organizations

    @Test
    void createOrganizationRegistersNameAndRejectsDuplicates() {
        FreightState state = new FreightState();
        OrganizationResult created = state.createOrganization(" org-1 ", "Green Org", "leader-1", T0, S);
        assertTrue(created.success());
        assertEquals("", created.reason());
        assertEquals(0L, created.availableAtMillis());
        assertEquals("org-1", created.organizationId());
        TradeOrganization org = created.organization();
        assertNotNull(org);
        assertEquals("org-1", org.id());
        assertEquals("Green Org", org.name());
        assertEquals("leader-1", org.leaderId());
        assertEquals(Set.of("leader-1"), org.members());
        assertEquals(Map.of("leader-1", 10_000), org.weightsBasisPoints());
        assertFalse(org.isDissolved());
        NameRegistry.Entry entry = state.names().find("green org").orElseThrow();
        assertTrue(entry.active());
        assertEquals(NameRegistry.Kind.ORGANIZATION, entry.kind());
        assertEquals("leader-1", entry.ownerId());
        assertSame(org, state.organization("org-1").orElseThrow());
        assertSame(org, state.organization(" org-1 ").orElseThrow());
        assertTrue(state.organization("org-404").isEmpty());
        assertTrue(state.organization(null).isEmpty());

        // Duplicate id is rejected before consuming a new name.
        OrganizationResult dupId = state.createOrganization("org-1", "Fresh Name", "leader-2", T0 + 1, S);
        assertFalse(dupId.success());
        assertEquals("duplicate_id", dupId.reason());
        assertNull(dupId.organization());
        assertTrue(state.names().find("Fresh Name").isEmpty());

        OrganizationResult dupName = state.createOrganization("org-2", "  \uFF27\uFF32\uFF25\uFF25\uFF2E   org ",
                "leader-2", T0 + 2, S);
        assertFalse(dupName.success());
        assertEquals("name_in_use", dupName.reason());
        assertEquals(Long.MAX_VALUE, dupName.availableAtMillis());
        assertTrue(state.organization("org-2").isEmpty());

        Market market = state.createMarket("owner-1", "North Market", T0 + 3, S).market();
        assertNotNull(market);
        OrganizationResult clash = state.createOrganization("org-3", "north market", "leader-3", T0 + 4, S);
        assertFalse(clash.success());
        assertEquals("name_in_use", clash.reason());

        assertEquals("invalid_id", state.createOrganization("  ", "X Org", "leader-1", T0 + 5, S).reason());
        assertEquals("invalid_request", state.createOrganization("org-9", "X Org", " ", T0 + 5, S).reason());
        assertEquals("invalid_name", state.createOrganization("org-9", "bad/name", "leader-1", T0 + 5, S).reason());
        assertEquals("invalid_request", state.createOrganization("org-9", "X Org", "leader-1", -1L, S).reason());
        assertTrue(state.organization("org-9").isEmpty());
    }

    @Test
    void dissolveOrganizationRequiresLeaderAndCoolsName() {
        FreightState state = new FreightState();
        TradeOrganization org = state.createOrganization("org-1", "Green Org", "leader-1", T0, S).organization();
        assertNotNull(org);
        assertTrue(org.addMember("helper-1"));
        assertTrue(org.setWeightsAs("leader-1", Map.of("leader-1", 6000, "helper-1", 4000)));
        Market north = state.createMarket("owner-1", "North Market", T0, S).market();
        Market south = state.createMarket("owner-2", "South Market", T0, S).market();
        assertNotNull(north);
        assertNotNull(south);
        assertTrue(state.joinMarketAsOrganization(north.id(), "org-1"));
        assertTrue(state.joinMarketAsOrganization(south.id(), "org-1"));
        FreightOrder order = FreightOrder.villageToVillage("order-1", VILLAGE_A, VILLAGE_B,
                List.of(OrderLine.of("minecraft:wheat", 10)), Set.of("north market/depot"), Set.of("north market"),
                100L, 20L, T0, S);
        assertTrue(state.putOrder(order));
        FreightPackage pkg = FreightPackage.inBox("pkg-1", "order-1", "north market/depot", true, Map.of(), T0);
        assertTrue(state.putPackage(pkg));

        assertEquals("not_found", state.dissolveOrganization("org-99", "leader-1", T0 + 10, S).reason());
        StateResult notLeader = state.dissolveOrganization("org-1", "helper-1", T0 + 10, S);
        assertFalse(notLeader.success());
        assertEquals("not_owner", notLeader.reason());
        assertFalse(state.dissolveOrganization("org-1", null, T0 + 10, S).success());
        assertTrue(state.organization("org-1").isPresent());
        assertTrue(state.names().find("Green Org").orElseThrow().active());
        assertEquals(Set.of(north.id(), south.id()), state.marketsOfOrganization("org-1"));

        long dissolvedAt = T0 + 500L;
        StateResult dissolved = state.dissolveOrganization("org-1", " leader-1 ", dissolvedAt, S);
        assertTrue(dissolved.success());
        assertEquals("", dissolved.reason());
        assertTrue(state.organization("org-1").isEmpty());
        assertTrue(state.organizations().isEmpty());
        assertTrue(state.marketsOfOrganization("org-1").isEmpty());
        assertFalse(state.market(north.id()).orElseThrow().memberOrganizationIds().contains("org-1"));
        assertFalse(state.market(south.id()).orElseThrow().memberOrganizationIds().contains("org-1"));

        NameRegistry.Entry cooling = state.names().find("Green Org").orElseThrow();
        assertFalse(cooling.active());
        long until = dissolvedAt + S.nameCooldownMillis();
        assertEquals(until, cooling.cooldownUntilMillis());
        OrganizationResult early = state.createOrganization("org-2", "Green Org", "leader-2", until - 1, S);
        assertFalse(early.success());
        assertEquals("cooldown", early.reason());
        assertEquals(until, early.availableAtMillis());

        // Orders and packages survive dissolution untouched.
        assertEquals(OrderStatus.LOCKED, state.order("order-1").orElseThrow().status());
        assertTrue(state.packageById("pkg-1").orElseThrow().isOpen());

        OrganizationResult recreated = state.createOrganization("org-2", "Green Org", "leader-2", until, S);
        assertTrue(recreated.success());
        assertEquals("org-2", recreated.organizationId());
        assertEquals("leader-2", recreated.organization().leaderId());
        assertTrue(state.names().find("Green Org").orElseThrow().active());
        assertEquals("leader-2", state.names().find("Green Org").orElseThrow().ownerId());
    }

    @Test
    void forceDissolveOrganizationSkipsLeaderCheck() {
        FreightState state = new FreightState();
        state.createOrganization("org-1", "Green Org", "leader-1", T0, S);
        Market market = state.createMarket("owner-1", "North Market", T0, S).market();
        assertTrue(state.joinMarketAsOrganization(market.id(), "org-1"));
        assertTrue(state.forceDissolveOrganization("org-1", T0 + 80, S).success());
        assertTrue(state.organization("org-1").isEmpty());
        assertTrue(state.marketsOfOrganization("org-1").isEmpty());
        assertFalse(state.names().find("Green Org").orElseThrow().active());
        assertEquals("not_found", state.forceDissolveOrganization("org-1", T0 + 90, S).reason());
    }

    @Test
    void putOrganizationValidatesReferencesAndIndexesMarkets() {
        FreightState state = new FreightState();
        TradeOrganization org = new TradeOrganization("org-1", "Green Org", "leader");
        assertTrue(state.putOrganization(org).success());
        assertSame(org, state.organization("org-1").orElseThrow());
        StateResult dupId = state.putOrganization(new TradeOrganization("org-1", "Other Org", "leader-2"));
        assertFalse(dupId.success());
        assertEquals("duplicate_id", dupId.reason());
        StateResult dupName = state.putOrganization(new TradeOrganization("org-2", "  green   ORG ", "leader-2"));
        assertFalse(dupName.success());
        assertEquals("name_in_use", dupName.reason());
        assertTrue(state.organization("org-2").isEmpty());

        Market north = state.createMarket("owner-1", "North Market", T0, S).market();
        assertNotNull(north);
        StateResult marketClash = state.putOrganization(new TradeOrganization("org-3", "north market", "leader-3"));
        assertFalse(marketClash.success());
        assertEquals("name_in_use", marketClash.reason());

        TradeOrganization dissolved = TradeOrganization.restore("org-4", "Closed Org", "leader-4",
                List.of("leader-4"), Map.of("leader-4", 10_000), TradeOrganization.AutoAcceptRules.disabled(), true);
        StateResult dissolvedResult = state.putOrganization(dissolved);
        assertFalse(dissolvedResult.success());
        assertEquals("organization_dissolved", dissolvedResult.reason());
        assertFalse(state.putOrganization(null).success());

        StateResult unknownOrg = state.putMarket(Market.restore("market-9", "Ghost Market", "owner", T0,
                List.of("org-1", "org-404"), List.of()));
        assertFalse(unknownOrg.success());
        assertEquals("unknown_organization", unknownOrg.reason());
        assertTrue(state.market("market-9").isEmpty());
        assertTrue(state.marketsOfOrganization("org-1").isEmpty());

        StateResult linked = state.putMarket(Market.restore("market-8", "Linked Market", "owner", T0,
                List.of("org-1"), List.of("village-a")));
        assertTrue(linked.success());
        assertEquals(Set.of("market-8"), state.marketsOfOrganization("org-1"));
        assertEquals(Set.of("market-8"), state.marketsOfVillage("village-a"));

        StateResult dupMarketId = state.putMarket(Market.restore("market-8", "Other Market", "owner", T0,
                List.of(), List.of()));
        assertFalse(dupMarketId.success());
        assertEquals("duplicate_id", dupMarketId.reason());
        StateResult dupMarketName = state.putMarket(Market.restore("market-7", "LINKED market", "owner", T0,
                List.of(), List.of()));
        assertFalse(dupMarketName.success());
        assertEquals("name_in_use", dupMarketName.reason());
        assertFalse(state.putMarket(null).success());

        // Generated ids continue after the highest imported numeric id.
        MarketResult next = state.createMarket("owner-1", "Fresh Market", T0 + 10, S);
        assertTrue(next.success());
        assertEquals("market-9", next.marketId());
    }

    // ------------------------------------------------------------------ orders & packages

    @Test
    void ordersAndPackagesPutGetRemoveDuplicateRejectionAndReadOnlyViews() {
        FreightState state = new FreightState();
        FreightOrder open = FreightOrder.villageDemand("order-open", VILLAGE_A,
                List.of(OrderLine.of("minecraft:bread", 20)), Set.of("north market/depot"), Set.of("north market"),
                400L, 50L, T0, S);
        FreightOrder locked = FreightOrder.villageToVillage("order-locked", VILLAGE_A, VILLAGE_B,
                List.of(OrderLine.of("minecraft:wheat", 10)), Set.of("north market/depot"), Set.of(), 100L, 20L,
                T0 + 1, S);
        assertTrue(state.putOrder(open));
        assertTrue(state.putOrder(locked));
        FreightOrder duplicate = FreightOrder.villageDemand("order-open", VILLAGE_B,
                List.of(OrderLine.of("minecraft:bread", 5)), Set.of("north market/depot"), Set.of(), 10L, 5L,
                T0 + 2, S);
        assertFalse(state.putOrder(duplicate));
        assertSame(open, state.order("order-open").orElseThrow());
        assertSame(open, state.order(" order-open ").orElseThrow());
        assertSame(locked, state.order("order-locked").orElseThrow());
        assertTrue(state.order("missing").isEmpty());
        assertTrue(state.order(" ").isEmpty());
        assertTrue(state.order(null).isEmpty());
        assertEquals(List.of("order-open", "order-locked"), new ArrayList<>(state.orders().keySet()));
        assertEquals(OrderStatus.OPEN, state.order("order-open").orElseThrow().status());
        assertEquals(OrderStatus.LOCKED, state.order("order-locked").orElseThrow().status());
        assertThrows(UnsupportedOperationException.class, () -> state.orders().clear());
        assertThrows(UnsupportedOperationException.class, () -> state.orders().put("x", open));
        assertThrows(NullPointerException.class, () -> state.putOrder(null));

        FreightPackage box = FreightPackage.inBox("pkg-box", "order-locked", "north market/depot", false,
                Map.of("minecraft:wheat", 10), T0 + 10);
        FreightPackage transit = FreightPackage.inBox("pkg-transit", "order-open", "north market/depot", false,
                Map.of("minecraft:bread", 20), T0 + 11);
        transit.takeFromOrigin(CarrierRef.manualPlayer("player-1"), T0 + 20, S);
        assertTrue(state.putPackage(box));
        assertTrue(state.putPackage(transit));
        assertFalse(state.putPackage(FreightPackage.inBox("pkg-box", "order-open", "north market/depot", false,
                Map.of("minecraft:bread", 1), T0 + 12)));
        assertSame(box, state.packageById("pkg-box").orElseThrow());
        assertSame(transit, state.packageById(" pkg-transit ").orElseThrow());
        assertTrue(state.packageById("missing").isEmpty());
        assertTrue(state.packageById(" ").isEmpty());
        assertTrue(state.packageById(null).isEmpty());
        assertEquals(List.of("pkg-box", "pkg-transit"), new ArrayList<>(state.packages().keySet()));
        assertEquals(FreightPackage.State.IN_BOX, state.packageById("pkg-box").orElseThrow().state());
        assertEquals(FreightPackage.State.IN_TRANSIT, state.packageById("pkg-transit").orElseThrow().state());
        assertThrows(UnsupportedOperationException.class, () -> state.packages().clear());
        assertThrows(UnsupportedOperationException.class, () -> state.packages().put("x", box));
        assertThrows(NullPointerException.class, () -> state.putPackage(null));

        // Removing an order keeps its packages (and their state) intact.
        assertTrue(state.removeOrder("order-locked"));
        assertFalse(state.removeOrder("order-locked"));
        assertFalse(state.removeOrder(" "));
        assertFalse(state.removeOrder(null));
        assertTrue(state.order("order-locked").isEmpty());
        assertSame(box, state.packageById("pkg-box").orElseThrow());
        assertEquals(FreightPackage.State.IN_BOX, state.packageById("pkg-box").orElseThrow().state());

        // Removing a package keeps its order (and its state) intact.
        assertTrue(state.removePackage("pkg-box"));
        assertFalse(state.removePackage("pkg-box"));
        assertFalse(state.removePackage(null));
        assertTrue(state.packageById("pkg-box").isEmpty());
        assertSame(open, state.order("order-open").orElseThrow());
        assertEquals(OrderStatus.OPEN, state.order("order-open").orElseThrow().status());
        assertEquals(List.of("order-open"), new ArrayList<>(state.orders().keySet()));
        assertEquals(List.of("pkg-transit"), new ArrayList<>(state.packages().keySet()));
    }
}

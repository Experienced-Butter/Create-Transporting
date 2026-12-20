package com.experiencedbutter.villagetransit.freight.state;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.CarrierRef;
import com.experiencedbutter.villagetransit.freight.DeliveryResult;
import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.FreightPackage;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.NameRegistry;
import com.experiencedbutter.villagetransit.freight.OrderLine;
import com.experiencedbutter.villagetransit.freight.OrderStatus;
import com.experiencedbutter.villagetransit.freight.TradeDirection;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import com.experiencedbutter.villagetransit.freight.TradeOrganization;
import com.experiencedbutter.villagetransit.freight.persist.FreightStateCodec;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FreightStatePersistenceTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 1_000_000L;
    private static final TradeEntityRef VILLAGE_A = TradeEntityRef.village("village-a");
    private static final TradeEntityRef VILLAGE_B = TradeEntityRef.village("village-b");
    private static final TradeEntityRef ORG_GREEN = TradeEntityRef.organization("org-green");
    private static final TradeEntityRef ORG_BLUE = TradeEntityRef.organization("org-blue");

    // ------------------------------------------------------------------ fixture

    private static FreightState richState() {
        FreightState state = new FreightState();
        Market north = state.createMarket("owner-1", "North Market", T0, S).market();
        Market south = state.createMarket("owner-2", "South Market", T0 + 1, S).market();
        assertNotNull(north);
        assertNotNull(south);

        TradeOrganization greenOrg = state.createOrganization("org-green", "Green Org", "leader-green", T0 + 10, S)
                .organization();
        assertNotNull(greenOrg);
        assertTrue(greenOrg.addMember("helper-green"));
        assertTrue(greenOrg.setWeightsAs("leader-green", Map.of("leader-green", 7000, "helper-green", 3000)));
        greenOrg.setAutoAcceptRules(new TradeOrganization.AutoAcceptRules(true, 10L, 500L,
                Set.of("north market"), Set.of("food")));
        assertTrue(state.createOrganization("org-blue", "Blue Org", "leader-blue", T0 + 11, S).success());

        assertTrue(state.joinMarketAsOrganization(north.id(), "org-green"));
        assertTrue(state.joinMarketAsOrganization(south.id(), "org-green"));
        assertTrue(state.joinMarketAsOrganization(south.id(), "org-blue"));
        assertTrue(state.joinMarketAsVillage(north.id(), "village-a"));
        assertTrue(state.joinMarketAsVillage(south.id(), "village-a"));
        assertTrue(state.joinMarketAsVillage(south.id(), "village-b"));

        // Addresses: ACTIVE, SUSPENDED and QUARANTINE in one state.
        assertTrue(state.addresses().bind("North Market", "depot", VILLAGE_A, AddressRegistry.Mode.VILLAGE,
                "station-1", T0 + 20, S).accepted());
        assertTrue(state.addresses().bind("North Market", "guild", ORG_GREEN, AddressRegistry.Mode.ORGANIZATION,
                "station-2", T0 + 21, S).accepted());
        assertTrue(state.addresses().bind("South Market", "stall", VILLAGE_B, AddressRegistry.Mode.VILLAGE,
                "station-3", T0 + 22, S).accepted());
        assertTrue(state.addresses().suspend("North Market/guild", T0 + 30).accepted());
        assertTrue(state.addresses().remove("South Market/stall", T0 + 40, S).accepted());

        // A released station name so the name registry carries a cooldown record too.
        assertTrue(state.names().reserve(NameRegistry.Kind.STATION, "Old Station", "owner-1", T0 + 50, S).accepted());
        assertTrue(state.names().release(NameRegistry.Kind.STATION, "Old Station", "owner-1", T0 + 60, S).accepted());

        // Orders: OPEN, LOCKED, PARTIAL (locked to an org) and LOCKED org -> org with a weight snapshot.
        FreightOrder open = FreightOrder.villageDemand("order-open", VILLAGE_A,
                List.of(OrderLine.of("minecraft:bread", 20)), Set.of("north market/depot"), Set.of("north market"),
                400L, 50L, T0 + 100, S);
        FreightOrder locked = FreightOrder.villageToVillage("order-locked", VILLAGE_A, VILLAGE_B,
                List.of(OrderLine.of("minecraft:wheat", 10)), Set.of("north market/depot"), Set.of(), 100L, 20L,
                T0 + 101, S);
        FreightOrder partial = FreightOrder.villageDemand("order-partial", VILLAGE_A,
                List.of(OrderLine.of("minecraft:iron_ingot", 10)), Set.of("north market/depot"),
                Set.of("north market"), 800L, 60L, T0 + 102, S);
        assertTrue(partial.lockOrganization("org-green", greenOrg.snapshotWeights()));
        DeliveryResult delivered = partial.applyDelivery("pkg-partial", Map.of("minecraft:iron_ingot", 4), T0 + 110);
        assertTrue(delivered.accepted());
        assertEquals(OrderStatus.PARTIAL, partial.status());
        FreightOrder orgToOrg = FreightOrder.organizationPurchaseFromOrganization("order-org", ORG_BLUE, ORG_GREEN,
                List.of(OrderLine.of("minecraft:torch", 16)), Set.of("south market/guild"), Set.of("south market"),
                320L, 40L, T0 + 103, greenOrg.snapshotWeights(), S);
        assertTrue(state.putOrder(open));
        assertTrue(state.putOrder(locked));
        assertTrue(state.putOrder(partial));
        assertTrue(state.putOrder(orgToOrg));

        // Packages: real IN_BOX, real IN_TRANSIT (train carrier) and virtual IN_TRANSIT (manual carrier).
        FreightPackage pkgBox = FreightPackage.inBox("pkg-box", "order-locked", "north market/depot", false,
                Map.of("minecraft:wheat", 10), T0 + 200);
        FreightPackage pkgTransit = FreightPackage.inBox("pkg-transit", "order-open", "north market/depot", false,
                Map.of("minecraft:bread", 20), T0 + 201);
        pkgTransit.takeFromOrigin(CarrierRef.train("train-owner"), T0 + 210, S);
        FreightPackage pkgVirtual = FreightPackage.inBox("pkg-virtual", "order-locked", "north market/depot", true,
                Map.of(), T0 + 202);
        pkgVirtual.takeFromOrigin(CarrierRef.manualPlayer("carrier-player"), T0 + 211, S);
        assertTrue(state.putPackage(pkgBox));
        assertTrue(state.putPackage(pkgTransit));
        assertTrue(state.putPackage(pkgVirtual));
        return state;
    }

    // ------------------------------------------------------------------ round trip

    @Test
    void fullStateJsonRoundTripPreservesEverything() {
        FreightState original = richState();
        String json = FreightStatePersistence.toJson(original);
        assertTrue(json.contains("\"schemaVersion\":1"));
        assertTrue(json.contains("\"names\":{"));
        assertTrue(json.contains("\"addresses\":{"));
        assertTrue(json.contains("\"markets\":["));
        assertTrue(json.contains("\"organizations\":["));
        assertTrue(json.contains("\"orders\":["));
        assertTrue(json.contains("\"packages\":["));

        FreightState restored = FreightStatePersistence.fromJson(json, S);
        assertNotNull(restored);

        // Registries: content, entry order and cooldown timestamps are preserved.
        assertEquals(original.names().snapshot(), restored.names().snapshot());
        assertEquals(new ArrayList<>(original.names().snapshot().keySet()),
                new ArrayList<>(restored.names().snapshot().keySet()));
        assertEquals(original.addresses().snapshot(), restored.addresses().snapshot());
        NameRegistry.Entry cooling = restored.names().find("Old Station").orElseThrow();
        assertFalse(cooling.active());
        assertEquals(T0 + 60 + S.nameCooldownMillis(), cooling.cooldownUntilMillis());

        // Markets: order, fields, membership and reverse lookups rebuilt from the markets.
        assertEquals(List.of("market-1", "market-2"), new ArrayList<>(restored.markets().keySet()));
        Market north = restored.market("market-1").orElseThrow();
        Market south = restored.marketByName("  south   MARKET ").orElseThrow();
        assertEquals("market-2", south.id());
        assertEquals("North Market", north.name());
        assertEquals("north market", north.normalizedName());
        assertEquals("owner-1", north.ownerPlayerId());
        assertEquals(T0, north.createdAtMillis());
        assertEquals("South Market", south.name());
        assertEquals("owner-2", south.ownerPlayerId());
        assertEquals(T0 + 1, south.createdAtMillis());
        assertEquals(List.of("org-green"), new ArrayList<>(north.memberOrganizationIds()));
        assertEquals(List.of("village-a"), new ArrayList<>(north.joinedVillageIds()));
        assertEquals(List.of("org-green", "org-blue"), new ArrayList<>(south.memberOrganizationIds()));
        assertEquals(List.of("village-a", "village-b"), new ArrayList<>(south.joinedVillageIds()));
        assertEquals(List.of("market-1", "market-2"), new ArrayList<>(restored.marketsOfOrganization("org-green")));
        assertEquals(List.of("market-2"), new ArrayList<>(restored.marketsOfOrganization("org-blue")));
        assertEquals(List.of("market-1", "market-2"), new ArrayList<>(restored.marketsOfVillage("village-a")));
        assertEquals(List.of("market-2"), new ArrayList<>(restored.marketsOfVillage("village-b")));

        // Organizations: members, weights, auto-accept rules and behaviour.
        assertEquals(List.of("org-green", "org-blue"), new ArrayList<>(restored.organizations().keySet()));
        TradeOrganization green = restored.organization("org-green").orElseThrow();
        assertEquals("Green Org", green.name());
        assertEquals("leader-green", green.leaderId());
        assertEquals(List.of("leader-green", "helper-green"), new ArrayList<>(green.members()));
        assertEquals(Map.of("leader-green", 7000, "helper-green", 3000), green.weightsBasisPoints());
        assertFalse(green.isDissolved());
        TradeOrganization.AutoAcceptRules rules = green.autoAcceptRules();
        assertTrue(rules.enabled());
        assertEquals(10L, rules.minUnitPrice());
        assertEquals(500L, rules.minTotalReward());
        assertEquals(List.of("north market"), new ArrayList<>(rules.allowedMarkets()));
        assertEquals(List.of("food"), new ArrayList<>(rules.allowedCategories()));
        assertTrue(green.shouldAutoAccept(12L, 600L, "north market", "food"));
        assertFalse(green.shouldAutoAccept(9L, 600L, "north market", "food"));
        assertFalse(green.shouldAutoAccept(12L, 600L, "south market", "food"));
        assertFalse(green.shouldAutoAccept(12L, 600L, "north market", "tools"));
        TradeOrganization blue = restored.organization("org-blue").orElseThrow();
        assertEquals("Blue Org", blue.name());
        assertEquals("leader-blue", blue.leaderId());
        assertEquals(List.of("leader-blue"), new ArrayList<>(blue.members()));
        assertEquals(Map.of("leader-blue", 10_000), blue.weightsBasisPoints());
        assertFalse(blue.autoAcceptRules().enabled());

        // Orders: ids/order, statuses, progress, weights snapshot and amounts.
        assertEquals(List.of("order-open", "order-locked", "order-partial", "order-org"),
                new ArrayList<>(restored.orders().keySet()));
        FreightOrder open = restored.order("order-open").orElseThrow();
        assertEquals(OrderStatus.OPEN, open.status());
        assertTrue(open.seller().isEmpty());
        assertEquals(VILLAGE_A, open.buyer());
        assertEquals(Set.of("north market/depot"), open.deliveryAddresses());
        assertEquals(Set.of("north market"), open.tenderMarkets());
        assertEquals(20, open.lines().get(0).required());
        assertEquals(0, open.lines().get(0).delivered());
        assertEquals(400L, open.goodsTotal());
        assertEquals(50L, open.freightFee());
        assertEquals(T0 + 100, open.createdAtMillis());
        assertTrue(open.weightSnapshotBasisPoints().isEmpty());
        FreightOrder locked = restored.order("order-locked").orElseThrow();
        assertEquals(OrderStatus.LOCKED, locked.status());
        assertEquals(VILLAGE_A, locked.buyer());
        assertEquals(VILLAGE_B, locked.seller().orElseThrow());
        assertEquals(TradeDirection.VILLAGE_TO_VILLAGE, locked.direction().orElseThrow());
        FreightOrder partial = restored.order("order-partial").orElseThrow();
        assertEquals(OrderStatus.PARTIAL, partial.status());
        assertEquals("org-green", partial.lockedOrganizationId().orElseThrow());
        assertEquals(4, partial.lines().get(0).delivered());
        assertEquals(6, partial.remainingByItem().get("minecraft:iron_ingot"));
        assertEquals(0.4d, partial.progress(), 1e-9);
        assertEquals(Map.of("leader-green", 7000, "helper-green", 3000), partial.weightSnapshotBasisPoints());
        FreightOrder orgToOrg = restored.order("order-org").orElseThrow();
        assertEquals(OrderStatus.LOCKED, orgToOrg.status());
        assertEquals(ORG_BLUE, orgToOrg.buyer());
        assertEquals(ORG_GREEN, orgToOrg.seller().orElseThrow());
        assertEquals("org-green", orgToOrg.lockedOrganizationId().orElseThrow());
        assertEquals(Map.of("leader-green", 7000, "helper-green", 3000), orgToOrg.weightSnapshotBasisPoints());
        assertEquals(16, orgToOrg.lines().get(0).required());

        // Packages: ids/order, states, contents, carrier snapshots and timers.
        assertEquals(List.of("pkg-box", "pkg-transit", "pkg-virtual"),
                new ArrayList<>(restored.packages().keySet()));
        FreightPackage box = restored.packageById("pkg-box").orElseThrow();
        assertEquals(FreightPackage.State.IN_BOX, box.state());
        assertEquals("order-locked", box.orderId());
        assertEquals("north market/depot", box.targetAddress());
        assertFalse(box.virtual());
        assertEquals(Map.of("minecraft:wheat", 10), box.contents());
        assertTrue(box.firstCarrier().isEmpty());
        assertEquals(0L, box.expiresAtMillis());
        assertEquals(T0 + 200, box.createdAtMillis());
        FreightPackage transit = restored.packageById("pkg-transit").orElseThrow();
        assertEquals(FreightPackage.State.IN_TRANSIT, transit.state());
        assertEquals(Optional.of(T0 + 210L), transit.inTransitAtMillis());
        assertEquals(T0 + 210L + S.packageTimeoutMillis(), transit.expiresAtMillis());
        assertEquals(CarrierRef.train("train-owner"), transit.firstCarrier().orElseThrow());
        assertTrue(transit.isOpen());
        assertEquals(Map.of("minecraft:bread", 20), transit.contents());
        FreightPackage virtual = restored.packageById("pkg-virtual").orElseThrow();
        assertTrue(virtual.virtual());
        assertEquals(Map.of(), virtual.contents());
        assertEquals(FreightPackage.State.IN_TRANSIT, virtual.state());
        assertEquals(CarrierRef.manualPlayer("carrier-player"), virtual.firstCarrier().orElseThrow());
        assertEquals(Optional.of(T0 + 211L), virtual.inTransitAtMillis());

        // Addresses: states, owners, stations and quarantine deadline.
        AddressRegistry.Binding depot = restored.addresses().find("north market/depot").orElseThrow();
        assertEquals(AddressRegistry.State.ACTIVE, depot.state());
        assertEquals(AddressRegistry.Mode.VILLAGE, depot.mode());
        assertEquals(VILLAGE_A, depot.owner());
        assertEquals("station-1", depot.stationId());
        assertTrue(restored.addresses().canReceive("north market/depot"));
        AddressRegistry.Binding guild = restored.addresses().find("north market/guild").orElseThrow();
        assertEquals(AddressRegistry.State.SUSPENDED, guild.state());
        assertEquals(AddressRegistry.Mode.ORGANIZATION, guild.mode());
        assertEquals(ORG_GREEN, guild.owner());
        assertFalse(restored.addresses().canReceive("north market/guild"));
        AddressRegistry.Binding stall = restored.addresses().find("south market/stall").orElseThrow();
        assertEquals(AddressRegistry.State.QUARANTINE, stall.state());
        assertEquals(VILLAGE_B, stall.owner());
        assertEquals(T0 + 40 + S.addressQuarantineMillis(), stall.quarantineUntilMillis());
        assertFalse(restored.addresses().canReceive("south market/stall"));

        // Re-serializing the restored state is byte-for-byte stable.
        assertEquals(json, FreightStatePersistence.toJson(restored));
    }

    @Test
    void restoredStateRemainsLiveForFurtherOperations() {
        FreightState restored = FreightStatePersistence.fromJson(FreightStatePersistence.toJson(richState()), S);

        // Suspended address resumes after restore.
        assertTrue(restored.addresses().resume("north market/guild", T0 + 300).accepted());
        assertTrue(restored.addresses().canReceive("north market/guild"));

        // Restored leader can still change weights; a non-leader cannot.
        TradeOrganization green = restored.organization("org-green").orElseThrow();
        assertTrue(green.setWeightsAs("leader-green", Map.of("leader-green", 5000, "helper-green", 5000)));
        assertFalse(green.setWeightsAs("helper-green", Map.of("leader-green", 5000, "helper-green", 5000)));
        assertEquals(Map.of("leader-green", 5000, "helper-green", 5000), green.snapshotWeights());

        // Membership changes go through the restored aggregate and reverse lookups follow.
        assertFalse(restored.joinMarketAsOrganization("market-1", "org-green"));
        assertTrue(restored.joinMarketAsOrganization("market-1", "org-blue"));
        assertEquals(List.of("market-1", "market-2"), new ArrayList<>(restored.marketsOfOrganization("org-blue")));

        // Deleting a restored market cools its name, quarantines addresses and cleans membership.
        long deletedAt = T0 + 500L;
        assertTrue(restored.deleteMarket("market-1", "owner-1", deletedAt, S).success());
        assertTrue(restored.marketByName("North Market").isEmpty());
        assertEquals(Set.of("market-2"), restored.marketsOfOrganization("org-green"));
        assertEquals(Set.of("market-2"), restored.marketsOfOrganization("org-blue"));
        assertEquals(AddressRegistry.State.QUARANTINE,
                restored.addresses().find("north market/depot").orElseThrow().state());
        assertFalse(restored.addresses().canReceive("north market/depot"));
        long until = deletedAt + S.nameCooldownMillis();
        assertEquals(until, restored.names().find("North Market").orElseThrow().cooldownUntilMillis());
        assertEquals("cooldown", restored.createMarket("owner-2", "North Market", until - 1, S).reason());
        MarketResult rebuilt = restored.createMarket("owner-2", "North Market", until, S);
        assertTrue(rebuilt.success());

        // Dissolving a restored organization works with the restored leader id.
        assertTrue(restored.dissolveOrganization("org-blue", "leader-blue", T0 + 600, S).success());
        assertTrue(restored.organization("org-blue").isEmpty());
        assertTrue(restored.marketsOfOrganization("org-blue").isEmpty());
        assertFalse(restored.names().find("Blue Org").orElseThrow().active());
        assertEquals(List.of("order-open", "order-locked", "order-partial", "order-org"),
                new ArrayList<>(restored.orders().keySet()));
        assertEquals(List.of("pkg-box", "pkg-transit", "pkg-virtual"),
                new ArrayList<>(restored.packages().keySet()));
    }

    // ------------------------------------------------------------------ schema / structure

    @Test
    void rejectsUnsupportedSchemaVersionsAndMalformedJson() {
        String minimal = FreightStatePersistence.toJson(new FreightState());
        assertTrue(minimal.contains("\"schemaVersion\":1"));

        IllegalArgumentException wrongVersion = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(
                        minimal.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":2"), S));
        assertTrue(wrongVersion.getMessage().contains("schemaVersion"));
        assertTrue(wrongVersion.getMessage().contains("2"));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                minimal.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":0"), S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                minimal.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":-1"), S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                minimal.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":\"1\""), S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                minimal.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":1.5"), S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                minimal.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":true"), S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                minimal.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":null"), S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                minimal.replaceFirst("\\{\"schemaVersion\":1,", "{"), S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"names\":{\"schemaVersion\":1},\"addresses\":{\"schemaVersion\":1}}", S));

        for (String bad : List.of("", "   ", "not json", "{", "[]", "null", "\"text\"", "123", "{}")) {
            assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(bad, S),
                    "should reject: " + bad);
        }
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(null, S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.toJson(null));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(minimal, null));
    }

    @Test
    void acceptsMinimalDocumentsAndMissingOptionalCollections() {
        FreightState empty = FreightStatePersistence.fromJson("{\"schemaVersion\":1}", S);
        assertTrue(empty.names().snapshot().isEmpty());
        assertTrue(empty.addresses().snapshot().isEmpty());
        assertTrue(empty.markets().isEmpty());
        assertTrue(empty.organizations().isEmpty());
        assertTrue(empty.orders().isEmpty());
        assertTrue(empty.packages().isEmpty());

        FreightState nulls = FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"names\":null,\"addresses\":null,\"markets\":null,"
                        + "\"organizations\":null,\"orders\":null,\"packages\":null}", S);
        assertTrue(nulls.markets().isEmpty());
        assertTrue(nulls.names().snapshot().isEmpty());
        assertTrue(nulls.addresses().snapshot().isEmpty());

        FreightState withEmptyLists = FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"markets\":[],\"organizations\":[],\"orders\":[],\"packages\":[]}", S);
        assertTrue(withEmptyLists.markets().isEmpty());
        assertTrue(withEmptyLists.orders().isEmpty());

        // Market with omitted optional membership arrays becomes empty sets; the
        // name registry entry is optional (imported markets need not reserve names).
        FreightState minimalMarket = FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"markets\":[{\"id\":\"market-1\",\"name\":\"North Market\","
                        + "\"ownerPlayerId\":\"owner-1\",\"createdAtMillis\":100}]}", S);
        Market market = minimalMarket.market("market-1").orElseThrow();
        assertEquals("North Market", market.name());
        assertEquals("north market", market.normalizedName());
        assertEquals("owner-1", market.ownerPlayerId());
        assertEquals(100L, market.createdAtMillis());
        assertTrue(market.memberOrganizationIds().isEmpty());
        assertTrue(market.joinedVillageIds().isEmpty());
        assertTrue(minimalMarket.names().snapshot().isEmpty());
        // Generated ids continue after the restored market id.
        MarketResult next = minimalMarket.createMarket("owner-2", "South Market", 200, S);
        assertTrue(next.success());
        assertEquals("market-2", next.marketId());
    }

    // ------------------------------------------------------------------ dirty data

    @Test
    void rejectsDuplicateAndDirtyMarketsOnRestore() {
        String dupId = "{\"schemaVersion\":1,\"markets\":["
                + marketJson("market-1", "North Market", "owner-1", T0, "[]", "[]") + ","
                + marketJson("market-1", "South Market", "owner-2", T0, "[]", "[]") + "]}";
        IllegalArgumentException dupIdError = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(dupId, S));
        assertTrue(dupIdError.getMessage().contains("duplicate_id"));
        assertTrue(dupIdError.getMessage().contains("market-1"));

        String dupName = "{\"schemaVersion\":1,\"markets\":["
                + marketJson("market-1", "North Market", "owner-1", T0, "[]", "[]") + ","
                + marketJson("market-2", " north   market ", "owner-2", T0, "[]", "[]") + "]}";
        IllegalArgumentException dupNameError = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(dupName, S));
        assertTrue(dupNameError.getMessage().contains("name_in_use"));

        String unknownOrg = "{\"schemaVersion\":1,\"markets\":["
                + marketJson("market-1", "North Market", "owner-1", T0, "[\"org-missing\"]", "[]") + "]}";
        IllegalArgumentException unknownOrgError = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(unknownOrg, S));
        assertTrue(unknownOrgError.getMessage().contains("unknown_organization"));

        // Invalid market fields.
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"markets\":[" + marketJson("", "North Market", "owner", T0, "[]", "[]") + "]}", S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"markets\":[" + marketJson("market-1", "bad/name", "owner", T0, "[]", "[]") + "]}", S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"markets\":[" + marketJson("market-1", "North Market", " ", T0, "[]", "[]") + "]}", S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"markets\":[" + marketJson("market-1", "North Market", "owner", -1L, "[]", "[]") + "]}", S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"markets\":[{\"id\":\"market-1\",\"name\":\"North Market\","
                        + "\"createdAtMillis\":1}]}", S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"markets\":[{\"id\":\"market-1\",\"name\":\"North Market\","
                        + "\"ownerPlayerId\":\"owner\"}]}", S));
        IllegalArgumentException badType = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(
                        "{\"schemaVersion\":1,\"markets\":[{\"id\":\"market-1\",\"name\":\"North Market\","
                                + "\"ownerPlayerId\":\"owner\",\"createdAtMillis\":\"abc\"}]}", S));
        assertTrue(badType.getMessage().contains("createdAtMillis"));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"markets\":[\"oops\"]}", S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"markets\":[null]}", S));

        String org = simpleOrgJson("org-1", "Green Org", "leader-1");
        // Duplicate membership ids and blank village ids are dirty data.
        IllegalArgumentException dupMember = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson("{\"schemaVersion\":1,\"organizations\":[" + org
                        + "],\"markets\":[" + marketJson("market-1", "North Market", "owner-1", T0,
                        "[\"org-1\",\"org-1\"]", "[]") + "]}", S));
        assertTrue(dupMember.getMessage().contains("duplicate entry"));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"markets\":["
                        + marketJson("market-1", "North Market", "owner-1", T0, "[]", "[\" \"]") + "]}", S));
    }

    @Test
    void rejectsDuplicateAndDirtyOrganizationsOrdersAndPackagesOnRestore() {
        // Duplicate organization id.
        String dupOrgId = "{\"schemaVersion\":1,\"organizations\":["
                + simpleOrgJson("org-1", "Green Org", "leader-1") + ","
                + simpleOrgJson("org-1", "Other Org", "leader-2") + "]}";
        IllegalArgumentException dupOrgIdError = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(dupOrgId, S));
        assertTrue(dupOrgIdError.getMessage().contains("organizations[1]"));
        assertTrue(dupOrgIdError.getMessage().contains("duplicate_id"));

        // Duplicate organization name (same normalized name, different id).
        String dupOrgName = "{\"schemaVersion\":1,\"organizations\":["
                + simpleOrgJson("org-1", "Green Org", "leader-1") + ","
                + simpleOrgJson("org-2", "  green   ORG ", "leader-2") + "]}";
        IllegalArgumentException dupOrgNameError = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(dupOrgName, S));
        assertTrue(dupOrgNameError.getMessage().contains("name_in_use"));

        // Organization name colliding with a market name.
        String orgMarketClash = "{\"schemaVersion\":1,\"organizations\":["
                + simpleOrgJson("org-1", "North Market", "leader-1") + "],\"markets\":["
                + marketJson("market-1", "north market", "owner-1", T0, "[]", "[]") + "]}";
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(orgMarketClash, S));

        // Dissolved organizations must not live in the aggregate.
        String dissolved = "{\"schemaVersion\":1,\"organizations\":["
                + "{\"schemaVersion\":1,\"id\":\"org-1\",\"name\":\"Green Org\",\"leaderId\":\"leader-1\","
                + "\"members\":[\"leader-1\"],\"weightsBasisPoints\":{\"leader-1\":10000},\"dissolved\":true}]}";
        IllegalArgumentException dissolvedError = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(dissolved, S));
        assertTrue(dissolvedError.getMessage().contains("organization_dissolved"));

        // Embedded codec validation still applies (weights must sum to 10000).
        String badWeights = "{\"schemaVersion\":1,\"organizations\":["
                + "{\"schemaVersion\":1,\"id\":\"org-1\",\"name\":\"Green Org\",\"leaderId\":\"leader-1\","
                + "\"members\":[\"leader-1\"],\"weightsBasisPoints\":{\"leader-1\":9000}}]}";
        IllegalArgumentException badWeightsError = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(badWeights, S));
        assertTrue(badWeightsError.getMessage().contains("organizations[0]"));
        assertTrue(badWeightsError.getMessage().contains("weights"));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"organizations\":[\"oops\"]}", S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"organizations\":[{\"schemaVersion\":2}]}", S));

        // Duplicate order id.
        FreightOrder order = FreightOrder.villageDemand("order-1", VILLAGE_A,
                List.of(OrderLine.of("minecraft:bread", 5)), Set.of("north market/depot"), Set.of(), 50L, 5L, T0, S);
        String orderJson = FreightStateCodec.toJson(order);
        IllegalArgumentException dupOrderError = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(
                        "{\"schemaVersion\":1,\"orders\":[" + orderJson + "," + orderJson + "]}", S));
        assertTrue(dupOrderError.getMessage().contains("duplicate order id: order-1"));

        // Invalid order body (bad enum) is rejected with position context.
        String badOrder = orderJson.replace("\"status\":\"OPEN\"", "\"status\":\"BOGUS\"");
        IllegalArgumentException badOrderError = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(
                        "{\"schemaVersion\":1,\"orders\":[" + badOrder + "]}", S));
        assertTrue(badOrderError.getMessage().contains("orders[0]"));
        assertTrue(badOrderError.getMessage().contains("status"));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"orders\":[\"oops\"]}", S));

        // Duplicate package id.
        FreightPackage pkg = FreightPackage.inBox("pkg-1", "order-1", "north market/depot", true, Map.of(), T0);
        String pkgJson = FreightStateCodec.toJson(pkg);
        IllegalArgumentException dupPkgError = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(
                        "{\"schemaVersion\":1,\"packages\":[" + pkgJson + "," + pkgJson + "]}", S));
        assertTrue(dupPkgError.getMessage().contains("duplicate package id: pkg-1"));

        // Invalid package body (bad state enum).
        String badPkg = pkgJson.replace("\"state\":\"IN_BOX\"", "\"state\":\"LOST\"");
        IllegalArgumentException badPkgError = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(
                        "{\"schemaVersion\":1,\"packages\":[" + badPkg + "]}", S));
        assertTrue(badPkgError.getMessage().contains("packages[0]"));
        assertTrue(badPkgError.getMessage().contains("state"));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"packages\":[null]}", S));
    }

    @Test
    void rejectsNameRegistryConflictsAndInvalidEmbeddedRegistries() {
        // Active name entry owned by someone else contradicts the market owner.
        NameRegistry foreign = new NameRegistry();
        assertTrue(foreign.reserve(NameRegistry.Kind.MARKET, "North Market", "someone-else", T0, S).accepted());
        String foreignJson = "{\"schemaVersion\":1,\"names\":" + FreightStateCodec.toJson(foreign) + ",\"markets\":["
                + marketJson("market-1", "North Market", "owner-1", T0, "[]", "[]") + "]}";
        IllegalArgumentException foreignError = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(foreignJson, S));
        assertTrue(foreignError.getMessage().contains("conflicts with name registry"));

        // A still-cooling name cannot be used by a live market.
        NameRegistry cooling = new NameRegistry();
        assertTrue(cooling.reserve(NameRegistry.Kind.MARKET, "North Market", "owner-1", T0, S).accepted());
        assertTrue(cooling.release(NameRegistry.Kind.MARKET, "North Market", "owner-1", T0 + 1, S).accepted());
        String coolingJson = "{\"schemaVersion\":1,\"names\":" + FreightStateCodec.toJson(cooling) + ",\"markets\":["
                + marketJson("market-1", "North Market", "owner-1", T0, "[]", "[]") + "]}";
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(coolingJson, S));

        // Wrong kind in the name registry (organization entry for a market name).
        NameRegistry wrongKind = new NameRegistry();
        assertTrue(wrongKind.reserve(NameRegistry.Kind.ORGANIZATION, "North Market", "owner-1", T0, S).accepted());
        String wrongKindJson = "{\"schemaVersion\":1,\"names\":" + FreightStateCodec.toJson(wrongKind)
                + ",\"markets\":[" + marketJson("market-1", "North Market", "owner-1", T0, "[]", "[]") + "]}";
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(wrongKindJson, S));

        // Organization name entry owned by someone other than the leader.
        NameRegistry foreignOrg = new NameRegistry();
        assertTrue(foreignOrg.reserve(NameRegistry.Kind.ORGANIZATION, "Green Org", "other-leader", T0, S).accepted());
        String foreignOrgJson = "{\"schemaVersion\":1,\"names\":" + FreightStateCodec.toJson(foreignOrg)
                + ",\"organizations\":[" + simpleOrgJson("org-1", "Green Org", "leader-1") + "]}";
        IllegalArgumentException foreignOrgError = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(foreignOrgJson, S));
        assertTrue(foreignOrgError.getMessage().contains("conflicts with name registry"));

        // Embedded registry documents are validated by the single-object codec.
        IllegalArgumentException nestedSchema = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(
                        "{\"schemaVersion\":1,\"names\":{\"schemaVersion\":2,\"entries\":[]}}", S));
        assertTrue(nestedSchema.getMessage().contains("'names'"));
        assertTrue(nestedSchema.getMessage().contains("schemaVersion"));
        IllegalArgumentException nestedAddress = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(
                        "{\"schemaVersion\":1,\"addresses\":{\"schemaVersion\":1,\"bindings\":[{\"bad\":true}]}}", S));
        assertTrue(nestedAddress.getMessage().contains("'addresses'"));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"names\":\"oops\"}", S));
        assertThrows(IllegalArgumentException.class, () -> FreightStatePersistence.fromJson(
                "{\"schemaVersion\":1,\"addresses\":[]}", S));
    }

    @Test
    void orderValidationUsesSuppliedSettings() {
        FreightState state = new FreightState();
        FreightOrder order = FreightOrder.villageDemand("order-2-lines", VILLAGE_A,
                List.of(OrderLine.of("minecraft:bread", 10), OrderLine.of("minecraft:wheat", 5)),
                Set.of("north market/depot"), Set.of(), 300L, 30L, T0, S);
        assertTrue(state.putOrder(order));
        String json = FreightStatePersistence.toJson(state);

        FreightSettings oneLine = new FreightSettings(S.nameCooldownMillis(), S.packageTimeoutMillis(),
                S.addressQuarantineMillis(), S.orderCycleTicks(), S.villageOutboundQueueLimit(),
                S.villageVillageAutoReissueLimit(), S.carrierPenaltyFreightMultiplier(),
                S.structureDriverPenaltyShare(), 1, S.maxUnitPrice(), S.maxOrderValue(),
                S.passengerBasicMultiplier(), S.passengerQualityMultiplier(), S.passengerTopMultiplier(),
                S.topCateringMinExpectedMeals(), S.topCateringMinCoverage(), S.topCateringMinTopRatio());
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> FreightStatePersistence.fromJson(json, oneLine));
        assertTrue(error.getMessage().contains("orders[0]"));
        assertTrue(error.getMessage().contains("lines"));

        FreightState restored = FreightStatePersistence.fromJson(json, S);
        assertEquals(2, restored.order("order-2-lines").orElseThrow().lines().size());
    }

    // ------------------------------------------------------------------ JSON helpers

    private static String marketJson(String id, String name, String owner, long createdAt, String orgIdsJson,
                                     String villageIdsJson) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"ownerPlayerId\":\"" + owner
                + "\",\"createdAtMillis\":" + createdAt + ",\"memberOrganizationIds\":" + orgIdsJson
                + ",\"joinedVillageIds\":" + villageIdsJson + "}";
    }

    private static String simpleOrgJson(String id, String name, String leader) {
        return "{\"schemaVersion\":1,\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"leaderId\":\"" + leader
                + "\",\"members\":[\"" + leader + "\"],\"weightsBasisPoints\":{\"" + leader + "\":10000}}";
    }
}

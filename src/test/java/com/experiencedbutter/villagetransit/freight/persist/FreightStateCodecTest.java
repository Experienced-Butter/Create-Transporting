package com.experiencedbutter.villagetransit.freight.persist;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.CarrierRef;
import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.FreightPackage;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.NameRegistry;
import com.experiencedbutter.villagetransit.freight.OrderLine;
import com.experiencedbutter.villagetransit.freight.OrderPaymentMode;
import com.experiencedbutter.villagetransit.freight.OrderStatus;
import com.experiencedbutter.villagetransit.freight.TradeDirection;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import com.experiencedbutter.villagetransit.freight.TradeOrganization;
import com.experiencedbutter.villagetransit.freight.TradePolicy;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FreightStateCodecTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 1_000_000L;
    private static final TradeEntityRef VILLAGE_A = TradeEntityRef.village("village-a");
    private static final TradeEntityRef VILLAGE_B = TradeEntityRef.village("village-b");
    private static final TradeEntityRef ORG_GOLD = TradeEntityRef.organization("org-gold");
    private static final TradeEntityRef ORG_BLUE = TradeEntityRef.organization("org-blue");
    private static final Map<String, Integer> WEIGHTS = Map.of("leader", 6000, "helper", 4000);

    // ------------------------------------------------------------------ NameRegistry

    @Test
    void nameRegistryRoundTripKeepsActiveAndCoolingEntries() {
        NameRegistry registry = new NameRegistry();
        assertTrue(registry.reserve(NameRegistry.Kind.MARKET, "North Market", "owner-1", T0, S).accepted());
        assertTrue(registry.reserve(NameRegistry.Kind.ORGANIZATION, "Green Org", "owner-2", T0, S).accepted());
        assertTrue(registry.reserve(NameRegistry.Kind.STATION, "East Station", "owner-3", T0, S).accepted());
        assertTrue(registry.release(NameRegistry.Kind.ORGANIZATION, "Green Org", "owner-2", T0 + 100, S).accepted());
        assertTrue(registry.rename(NameRegistry.Kind.STATION, "East Station", "West Station", "owner-3",
                T0 + 200, S).accepted());

        String json = FreightStateCodec.toJson(registry);
        assertTrue(json.contains("\"schemaVersion\":1"));
        NameRegistry restored = FreightStateCodec.fromJsonNameRegistry(json);

        assertEquals(1, FreightPersistence.SCHEMA_VERSION);
        assertEquals(registry.snapshot(), restored.snapshot());
        assertEquals(registry.snapshot().keySet(), restored.snapshot().keySet());

        // Active entries stay active and usable.
        NameRegistry.Entry active = restored.find("North Market").orElseThrow();
        assertTrue(active.active());
        assertEquals(NameRegistry.Kind.MARKET, active.kind());
        assertEquals("owner-1", active.ownerId());
        assertEquals("North Market", active.displayName());
        assertFalse(restored.isAvailable("North Market", T0));
        assertTrue(restored.find("West Station").orElseThrow().active());
        assertFalse(restored.isAvailable("West Station", T0 + 200));

        // Released entry is still cooling down until its stored timestamp.
        long releasedUntil = T0 + 100 + S.nameCooldownMillis();
        NameRegistry.Entry cooling = restored.find("Green Org").orElseThrow();
        assertFalse(cooling.active());
        assertEquals(releasedUntil, cooling.cooldownUntilMillis());
        assertFalse(restored.isAvailable("Green Org", releasedUntil - 1));
        assertEquals(releasedUntil, restored.unavailableUntil("Green Org", releasedUntil - 1));
        assertTrue(restored.isAvailable("Green Org", releasedUntil));
        assertEquals(0L, restored.unavailableUntil("Green Org", releasedUntil));

        // Renamed-away old station name keeps its own cooldown.
        long renamedUntil = T0 + 200 + S.nameCooldownMillis();
        assertFalse(restored.isAvailable("East Station", renamedUntil - 1));
        assertTrue(restored.isAvailable("East Station", renamedUntil));

        // A released name can be reserved again once the restored cooldown elapsed.
        assertTrue(restored.reserve(NameRegistry.Kind.ORGANIZATION, "Green Org", "owner-9", releasedUntil, S)
                .accepted());
    }

    @Test
    void nameRegistryRestoreRejectsCorruptEntriesAndToleratesMissingArray() {
        assertThrows(IllegalArgumentException.class, () -> NameRegistry.restoreEntries(List.of(
                new NameRegistry.Entry("Alpha", "alpha", NameRegistry.Kind.MARKET, "owner", true, 123L, T0))),
                "active entry with a cooldown must be rejected");
        assertThrows(IllegalArgumentException.class, () -> NameRegistry.restoreEntries(List.of(
                new NameRegistry.Entry("Alpha", "beta", NameRegistry.Kind.MARKET, "owner", true, 0L, T0))),
                "display name must normalize to the key");
        assertThrows(IllegalArgumentException.class, () -> NameRegistry.restoreEntries(List.of(
                new NameRegistry.Entry("Alpha", "alpha", NameRegistry.Kind.MARKET, "owner", true, 0L, T0),
                new NameRegistry.Entry("Alpha", "alpha", NameRegistry.Kind.MARKET, "other", true, 0L, T0))),
                "duplicate entries must be rejected");
        assertThrows(IllegalArgumentException.class, () -> NameRegistry.restoreEntries(List.of(
                new NameRegistry.Entry("Alpha", "alpha", null, "owner", true, 0L, T0))));
        assertThrows(IllegalArgumentException.class, () -> NameRegistry.restoreEntries(List.of(
                new NameRegistry.Entry("Alpha", "alpha", NameRegistry.Kind.MARKET, " ", true, 0L, T0))));

        // Missing entries array is compatible with an empty registry.
        NameRegistry empty = FreightStateCodec.fromJsonNameRegistry("{\"schemaVersion\":1}");
        assertTrue(empty.snapshot().isEmpty());
    }

    // ------------------------------------------------------------------ AddressRegistry

    @Test
    void addressRegistryRoundTripKeepsActiveSuspendedAndQuarantinedBindings() {
        AddressRegistry registry = new AddressRegistry();
        assertTrue(registry.bind("North", "depot", VILLAGE_A, AddressRegistry.Mode.VILLAGE, "station-1", T0, S)
                .accepted());
        assertTrue(registry.bind("North", "guild", ORG_GOLD, AddressRegistry.Mode.ORGANIZATION, "station-2",
                T0 + 1, S).accepted());
        assertTrue(registry.bind("South", "stall", VILLAGE_B, AddressRegistry.Mode.VILLAGE, "station-3",
                T0 + 2, S).accepted());
        assertTrue(registry.bind("South", "trade", ORG_BLUE, AddressRegistry.Mode.ORGANIZATION, "station-4",
                T0 + 3, S).accepted());
        assertTrue(registry.suspend("North/guild", T0 + 10).accepted());
        var removed = registry.remove("South/stall", T0 + 20, S);
        assertTrue(removed.accepted());
        long quarantineUntil = T0 + 20 + S.addressQuarantineMillis();

        String json = FreightStateCodec.toJson(registry);
        assertTrue(json.contains("\"schemaVersion\":1"));
        AddressRegistry restored = FreightStateCodec.fromJsonAddressRegistry(json);
        assertEquals(registry.snapshot(), restored.snapshot());

        // ACTIVE village binding.
        AddressRegistry.Binding depot = restored.find("north/DEPOT").orElseThrow();
        assertEquals(AddressRegistry.State.ACTIVE, depot.state());
        assertEquals(VILLAGE_A, depot.owner());
        assertEquals(AddressRegistry.Mode.VILLAGE, depot.mode());
        assertEquals("station-1", depot.stationId());
        assertEquals(0L, depot.quarantineUntilMillis());
        assertTrue(restored.canReceive("North/depot"));

        // SUSPENDED organization binding keeps reservation and can resume.
        AddressRegistry.Binding guild = restored.find("North/guild").orElseThrow();
        assertEquals(AddressRegistry.State.SUSPENDED, guild.state());
        assertEquals(ORG_GOLD, guild.owner());
        assertEquals(AddressRegistry.Mode.ORGANIZATION, guild.mode());
        assertEquals("station-2", guild.stationId());
        assertFalse(restored.canReceive("North/guild"));
        assertFalse(restored.bind("North", "guild", VILLAGE_A, AddressRegistry.Mode.VILLAGE, "station-x",
                T0 + 30, S).accepted());
        assertTrue(restored.resume("North/guild", T0 + 40).accepted());
        assertTrue(restored.canReceive("North/guild"));

        // QUARANTINE binding keeps its quarantine deadline and blocks early reuse.
        AddressRegistry.Binding stall = restored.find("South/stall").orElseThrow();
        assertEquals(AddressRegistry.State.QUARANTINE, stall.state());
        assertEquals(quarantineUntil, stall.quarantineUntilMillis());
        assertEquals(VILLAGE_B, stall.owner());
        assertFalse(restored.canReceive("South/stall"));
        var early = restored.bind("South", "stall", ORG_GOLD, AddressRegistry.Mode.ORGANIZATION, "station-9",
                quarantineUntil - 1, S);
        assertFalse(early.accepted());
        assertEquals("address_quarantine", early.reason());
        var after = restored.bind("South", "stall", ORG_GOLD, AddressRegistry.Mode.ORGANIZATION, "station-9",
                quarantineUntil, S);
        assertTrue(after.accepted());
        assertEquals(AddressRegistry.State.ACTIVE, after.binding().state());

        // The other organization binding is untouched by resume/bind and still owned correctly.
        assertEquals(1, restored.forOwner(ORG_BLUE).size());
        assertEquals("south/trade", restored.forOwner(ORG_BLUE).get(0).fullAddress());
    }

    @Test
    void addressRegistryRestoreRejectsCorruptBindings() {
        assertThrows(IllegalArgumentException.class, () -> AddressRegistry.restoreBindings(List.of(
                new AddressRegistry.Binding("north/depot", "north", "depot", VILLAGE_A,
                        AddressRegistry.Mode.ORGANIZATION, "s", AddressRegistry.State.ACTIVE, 0L, T0))),
                "mode/owner mismatch must be rejected");
        assertThrows(IllegalArgumentException.class, () -> AddressRegistry.restoreBindings(List.of(
                new AddressRegistry.Binding("north/other", "north", "depot", VILLAGE_A,
                        AddressRegistry.Mode.VILLAGE, "s", AddressRegistry.State.ACTIVE, 0L, T0))),
                "full address must match market/suffix");
        assertThrows(IllegalArgumentException.class, () -> AddressRegistry.restoreBindings(List.of(
                new AddressRegistry.Binding("north/depot", "north", "depot", VILLAGE_A,
                        AddressRegistry.Mode.VILLAGE, "s", AddressRegistry.State.QUARANTINE, 0L, T0))),
                "quarantine needs a deadline");
        assertThrows(IllegalArgumentException.class, () -> AddressRegistry.restoreBindings(List.of(
                new AddressRegistry.Binding("north/depot", "north", "depot", VILLAGE_A,
                        AddressRegistry.Mode.VILLAGE, "s", AddressRegistry.State.ACTIVE, T0 + 5, T0))),
                "active binding must not carry a quarantine deadline");
        assertThrows(IllegalArgumentException.class, () -> AddressRegistry.restoreBindings(List.of(
                new AddressRegistry.Binding("north/depot", "north", "depot", VILLAGE_A,
                        AddressRegistry.Mode.VILLAGE, "s", AddressRegistry.State.ACTIVE, 0L, T0),
                new AddressRegistry.Binding("north/depot", "north", "depot", ORG_GOLD,
                        AddressRegistry.Mode.ORGANIZATION, "s2", AddressRegistry.State.ACTIVE, 0L, T0))),
                "duplicate full addresses must be rejected");

        AddressRegistry empty = FreightStateCodec.fromJsonAddressRegistry("{\"schemaVersion\":1}");
        assertTrue(empty.snapshot().isEmpty());
    }

    // ------------------------------------------------------------------ FreightOrder

    @Test
    void orderVillageToVillageRoundTripAndVirtualDeliveryAfterRestore() {
        FreightOrder order = FreightOrder.villageToVillage("o-vv", VILLAGE_B, VILLAGE_A,
                List.of(OrderLine.of("minecraft:bread", 20)), Set.of("east/sand"), Set.of("east"),
                200, 40, T0, S);
        String json = FreightStateCodec.toJson(order);
        assertTrue(json.contains("\"schemaVersion\":1"));
        FreightOrder restored = FreightStateCodec.fromJsonOrder(json);

        assertEquals("o-vv", restored.id());
        assertEquals(VILLAGE_B, restored.buyer());
        assertEquals(VILLAGE_A, restored.seller().orElseThrow());
        assertEquals(OrderPaymentMode.CASH_ON_DELIVERY, restored.paymentMode());
        assertEquals(OrderStatus.LOCKED, restored.status());
        assertEquals(TradeDirection.VILLAGE_TO_VILLAGE, restored.direction().orElseThrow());
        assertEquals(TradePolicy.forDirection(TradeDirection.VILLAGE_TO_VILLAGE), restored.policy().orElseThrow());
        assertEquals(List.of(OrderLine.of("minecraft:bread", 20)), restored.lines());
        assertEquals(Set.of("east/sand"), restored.deliveryAddresses());
        assertEquals(Set.of("east"), restored.tenderMarkets());
        assertEquals(200L, restored.goodsTotal());
        assertEquals(40L, restored.freightFee());
        assertEquals(T0, restored.createdAtMillis());
        assertTrue(restored.lockedOrganizationId().isEmpty());
        assertTrue(restored.weightSnapshotBasisPoints().isEmpty());
        assertTrue(restored.shippedAtMillis().isEmpty());
        assertTrue(restored.isActive());
        assertEquals(0.0, restored.progress(), 1e-9);
        assertEquals(Map.of("minecraft:bread", 20), restored.remainingByItem());

        var delivered = restored.applyVirtualDelivery("p-virtual-1", T0 + 5);
        assertTrue(delivered.accepted());
        assertTrue(delivered.completed());
        assertEquals(20, delivered.consumed().get("minecraft:bread"));
        assertEquals(OrderStatus.COMPLETED, restored.status());
        assertFalse(restored.applyVirtualDelivery("p-virtual-2", T0 + 6).accepted());
    }

    @Test
    void orderVillageToOrganizationPrepaidRoundTripKeepsShipmentClosure() {
        FreightOrder order = FreightOrder.organizationPurchaseFromVillage("o-pre", ORG_GOLD, VILLAGE_A,
                List.of(OrderLine.of("minecraft:iron_axe", 4)), Set.of("north/blue"), Set.of("north"),
                800, 40, T0, S);
        String json = FreightStateCodec.toJson(order);

        FreightOrder locked = FreightStateCodec.fromJsonOrder(json);
        assertEquals(TradeDirection.VILLAGE_TO_ORGANIZATION, locked.direction().orElseThrow());
        assertEquals(OrderPaymentMode.PREPAID, locked.paymentMode());
        assertEquals(ORG_GOLD, locked.buyer());
        assertEquals(VILLAGE_A, locked.seller().orElseThrow());
        assertTrue(locked.policy().orElseThrow().closesOnShip());
        assertEquals(OrderStatus.LOCKED, locked.status());
        assertTrue(locked.lockedOrganizationId().isEmpty());
        assertTrue(locked.weightSnapshotBasisPoints().isEmpty());
        assertTrue(locked.shippedAtMillis().isEmpty());
        assertTrue(locked.closeOnShipment(T0 + 50));
        assertEquals(OrderStatus.COMPLETED, locked.status());
        assertEquals(T0 + 50, locked.shippedAtMillis().orElseThrow());

        FreightOrder shipped = FreightStateCodec.fromJsonOrder(FreightStateCodec.toJson(locked));
        assertEquals(OrderStatus.COMPLETED, shipped.status());
        assertEquals(T0 + 50, shipped.shippedAtMillis().orElseThrow());
        assertEquals(List.of(OrderLine.of("minecraft:iron_axe", 4)), shipped.lines());
        assertEquals(OrderPaymentMode.PREPAID, shipped.paymentMode());
        assertEquals(TradeDirection.VILLAGE_TO_ORGANIZATION, shipped.direction().orElseThrow());
        assertFalse(shipped.closeOnShipment(T0 + 60));
        var rejected = shipped.applyDelivery("p-1", Map.of("minecraft:iron_axe", 1), T0 + 70);
        assertFalse(rejected.accepted());
        assertEquals("order_not_active", rejected.reason());
    }

    @Test
    void orderVillageDemandOpenRoundTripAndLockAfterRestore() {
        FreightOrder order = FreightOrder.villageDemand("o-open", VILLAGE_A,
                List.of(OrderLine.of("minecraft:bread", 40)), Set.of("north/green"), Set.of("north"),
                480, 36, T0, S);
        FreightOrder open = FreightStateCodec.fromJsonOrder(FreightStateCodec.toJson(order));
        assertEquals(OrderStatus.OPEN, open.status());
        assertTrue(open.seller().isEmpty());
        assertTrue(open.direction().isEmpty());
        assertTrue(open.policy().isEmpty());
        assertTrue(open.lockedOrganizationId().isEmpty());
        assertTrue(open.weightSnapshotBasisPoints().isEmpty());
        var beforeLock = open.applyDelivery("p-1", Map.of("minecraft:bread", 10), T0 + 1);
        assertFalse(beforeLock.accepted());
        assertEquals("order_not_active", beforeLock.reason());

        assertTrue(open.lockOrganization("org-gold", WEIGHTS));
        assertEquals(OrderStatus.LOCKED, open.status());
        assertEquals(TradeDirection.ORGANIZATION_TO_VILLAGE, open.direction().orElseThrow());
        assertEquals("org-gold", open.lockedOrganizationId().orElseThrow());
        assertEquals(WEIGHTS, open.weightSnapshotBasisPoints());

        FreightOrder locked = FreightStateCodec.fromJsonOrder(FreightStateCodec.toJson(open));
        assertEquals(OrderStatus.LOCKED, locked.status());
        assertEquals(OrderPaymentMode.CASH_ON_DELIVERY, locked.paymentMode());
        assertEquals(TradeEntityRef.organization("org-gold"), locked.seller().orElseThrow());
        assertEquals("org-gold", locked.lockedOrganizationId().orElseThrow());
        assertEquals(WEIGHTS, locked.weightSnapshotBasisPoints());
        assertEquals(TradeDirection.ORGANIZATION_TO_VILLAGE, locked.direction().orElseThrow());
        assertFalse(locked.lockOrganization("org-blue", WEIGHTS));
    }

    @Test
    void orderOrganizationToOrganizationRoundTripWithPartialAndCompletedRestore() {
        FreightOrder order = FreightOrder.organizationPurchaseFromOrganization("o-oo", ORG_BLUE, ORG_GOLD,
                List.of(OrderLine.of("minecraft:bread", 10)), Set.of("north/blue"), Set.of("north", "south"),
                120, 30, T0, WEIGHTS, S);
        FreightOrder restored = FreightStateCodec.fromJsonOrder(FreightStateCodec.toJson(order));
        assertEquals(OrderStatus.LOCKED, restored.status());
        assertEquals(TradeDirection.ORGANIZATION_TO_ORGANIZATION, restored.direction().orElseThrow());
        assertEquals(OrderPaymentMode.CASH_ON_DELIVERY, restored.paymentMode());
        assertEquals(ORG_BLUE, restored.buyer());
        assertEquals(ORG_GOLD, restored.seller().orElseThrow());
        assertEquals("org-gold", restored.lockedOrganizationId().orElseThrow());
        assertEquals(WEIGHTS, restored.weightSnapshotBasisPoints());
        assertEquals(TradePolicy.forDirection(TradeDirection.ORGANIZATION_TO_ORGANIZATION),
                restored.policy().orElseThrow());
        assertEquals(Set.of("north", "south"), restored.tenderMarkets());
        assertFalse(restored.closeOnShipment(T0 + 1));

        var first = restored.applyDelivery("p-1", Map.of("minecraft:bread", 4), T0 + 10);
        assertTrue(first.accepted());
        assertFalse(first.completed());
        assertEquals(OrderStatus.PARTIAL, restored.status());

        FreightOrder partial = FreightStateCodec.fromJsonOrder(FreightStateCodec.toJson(restored));
        assertEquals(OrderStatus.PARTIAL, partial.status());
        assertEquals(List.of(new OrderLine("minecraft:bread", 10, 4)), partial.lines());
        assertEquals(0.4, partial.progress(), 1e-9);
        assertEquals(Map.of("minecraft:bread", 6), partial.remainingByItem());
        assertEquals(WEIGHTS, partial.weightSnapshotBasisPoints());
        assertEquals("org-gold", partial.lockedOrganizationId().orElseThrow());

        var second = partial.applyDelivery("p-2", Map.of("minecraft:bread", 6), T0 + 20);
        assertTrue(second.accepted());
        assertTrue(second.completed());
        assertEquals(OrderStatus.COMPLETED, partial.status());

        FreightOrder completed = FreightStateCodec.fromJsonOrder(FreightStateCodec.toJson(partial));
        assertEquals(OrderStatus.COMPLETED, completed.status());
        assertEquals(1.0, completed.progress(), 1e-9);
        assertTrue(completed.remainingByItem().isEmpty());
        var rejected = completed.applyDelivery("p-3", Map.of("minecraft:bread", 1), T0 + 30);
        assertFalse(rejected.accepted());
        assertEquals("order_not_active", rejected.reason());
        assertFalse(completed.cancel(T0 + 31));
        assertFalse(completed.closeOnShipment(T0 + 32));
    }

    @Test
    void orderCancelledRoundTripKeepsProgressAndRefusesFurtherWork() {
        FreightOrder order = FreightOrder.organizationPurchaseFromOrganization("o-cancel", ORG_BLUE, ORG_GOLD,
                List.of(OrderLine.of("minecraft:bread", 10)), Set.of("north/blue"), Set.of(),
                120, 30, T0, WEIGHTS, S);
        assertTrue(order.applyDelivery("p-1", Map.of("minecraft:bread", 3), T0 + 5).accepted());
        assertTrue(order.cancel(T0 + 6));

        FreightOrder cancelled = FreightStateCodec.fromJsonOrder(FreightStateCodec.toJson(order));
        assertEquals(OrderStatus.CANCELLED, cancelled.status());
        assertEquals(List.of(new OrderLine("minecraft:bread", 10, 3)), cancelled.lines());
        assertEquals("org-gold", cancelled.lockedOrganizationId().orElseThrow());
        assertEquals(WEIGHTS, cancelled.weightSnapshotBasisPoints());
        assertFalse(cancelled.cancel(T0 + 7));
        assertFalse(cancelled.applyDelivery("p-2", Map.of("minecraft:bread", 1), T0 + 8).accepted());

        // A cancelled village demand never locked to an organization.
        FreightOrder openDemand = FreightOrder.villageDemand("o-open-cancel", VILLAGE_A,
                List.of(OrderLine.of("bread", 2)), Set.of("north/a"), Set.of(), 10, 5, T0, S);
        assertTrue(openDemand.cancel(T0 + 1));
        FreightOrder cancelledDemand = FreightStateCodec.fromJsonOrder(FreightStateCodec.toJson(openDemand));
        assertEquals(OrderStatus.CANCELLED, cancelledDemand.status());
        assertTrue(cancelledDemand.seller().isEmpty());
        assertTrue(cancelledDemand.direction().isEmpty());
        assertFalse(cancelledDemand.lockOrganization("org-gold", WEIGHTS));
    }

    @Test
    void orderRestoreRevalidatesInvariantsAndHonoursSettingsMaxLines() {
        assertThrows(IllegalArgumentException.class, () -> FreightOrder.restore("o", VILLAGE_A, ORG_GOLD,
                List.of(OrderLine.of("bread", 1)), Set.of("north/a"), Set.of(), 10, 5,
                OrderPaymentMode.CASH_ON_DELIVERY, T0, OrderStatus.LOCKED, "org-gold",
                Map.of("leader", 9000), null), "weights must sum to 10000");
        assertThrows(IllegalArgumentException.class, () -> FreightOrder.restore("o", VILLAGE_A, VILLAGE_B,
                List.of(OrderLine.of("bread", 1)), Set.of("north/a"), Set.of(), 10, 5,
                OrderPaymentMode.PREPAID, T0, OrderStatus.LOCKED, null, Map.of(), null),
                "payment mode must match direction");
        assertThrows(IllegalArgumentException.class, () -> FreightOrder.restore("o", ORG_BLUE, ORG_GOLD,
                List.of(OrderLine.of("bread", 1)), Set.of("north/a"), Set.of(), 10, 5,
                OrderPaymentMode.CASH_ON_DELIVERY, T0, OrderStatus.LOCKED, "org-blue", WEIGHTS, null),
                "locked organization id must match the seller organization");
        assertThrows(IllegalArgumentException.class, () -> FreightOrder.restore("o", VILLAGE_A, VILLAGE_B,
                List.of(OrderLine.of("bread", 2)), Set.of("north/a"), Set.of(), 10, 5,
                OrderPaymentMode.CASH_ON_DELIVERY, T0, OrderStatus.COMPLETED, null, Map.of(), null),
                "completed COD order must have all lines satisfied");
        assertThrows(IllegalArgumentException.class, () -> FreightOrder.restore("o", VILLAGE_A, VILLAGE_B,
                List.of(new OrderLine("bread", 2, 2)), Set.of("north/a"), Set.of(), 10, 5,
                OrderPaymentMode.CASH_ON_DELIVERY, T0, OrderStatus.COMPLETED, null, Map.of(), T0 + 1),
                "shippedAtMillis only applies to prepaid village -> organization orders");
        assertThrows(IllegalArgumentException.class, () -> FreightOrder.restore("o", VILLAGE_A, VILLAGE_B,
                List.of(OrderLine.of("bread", 2)), Set.of("north/a"), Set.of(), 10, 5,
                OrderPaymentMode.CASH_ON_DELIVERY, T0, OrderStatus.PARTIAL, null, Map.of(), null),
                "partial order needs delivered progress");
        assertThrows(IllegalArgumentException.class, () -> FreightOrder.restore("o", VILLAGE_A, VILLAGE_B,
                List.of(OrderLine.of("bread", 2), OrderLine.of("bread", 1)), Set.of("north/a"), Set.of(),
                10, 5, OrderPaymentMode.CASH_ON_DELIVERY, T0, OrderStatus.LOCKED, null, Map.of(), null),
                "duplicate lines must be rejected");
        assertThrows(IllegalArgumentException.class, () -> FreightOrder.restore("o", VILLAGE_A, ORG_GOLD,
                List.of(OrderLine.of("bread", 1)), Set.of("north/a"), Set.of(), 10, 5,
                OrderPaymentMode.PREPAID, T0, OrderStatus.LOCKED, "org-gold",
                Map.of("leader", 10000), null),
                "village buyer / organization seller must be cash on delivery");

        FreightSettings oneLine = new FreightSettings(
                S.nameCooldownMillis(), S.packageTimeoutMillis(), S.addressQuarantineMillis(),
                S.orderCycleTicks(), S.villageOutboundQueueLimit(), S.villageVillageAutoReissueLimit(),
                S.carrierPenaltyFreightMultiplier(), S.structureDriverPenaltyShare(), 1,
                S.maxUnitPrice(), S.maxOrderValue(), S.passengerBasicMultiplier(),
                S.passengerQualityMultiplier(), S.passengerTopMultiplier(), S.topCateringMinExpectedMeals(),
                S.topCateringMinCoverage(), S.topCateringMinTopRatio());
        FreightOrder multi = FreightOrder.villageDemand("o-multi", VILLAGE_A,
                List.of(OrderLine.of("bread", 2), OrderLine.of("apple", 1)), Set.of("north/a"), Set.of(),
                30, 5, T0, S);
        String multiJson = FreightStateCodec.toJson(multi);
        assertEquals(2, FreightStateCodec.fromJsonOrder(multiJson).lines().size());
        assertThrows(IllegalArgumentException.class, () -> FreightStateCodec.fromJsonOrder(multiJson, oneLine));
    }

    // ------------------------------------------------------------------ FreightPackage

    @Test
    void packageInBoxAndInTransitRoundTripKeepsTimerAndFirstCarrier() {
        FreightPackage inBox = FreightPackage.inBox("pkg-1", "o-1", "north/green", false,
                Map.of("minecraft:bread", 20), T0);
        String inBoxJson = FreightStateCodec.toJson(inBox);
        assertTrue(inBoxJson.contains("\"schemaVersion\":1"));
        FreightPackage restoredBox = FreightStateCodec.fromJsonPackage(inBoxJson);

        assertEquals(FreightPackage.State.IN_BOX, restoredBox.state());
        assertEquals("pkg-1", restoredBox.packageId());
        assertEquals("o-1", restoredBox.orderId());
        assertEquals("north/green", restoredBox.targetAddress());
        assertFalse(restoredBox.virtual());
        assertEquals(Map.of("minecraft:bread", 20), restoredBox.contents());
        assertEquals(T0, restoredBox.createdAtMillis());
        assertTrue(restoredBox.inTransitAtMillis().isEmpty());
        assertEquals(0L, restoredBox.expiresAtMillis());
        assertTrue(restoredBox.firstCarrier().isEmpty());
        assertTrue(restoredBox.isOpen());
        assertFalse(restoredBox.expireIfDue(T0 + S.packageTimeoutMillis() * 10));

        // Leaving the origin box after restore starts the timer and records the carrier.
        long leaveAt = T0 + 500;
        CarrierRef carrier = CarrierRef.structure("structure-owner", "driver-7");
        assertEquals(carrier, restoredBox.takeFromOrigin(carrier, leaveAt, S));
        long expiry = leaveAt + S.packageTimeoutMillis();
        assertEquals(expiry, restoredBox.expiresAtMillis());

        FreightPackage transit = FreightStateCodec.fromJsonPackage(FreightStateCodec.toJson(restoredBox));
        assertEquals(FreightPackage.State.IN_TRANSIT, transit.state());
        assertEquals(Long.valueOf(leaveAt), transit.inTransitAtMillis().orElseThrow());
        assertEquals(expiry, transit.expiresAtMillis());
        assertEquals(carrier, transit.firstCarrier().orElseThrow());
        assertTrue(transit.firstCarrier().orElseThrow().hasDriver());
        assertEquals("structure-owner", transit.firstCarrier().orElseThrow().structureOwnerId());
        assertTrue(transit.isOpen());
        assertFalse(transit.isTimedOut(expiry - 1));
        assertTrue(transit.isTimedOut(expiry));
        assertFalse(transit.expireIfDue(expiry - 1));
        assertTrue(transit.expireIfDue(expiry));
        assertEquals(FreightPackage.State.EXPIRED, transit.state());

        FreightPackage expired = FreightStateCodec.fromJsonPackage(FreightStateCodec.toJson(transit));
        assertEquals(FreightPackage.State.EXPIRED, expired.state());
        assertFalse(expired.isOpen());
        assertFalse(expired.isTimedOut(expiry + 10));
        assertFalse(expired.expireIfDue(expiry + 10));
        assertEquals(carrier, expired.firstCarrier().orElseThrow());
        assertEquals(Long.valueOf(leaveAt), expired.inTransitAtMillis().orElseThrow());
        assertEquals(expiry, expired.expiresAtMillis());
        assertEquals(Map.of("minecraft:bread", 20), expired.contents());
    }

    @Test
    void packageDeliveredAndDestroyedStatesRoundTrip() {
        FreightPackage deliveredSource = FreightPackage.inBox("pkg-d", "o-1", "north/green", false,
                Map.of("bread", 3), T0);
        deliveredSource.takeFromOrigin(CarrierRef.manualPlayer("alice"), T0 + 10, S);
        assertTrue(deliveredSource.markDelivered(T0 + 20));
        FreightPackage delivered = FreightStateCodec.fromJsonPackage(FreightStateCodec.toJson(deliveredSource));
        assertEquals(FreightPackage.State.DELIVERED, delivered.state());
        assertEquals(CarrierRef.manualPlayer("alice"), delivered.firstCarrier().orElseThrow());
        assertEquals(Long.valueOf(T0 + 10), delivered.inTransitAtMillis().orElseThrow());
        assertEquals(T0 + 10 + S.packageTimeoutMillis(), delivered.expiresAtMillis());
        assertFalse(delivered.isOpen());
        assertFalse(delivered.isTimedOut(T0 + 10 + S.packageTimeoutMillis() + 5));
        assertFalse(delivered.expireIfDue(T0 + 10 + S.packageTimeoutMillis() + 5));
        assertFalse(delivered.markDelivered(T0 + 30));
        assertEquals(FreightPackage.State.DELIVERED, delivered.state());

        FreightPackage inBoxSource = FreightPackage.inBox("pkg-b", "o-1", "north/green", false,
                Map.of("bread", 1), T0);
        inBoxSource.markDestroyed();
        FreightPackage destroyedBox = FreightStateCodec.fromJsonPackage(FreightStateCodec.toJson(inBoxSource));
        assertEquals(FreightPackage.State.DESTROYED, destroyedBox.state());
        assertTrue(destroyedBox.inTransitAtMillis().isEmpty());
        assertTrue(destroyedBox.firstCarrier().isEmpty());
        assertEquals(0L, destroyedBox.expiresAtMillis());
        assertFalse(destroyedBox.isOpen());
        assertFalse(destroyedBox.isTimedOut(T0 + S.packageTimeoutMillis()));

        FreightPackage transitSource = FreightPackage.inBox("pkg-t", "o-1", "north/green", false,
                Map.of("bread", 1), T0);
        transitSource.takeFromOrigin(CarrierRef.train("train-1"), T0 + 5, S);
        transitSource.markDestroyed();
        FreightPackage destroyedTransit = FreightStateCodec.fromJsonPackage(
                FreightStateCodec.toJson(transitSource));
        assertEquals(FreightPackage.State.DESTROYED, destroyedTransit.state());
        assertEquals(CarrierRef.train("train-1"), destroyedTransit.firstCarrier().orElseThrow());
        assertEquals(Long.valueOf(T0 + 5), destroyedTransit.inTransitAtMillis().orElseThrow());
        assertEquals(T0 + 5 + S.packageTimeoutMillis(), destroyedTransit.expiresAtMillis());
        assertFalse(destroyedTransit.isOpen());
        assertFalse(destroyedTransit.isTimedOut(T0 + 5 + S.packageTimeoutMillis()));
    }

    @Test
    void packageVirtualRoundTripAndRestoreRejectsCorruptStates() {
        FreightPackage virtual = FreightPackage.inBox("pkg-v", "o-vv", "east/sand", true, Map.of(), T0);
        FreightPackage restored = FreightStateCodec.fromJsonPackage(FreightStateCodec.toJson(virtual));
        assertTrue(restored.virtual());
        assertTrue(restored.contents().isEmpty());
        assertEquals(FreightPackage.State.IN_BOX, restored.state());
        assertEquals(CarrierRef.manualPlayer("alice"),
                restored.takeFromOrigin(CarrierRef.manualPlayer("alice"), T0 + 1, S));
        assertEquals(FreightPackage.State.IN_TRANSIT, restored.state());

        assertThrows(IllegalArgumentException.class, () -> FreightPackage.restore("p", "o", "m/a", true,
                Map.of("bread", 1), T0, FreightPackage.State.IN_BOX, null, 0L, null),
                "virtual packages must not carry items");
        assertThrows(IllegalArgumentException.class, () -> FreightPackage.restore("p", "o", "m/a", false,
                Map.of("bread", 1), T0, FreightPackage.State.IN_TRANSIT, null, 0L, null),
                "in-transit packages need transit data");
        assertThrows(IllegalArgumentException.class, () -> FreightPackage.restore("p", "o", "m/a", false,
                Map.of("bread", 1), T0, FreightPackage.State.IN_TRANSIT, T0 + 5, T0 + 5,
                CarrierRef.manualPlayer("alice")), "expiry must be after taking from origin");
        assertThrows(IllegalArgumentException.class, () -> FreightPackage.restore("p", "o", "m/a", false,
                Map.of("bread", 1), T0, FreightPackage.State.IN_TRANSIT, T0 + 5,
                T0 + 5 + S.packageTimeoutMillis(), null), "in-transit packages need a first carrier");
        assertThrows(IllegalArgumentException.class, () -> FreightPackage.restore("p", "o", "m/a", false,
                Map.of("bread", 1), T0, FreightPackage.State.IN_BOX, T0 + 5,
                T0 + 5 + S.packageTimeoutMillis(), CarrierRef.manualPlayer("alice")),
                "in-box packages must not have transit data");
        assertThrows(IllegalArgumentException.class, () -> FreightPackage.restore("p", "o", "m/a", false,
                Map.of("bread", 1), T0, FreightPackage.State.DESTROYED, T0 + 5, 0L, null),
                "destroyed-in-transit packages need complete transit data");

        String badVirtualJson = FreightStateCodec.toJson(virtual)
                .replace("\"contents\":{}", "\"contents\":{\"bread\":1}");
        assertTrue(badVirtualJson.contains("\"bread\""));
        assertThrows(IllegalArgumentException.class,
                () -> FreightStateCodec.fromJsonPackage(badVirtualJson));
    }

    // ------------------------------------------------------------------ TradeOrganization

    @Test
    void organizationRoundTripKeepsMembersWeightsAndAutoAcceptRules() {
        TradeOrganization org = new TradeOrganization("org-gold", "金穗运输", "leader");
        assertTrue(org.addMember("helper"));
        assertTrue(org.addMember("partner"));
        assertTrue(org.setWeightsAs("leader", Map.of("leader", 6000, "helper", 3000, "partner", 1000)));
        org.setAutoAcceptRules(new TradeOrganization.AutoAcceptRules(true, 8L, 60L,
                Set.of("north", "east"), Set.of("raw", "tools")));

        String json = FreightStateCodec.toJson(org);
        assertTrue(json.contains("\"schemaVersion\":1"));
        TradeOrganization restored = FreightStateCodec.fromJsonOrganization(json);

        assertEquals("org-gold", restored.id());
        assertEquals("金穗运输", restored.name());
        assertEquals("leader", restored.leaderId());
        assertEquals(Set.of("leader", "helper", "partner"), restored.members());
        assertEquals(List.of("leader", "helper", "partner"), new ArrayList<>(restored.members()));
        assertEquals(org.weightsBasisPoints(), restored.weightsBasisPoints());
        assertEquals(org.snapshotWeights(), restored.snapshotWeights());
        assertEquals(org.autoAcceptRules(), restored.autoAcceptRules());
        assertTrue(restored.autoAcceptRules().enabled());
        assertEquals(8L, restored.autoAcceptRules().minUnitPrice());
        assertEquals(60L, restored.autoAcceptRules().minTotalReward());
        assertEquals(Set.of("north", "east"), restored.autoAcceptRules().allowedMarkets());
        assertEquals(Set.of("raw", "tools"), restored.autoAcceptRules().allowedCategories());
        assertTrue(restored.shouldAutoAccept(8L, 60L, "north", "raw"));
        assertFalse(restored.shouldAutoAccept(7L, 60L, "north", "raw"));
        assertFalse(restored.shouldAutoAccept(8L, 60L, "south", "raw"));
        assertFalse(restored.isDissolved());

        // Weight edits keep working on the restored organization.
        assertTrue(restored.setWeightsAs("leader", Map.of("leader", 5000, "helper", 5000, "partner", 0)));
        assertEquals(5000, restored.weightsBasisPoints().get("leader"));
        assertEquals(0, restored.weightsBasisPoints().get("partner"));
        assertTrue(restored.addMember("newcomer"));
        assertEquals(0, restored.weightsBasisPoints().get("newcomer"));
    }

    @Test
    void organizationOptionalDefaultsDissolvedFlagAndRestoreValidation() {
        String minimal = "{\"schemaVersion\":1,\"id\":\"org-min\",\"name\":\"Min\",\"leaderId\":\"leader\","
                + "\"members\":[\"leader\"],\"weightsBasisPoints\":{\"leader\":10000}}";
        TradeOrganization minimalOrg = FreightStateCodec.fromJsonOrganization(minimal);
        assertFalse(minimalOrg.autoAcceptRules().enabled());
        assertEquals(TradeOrganization.AutoAcceptRules.disabled(), minimalOrg.autoAcceptRules());
        assertFalse(minimalOrg.isDissolved());
        assertFalse(minimalOrg.shouldAutoAccept(100L, 100L, "m", "c"));

        TradeOrganization dissolved = TradeOrganization.restore("org-d", "Dissolved", "leader",
                List.of("leader"), Map.of("leader", 10000),
                new TradeOrganization.AutoAcceptRules(true, 0L, 0L, Set.of(), Set.of()), true);
        assertTrue(dissolved.isDissolved());
        assertFalse(dissolved.shouldAutoAccept(1L, 1L, "m", "c"));
        assertFalse(dissolved.addMember("newbie"));
        TradeOrganization restoredDissolved = FreightStateCodec.fromJsonOrganization(
                FreightStateCodec.toJson(dissolved));
        assertTrue(restoredDissolved.isDissolved());
        assertFalse(restoredDissolved.shouldAutoAccept(1L, 1L, "m", "c"));
        assertFalse(restoredDissolved.addMember("newbie"));

        assertThrows(IllegalArgumentException.class, () -> TradeOrganization.restore("o", "O", "leader",
                List.of("leader"), Map.of("leader", 9000), TradeOrganization.AutoAcceptRules.disabled(), false),
                "weights must sum to 10000");
        assertThrows(IllegalArgumentException.class, () -> TradeOrganization.restore("o", "O", "leader",
                List.of("a"), Map.of("a", 10000), TradeOrganization.AutoAcceptRules.disabled(), false),
                "members must include the leader");
        assertThrows(IllegalArgumentException.class, () -> TradeOrganization.restore("o", "O", "leader",
                List.of("leader"), Map.of("leader", 10000, "stranger", 0),
                TradeOrganization.AutoAcceptRules.disabled(), false), "weights for non-members are invalid");
        assertThrows(IllegalArgumentException.class, () -> TradeOrganization.restore("o", "O", "leader",
                List.of("leader", "helper"), Map.of("leader", 10000),
                TradeOrganization.AutoAcceptRules.disabled(), false), "every member needs a weight entry");
    }

    // ------------------------------------------------------------------ schema / malformed input

    @Test
    void schemaVersionAndMalformedJsonAreRejectedWithClearExceptions() {
        String validEmptyRegistry = FreightStateCodec.toJson(new NameRegistry());
        assertTrue(validEmptyRegistry.contains("\"schemaVersion\":1"));

        IllegalArgumentException missing = assertThrows(IllegalArgumentException.class,
                () -> FreightStateCodec.fromJsonNameRegistry("{\"entries\":[]}"));
        assertTrue(missing.getMessage().contains("schemaVersion"));
        IllegalArgumentException unsupported = assertThrows(IllegalArgumentException.class,
                () -> FreightStateCodec.fromJsonNameRegistry(
                        validEmptyRegistry.replace("\"schemaVersion\":1", "\"schemaVersion\":2")));
        assertTrue(unsupported.getMessage().contains("schemaVersion"));
        assertThrows(IllegalArgumentException.class, () -> FreightStateCodec.fromJsonNameRegistry(
                validEmptyRegistry.replace("\"schemaVersion\":1", "\"schemaVersion\":0")));
        assertThrows(IllegalArgumentException.class, () -> FreightStateCodec.fromJsonNameRegistry(
                validEmptyRegistry.replace("\"schemaVersion\":1", "\"schemaVersion\":\"1\"")));
        assertThrows(IllegalArgumentException.class, () -> FreightStateCodec.fromJsonNameRegistry(
                validEmptyRegistry.replace("\"schemaVersion\":1", "\"schemaVersion\":1.5")));
        assertThrows(IllegalArgumentException.class, () -> FreightStateCodec.fromJsonAddressRegistry(
                validEmptyRegistry.replace("\"schemaVersion\":1", "\"schemaVersion\":99")));

        // Malformed JSON / wrong root type / null input.
        assertThrows(IllegalArgumentException.class,
                () -> FreightStateCodec.fromJsonNameRegistry("{\"schemaVersion\":1,\"entries\":[\"unterminated"));
        assertThrows(IllegalArgumentException.class, () -> FreightStateCodec.fromJsonNameRegistry("[]"));
        assertThrows(IllegalArgumentException.class, () -> FreightStateCodec.fromJsonNameRegistry(""));
        assertThrows(IllegalArgumentException.class, () -> FreightStateCodec.fromJsonNameRegistry(null));

        // Missing required fields and invalid enum names.
        assertThrows(IllegalArgumentException.class, () -> FreightStateCodec.fromJsonOrganization(
                "{\"schemaVersion\":1,\"id\":\"o\",\"name\":\"O\",\"leaderId\":\"leader\","
                        + "\"members\":[\"leader\"]}"));
        assertThrows(IllegalArgumentException.class, () -> FreightStateCodec.fromJsonPackage(
                "{\"schemaVersion\":1,\"packageId\":\"p\",\"orderId\":\"o\",\"targetAddress\":\"m/a\","
                        + "\"virtual\":false,\"contents\":{\"bread\":1},\"createdAtMillis\":1,"
                        + "\"state\":\"FLYING\"}"));
        assertThrows(IllegalArgumentException.class, () -> FreightStateCodec.fromJsonOrder(
                "{\"schemaVersion\":1,\"id\":\"o\",\"buyer\":{\"kind\":\"VILLAGE\",\"id\":\"v\"},"
                        + "\"paymentMode\":\"CASH_ON_DELIVERY\",\"lines\":null,"
                        + "\"deliveryAddresses\":[\"m/a\"],\"goodsTotal\":1,\"freightFee\":1,"
                        + "\"createdAtMillis\":1,\"status\":\"OPEN\"}"));

        // Nullable optional fields are absent from JSON and restore as null/empty.
        FreightOrder completedCod = FreightOrder.villageToVillage("o", VILLAGE_B, VILLAGE_A,
                List.of(OrderLine.of("bread", 2)), Set.of("east/sand"), Set.of(), 20, 4, T0, S);
        assertTrue(completedCod.applyVirtualDelivery("p", T0 + 1).accepted());
        String codJson = FreightStateCodec.toJson(completedCod);
        assertFalse(codJson.contains("shippedAtMillis"));
        FreightOrder restoredCod = FreightStateCodec.fromJsonOrder(codJson);
        assertTrue(restoredCod.shippedAtMillis().isEmpty());
        assertTrue(restoredCod.lockedOrganizationId().isEmpty());
        assertTrue(restoredCod.weightSnapshotBasisPoints().isEmpty());
        assertNotNull(restoredCod.policy().orElse(null));
    }
}

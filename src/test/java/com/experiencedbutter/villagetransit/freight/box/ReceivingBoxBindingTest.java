package com.experiencedbutter.villagetransit.freight.box;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReceivingBoxBindingTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 5_000_000L;
    private static final long QUARANTINE = S.addressQuarantineMillis();
    private static final TradeEntityRef VILLAGE = TradeEntityRef.village("village-green");
    private static final TradeEntityRef ORG = TradeEntityRef.organization("org-gold");
    private static final BindingTarget VILLAGE_TARGET =
            BindingTarget.connected("station-v", VILLAGE, AddressRegistry.Mode.VILLAGE);
    private static final BindingTarget ORG_TARGET =
            BindingTarget.connected("station-o", ORG, AddressRegistry.Mode.ORGANIZATION);

    private static BindingTargetResolver resolverFor(BindingTarget... targets) {
        Map<String, BindingTarget> byStation = new HashMap<>();
        for (BindingTarget target : targets) {
            byStation.put(target.stationId(), target);
        }
        return stationId -> Optional.ofNullable(byStation.get(stationId));
    }

    private static ReceivingBox activeVillageBox(AddressRegistry registry) {
        ReceivingBox box = new ReceivingBox("box-1", T0);
        BoxResult result = box.bindMarket("North", "depot", resolverFor(VILLAGE_TARGET), "station-v", T0, S,
                registry);
        assertTrue(result.accepted(), result.reason());
        return box;
    }

    @Test
    void bindingTargetEnforcesModeOwnerConsistencyAndTrimsStationId() {
        BindingTarget target = new BindingTarget("  station-1  ", VILLAGE, AddressRegistry.Mode.VILLAGE, true);
        assertEquals("station-1", target.stationId());
        assertTrue(target.connected());
        assertEquals(VILLAGE, target.owner());
        assertEquals(AddressRegistry.Mode.VILLAGE, target.mode());
        assertFalse(target.withConnected(false).connected());

        assertEquals(AddressRegistry.Mode.VILLAGE, BindingTarget.modeOf(VILLAGE));
        assertEquals(AddressRegistry.Mode.ORGANIZATION, BindingTarget.modeOf(ORG));
        assertFalse(BindingTarget.disconnected("s", VILLAGE, AddressRegistry.Mode.VILLAGE).connected());

        assertThrows(IllegalArgumentException.class,
                () -> BindingTarget.connected("s", VILLAGE, AddressRegistry.Mode.ORGANIZATION));
        assertThrows(IllegalArgumentException.class,
                () -> BindingTarget.connected("s", ORG, AddressRegistry.Mode.VILLAGE));
        assertThrows(IllegalArgumentException.class,
                () -> BindingTarget.connected("  ", VILLAGE, AddressRegistry.Mode.VILLAGE));
        assertThrows(NullPointerException.class,
                () -> BindingTarget.connected("s", null, AddressRegistry.Mode.VILLAGE));
        assertThrows(NullPointerException.class,
                () -> BindingTarget.connected("s", VILLAGE, null));
    }

    @Test
    void activationRequiresSelectedMarketAndValidArguments() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = new ReceivingBox("box-1", T0);

        BoxResult noMarket = box.activate(resolverFor(VILLAGE_TARGET), "station-v", T0, S, registry);
        assertFalse(noMarket.accepted());
        assertEquals("market_not_selected", noMarket.reason());
        assertEquals(BoxStatus.UNBOUND, box.status());
        assertTrue(box.mode().isEmpty());
        assertTrue(box.owner().isEmpty());
        assertTrue(box.stationId().isEmpty());
        assertTrue(box.fullAddress().isEmpty());
        assertTrue(registry.snapshot().isEmpty());

        // Selecting the market only binds the prefix; the box stays UNBOUND until activation.
        BoxResult selected = box.selectMarket("North", "depot");
        assertTrue(selected.accepted());
        assertEquals(BoxStatus.UNBOUND, box.status());
        assertEquals("north", box.marketName().orElseThrow());
        assertEquals("depot", box.suffix().orElseThrow());
        assertEquals("north/depot", box.fullAddress().orElseThrow());
        assertTrue(registry.snapshot().isEmpty());

        assertEquals("invalid_request",
                box.activate(null, "station-v", T0, S, registry).reason());
        assertEquals("invalid_request",
                box.activate(resolverFor(VILLAGE_TARGET), "  ", T0, S, registry).reason());
        assertEquals("invalid_request",
                box.activate(resolverFor(VILLAGE_TARGET), "station-v", T0, S, null).reason());
        assertEquals(BoxStatus.UNBOUND, box.status());
        assertTrue(registry.snapshot().isEmpty());
    }

    @Test
    void invalidDisconnectedOrThrowingTargetLeavesBoxUnbound() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = new ReceivingBox("box-1", T0);

        // Unknown target: one-shot binding rolls back the pending market selection.
        BoxResult noTarget = box.bindMarket("North", "depot", id -> id.equals("north"),
                stationId -> Optional.empty(), "station-v", T0, S, registry);
        assertFalse(noTarget.accepted());
        assertEquals("target_not_found", noTarget.reason());
        assertEquals(BoxStatus.UNBOUND, box.status());
        assertTrue(box.marketName().isEmpty());
        assertTrue(box.fullAddress().isEmpty());
        assertTrue(registry.snapshot().isEmpty());

        // Resolved but disconnected target.
        BoxResult disconnected = box.bindMarket("North", "depot", null,
                stationId -> Optional.of(VILLAGE_TARGET.withConnected(false)), "station-v", T0, S, registry);
        assertFalse(disconnected.accepted());
        assertEquals("target_disconnected", disconnected.reason());
        assertEquals(BoxStatus.UNBOUND, box.status());
        assertTrue(box.marketName().isEmpty());
        assertTrue(registry.snapshot().isEmpty());

        // Resolver exception is contained and changes nothing.
        BoxResult thrown = box.bindMarket("North", "depot", null, stationId -> {
            throw new IllegalStateException("world unloaded");
        }, "station-v", T0, S, registry);
        assertFalse(thrown.accepted());
        assertEquals("resolver_error", thrown.reason());
        assertEquals(BoxStatus.UNBOUND, box.status());
        assertTrue(box.marketName().isEmpty());
        assertTrue(registry.snapshot().isEmpty());

        // Two-step path keeps the pending market after a failed activation, so a retry only needs the target.
        assertTrue(box.selectMarket("North", "depot").accepted());
        BoxResult failed = box.activate(stationId -> Optional.of(VILLAGE_TARGET.withConnected(false)),
                "station-v", T0, S, registry);
        assertFalse(failed.accepted());
        assertEquals("target_disconnected", failed.reason());
        assertEquals(BoxStatus.UNBOUND, box.status());
        assertEquals("north/depot", box.fullAddress().orElseThrow());
        assertTrue(box.mode().isEmpty());
        assertTrue(registry.snapshot().isEmpty());

        BoxResult retried = box.activate(resolverFor(VILLAGE_TARGET), "station-v", T0 + 1, S, registry);
        assertTrue(retried.accepted(), retried.reason());
        assertEquals(BoxStatus.ACTIVE, box.status());
        assertEquals("north/depot", retried.fullAddress());
        assertTrue(registry.canReceive("north/depot"));
    }

    @Test
    void marketMustExistAndNamesAreNormalizedAndValidated() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = new ReceivingBox("box-1", T0);

        BoxResult unknownMarket = box.bindMarket("North", "depot", id -> false,
                resolverFor(VILLAGE_TARGET), "station-v", T0, S, registry);
        assertFalse(unknownMarket.accepted());
        assertEquals("market_not_found", unknownMarket.reason());
        assertEquals(BoxStatus.UNBOUND, box.status());
        assertTrue(box.marketName().isEmpty());
        assertTrue(registry.snapshot().isEmpty());

        assertEquals("invalid_market", box.bindMarket("   ", "depot", null, resolverFor(VILLAGE_TARGET),
                "station-v", T0, S, registry).reason());
        assertEquals("invalid_market", box.bindMarket("bad/market", "depot", null, resolverFor(VILLAGE_TARGET),
                "station-v", T0, S, registry).reason());
        assertEquals("invalid_suffix", box.bindMarket("North", "  ", null, resolverFor(VILLAGE_TARGET),
                "station-v", T0, S, registry).reason());
        assertEquals("invalid_suffix", box.bindMarket("North", "bad/suffix", null, resolverFor(VILLAGE_TARGET),
                "station-v", T0, S, registry).reason());
        assertEquals(BoxStatus.UNBOUND, box.status());
        assertTrue(registry.snapshot().isEmpty());

        AtomicReference<String> seenMarket = new AtomicReference<>();
        BoxResult bound = box.bindMarket(" North ", " Green   Depot ", id -> {
            seenMarket.set(id);
            return id.equals("north");
        }, resolverFor(VILLAGE_TARGET), "station-v", T0, S, registry);
        assertTrue(bound.accepted(), bound.reason());
        assertEquals("north", seenMarket.get());
        assertEquals("north", box.marketName().orElseThrow());
        assertEquals("green depot", box.suffix().orElseThrow());
        assertEquals("north/green depot", box.fullAddress().orElseThrow());
    }

    @Test
    void marketPrefixLockedAfterSelectionButPendingSuffixCanBeUpdated() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = new ReceivingBox("box-prefix", T0);

        assertTrue(box.selectMarket("North", "first").accepted());
        assertEquals(BoxStatus.UNBOUND, box.status());
        assertEquals("north/first", box.fullAddress().orElseThrow());
        assertTrue(registry.snapshot().isEmpty());

        BoxResult switchedMarket = box.selectMarket("South", "second");
        assertFalse(switchedMarket.accepted());
        assertEquals("market_locked", switchedMarket.reason());
        assertEquals("north/first", box.fullAddress().orElseThrow());

        // Same normalized market: only the suffix is edited while still UNBOUND.
        assertTrue(box.selectMarket("NORTH", "second").accepted());
        assertEquals("north/second", box.fullAddress().orElseThrow());
        assertEquals("second", box.suffix().orElseThrow());
        assertTrue(registry.snapshot().isEmpty());

        assertTrue(box.activate(resolverFor(VILLAGE_TARGET), "station-v", T0, S, registry).accepted());
        assertEquals("north/second", box.fullAddress().orElseThrow());
        assertTrue(registry.canReceive("north/second"));

        // Once active neither step can run again.
        assertEquals("invalid_state", box.selectMarket("North", "third").reason());
        assertEquals("invalid_state",
                box.activate(resolverFor(VILLAGE_TARGET), "station-v", T0 + 1, S, registry).reason());
        assertEquals("north/second", box.fullAddress().orElseThrow());
    }

    @Test
    void firstValidBindingActivatesAndLocksModeOwnerStationAndAddress() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = new ReceivingBox("box-1", T0);

        BoxResult result = box.bindMarket("North", "depot", resolverFor(VILLAGE_TARGET), "station-v", T0, S,
                registry);
        assertTrue(result.accepted(), result.reason());
        assertEquals("", result.reason());
        assertEquals(BoxStatus.ACTIVE, box.status());
        assertEquals(BoxStatus.ACTIVE, result.status());
        assertTrue(box.isActive());
        assertTrue(box.isBound());
        assertEquals(AddressRegistry.Mode.VILLAGE, box.mode().orElseThrow());
        assertEquals(VILLAGE, box.owner().orElseThrow());
        assertEquals("station-v", box.stationId().orElseThrow());
        assertEquals("north/depot", box.fullAddress().orElseThrow());
        assertEquals("north", box.marketName().orElseThrow());
        assertEquals("depot", box.suffix().orElseThrow());
        assertEquals(0L, box.quarantineUntilMillis());
        assertEquals(T0, box.createdAtMillis());

        AddressRegistry.Binding binding = registry.find("North/Depot").orElseThrow();
        assertEquals(AddressRegistry.State.ACTIVE, binding.state());
        assertEquals(AddressRegistry.Mode.VILLAGE, binding.mode());
        assertEquals(VILLAGE, binding.owner());
        assertEquals("station-v", binding.stationId());
        assertEquals("north/depot", binding.fullAddress());
        assertTrue(registry.canReceive(" NORTH / DEPOT "));

        // The registry keeps the address unique across boxes.
        ReceivingBox other = new ReceivingBox("box-2", T0);
        BoxResult duplicate = other.bindMarket("North", "DEPOT", resolverFor(VILLAGE_TARGET), "station-v", T0 + 1,
                S, registry);
        assertFalse(duplicate.accepted());
        assertEquals("address_in_use", duplicate.reason());
        assertEquals(BoxStatus.UNBOUND, other.status());
    }

    @Test
    void organizationBindingLocksOrganizationModeAndOwner() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = new ReceivingBox("box-org", T0);
        BoxResult result = box.bindMarket("North", "org-depot", resolverFor(ORG_TARGET), "station-o", T0, S,
                registry);
        assertTrue(result.accepted(), result.reason());
        assertEquals(BoxStatus.ACTIVE, box.status());
        assertEquals(AddressRegistry.Mode.ORGANIZATION, box.mode().orElseThrow());
        assertEquals(ORG, box.owner().orElseThrow());
        assertEquals("station-o", box.stationId().orElseThrow());
        AddressRegistry.Binding binding = registry.find("north/org-depot").orElseThrow();
        assertEquals(AddressRegistry.Mode.ORGANIZATION, binding.mode());
        assertEquals(ORG, binding.owner());

        // Same station id, but the target now resolves to a village: mode is locked.
        BoxResult switchToVillage = box.rebindMode(
                BindingTarget.connected("station-o", VILLAGE, AddressRegistry.Mode.VILLAGE), T0 + 10, S, registry);
        assertFalse(switchToVillage.accepted());
        assertEquals("mode_locked", switchToVillage.reason());
        assertEquals(BoxStatus.ACTIVE, box.status());
        assertEquals(AddressRegistry.Mode.ORGANIZATION, box.mode().orElseThrow());
        assertEquals(ORG, box.owner().orElseThrow());
        assertEquals("north/org-depot", box.fullAddress().orElseThrow());
    }

    @Test
    void addressConflictOrQuarantineRejectsBinding() {
        AddressRegistry registry = new AddressRegistry();
        assertTrue(registry.bind("North", "depot", ORG, AddressRegistry.Mode.ORGANIZATION, "other-station", T0, S)
                .accepted());

        ReceivingBox box = new ReceivingBox("box-1", T0);
        BoxResult clash = box.bindMarket("North", "depot", resolverFor(VILLAGE_TARGET), "station-v", T0, S,
                registry);
        assertFalse(clash.accepted());
        assertEquals("address_in_use", clash.reason());
        assertEquals(BoxStatus.UNBOUND, box.status());
        assertTrue(box.marketName().isEmpty());
        assertTrue(box.mode().isEmpty());
        assertTrue(box.fullAddress().isEmpty());
        assertEquals(ORG, registry.find("north/depot").orElseThrow().owner());
        assertEquals("other-station", registry.find("north/depot").orElseThrow().stationId());

        // Same market, free suffix: a fresh binding succeeds.
        BoxResult retried = box.bindMarket("North", "depot-2", resolverFor(VILLAGE_TARGET), "station-v", T0 + 1,
                S, registry);
        assertTrue(retried.accepted(), retried.reason());
        assertEquals("north/depot-2", box.fullAddress().orElseThrow());

        // A quarantined address blocks binding until the quarantine window elapses.
        AddressRegistry otherRegistry = new AddressRegistry();
        assertTrue(otherRegistry.bind("North", "old", VILLAGE, AddressRegistry.Mode.VILLAGE, "s1", T0, S)
                .accepted());
        assertTrue(otherRegistry.remove("North/old", T0 + 10, S).accepted());
        long until = T0 + 10 + QUARANTINE;
        ReceivingBox box2 = new ReceivingBox("box-2", T0);
        BoxResult quarantined = box2.bindMarket("North", "old", resolverFor(VILLAGE_TARGET), "station-v", until - 1,
                S, otherRegistry);
        assertFalse(quarantined.accepted());
        assertEquals("address_quarantine", quarantined.reason());
        assertEquals(BoxStatus.UNBOUND, box2.status());
        assertTrue(box2.fullAddress().isEmpty());
        assertEquals(AddressRegistry.State.QUARANTINE,
                otherRegistry.find("North/old").orElseThrow().state());

        BoxResult afterExpiry = box2.bindMarket("North", "old", resolverFor(VILLAGE_TARGET), "station-v", until, S,
                otherRegistry);
        assertTrue(afterExpiry.accepted(), afterExpiry.reason());
        assertEquals(BoxStatus.ACTIVE, box2.status());
        assertEquals("north/old", box2.fullAddress().orElseThrow());
    }

    @Test
    void modeLockRejectsModeOwnerStationAndDisconnectedChanges() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = activeVillageBox(registry);

        // Same station id, different mode: rejected with mode_locked, nothing changes.
        BoxResult modeSwitch = box.rebindMode(
                BindingTarget.connected("station-v", ORG, AddressRegistry.Mode.ORGANIZATION), T0 + 10, S, registry);
        assertFalse(modeSwitch.accepted());
        assertEquals("mode_locked", modeSwitch.reason());
        assertEquals(BoxStatus.ACTIVE, box.status());
        assertEquals(AddressRegistry.Mode.VILLAGE, box.mode().orElseThrow());
        assertEquals(VILLAGE, box.owner().orElseThrow());
        assertEquals("station-v", box.stationId().orElseThrow());
        assertEquals("north/depot", box.fullAddress().orElseThrow());
        AddressRegistry.Binding binding = registry.find("north/depot").orElseThrow();
        assertEquals(AddressRegistry.Mode.VILLAGE, binding.mode());
        assertEquals("station-v", binding.stationId());

        // Resolver-based overload rejects the mode switch the same way.
        BoxResult viaResolver = box.rebindMode(
                stationId -> Optional.of(BindingTarget.connected("station-v", ORG,
                        AddressRegistry.Mode.ORGANIZATION)), "station-v", T0 + 11, S, registry);
        assertFalse(viaResolver.accepted());
        assertEquals("mode_locked", viaResolver.reason());
        assertEquals(BoxStatus.ACTIVE, box.status());

        // Same mode but a different owner.
        BoxResult otherOwner = box.rebindMode(
                BindingTarget.connected("station-v", TradeEntityRef.village("village-other"),
                        AddressRegistry.Mode.VILLAGE), T0 + 12, S, registry);
        assertFalse(otherOwner.accepted());
        assertEquals("owner_locked", otherOwner.reason());
        assertEquals(VILLAGE, box.owner().orElseThrow());

        // Same mode and owner but a different station.
        BoxResult otherStation = box.rebindMode(
                BindingTarget.connected("station-v2", VILLAGE, AddressRegistry.Mode.VILLAGE), T0 + 13, S, registry);
        assertFalse(otherStation.accepted());
        assertEquals("station_locked", otherStation.reason());
        assertEquals("station-v", box.stationId().orElseThrow());

        // Same locked target but disconnected: not a rebind, use onStationDisconnected.
        BoxResult disconnected = box.rebindMode(VILLAGE_TARGET.withConnected(false), T0 + 14, S, registry);
        assertFalse(disconnected.accepted());
        assertEquals("target_disconnected", disconnected.reason());
        assertEquals(BoxStatus.ACTIVE, box.status());

        // Same connected target is an accepted no-op.
        BoxResult same = box.rebindMode(resolverFor(VILLAGE_TARGET), "station-v", T0 + 15, S, registry);
        assertTrue(same.accepted(), same.reason());
        assertEquals(BoxStatus.ACTIVE, box.status());
        assertEquals("north/depot", box.fullAddress().orElseThrow());
        assertEquals(T0, registry.find("north/depot").orElseThrow().updatedAtMillis());

        // activate() cannot be reused once the box is bound.
        assertEquals("invalid_state",
                box.activate(resolverFor(VILLAGE_TARGET), "station-v", T0 + 16, S, registry).reason());
    }

    @Test
    void disconnectSuspendsKeepsReservationAndBlocksReceive() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = activeVillageBox(registry);
        AtomicInteger settlementCalls = new AtomicInteger();

        BoxResult suspended = box.onStationDisconnected(T0 + 100, registry);
        assertTrue(suspended.accepted(), suspended.reason());
        assertEquals(BoxStatus.SUSPENDED, box.status());
        assertEquals(BoxStatus.SUSPENDED, suspended.status());
        assertFalse(box.isActive());
        assertTrue(box.isBound());
        assertFalse(box.status().canReceive());
        assertEquals("north/depot", box.fullAddress().orElseThrow());
        assertEquals(0L, box.quarantineUntilMillis());
        assertEquals(AddressRegistry.State.SUSPENDED, registry.find("north/depot").orElseThrow().state());
        assertFalse(registry.canReceive("north/depot"));

        // The suspended address stays reserved: another box cannot take it.
        ReceivingBox other = new ReceivingBox("box-2", T0);
        BoxResult stolen = other.bindMarket("North", "depot", resolverFor(VILLAGE_TARGET), "station-v", T0 + 110,
                S, registry);
        assertFalse(stolen.accepted());
        assertEquals("address_in_use", stolen.reason());
        assertEquals(BoxStatus.UNBOUND, other.status());

        // Suspended box: no receiving, no settlement callback, no auto output.
        ReceiveResult rejected = box.receivePackage("p1", "o1", "north/depot", false, T0 + 120,
                (pid, oid, virtual) -> {
                    settlementCalls.incrementAndGet();
                    return SettlementOutcome.success();
                });
        assertFalse(rejected.accepted());
        assertEquals("box_suspended", rejected.reason());
        assertFalse(rejected.settlementAttempted());
        assertEquals(0, settlementCalls.get());
        assertTrue(box.autoOutputMatched().isEmpty());
        assertTrue(box.takeMatched().isEmpty());
        assertEquals(0, box.storedCount());

        // Repeating the disconnect is idempotent.
        assertTrue(box.onStationDisconnected(T0 + 130, registry).accepted());
        assertEquals(BoxStatus.SUSPENDED, box.status());

        // Reconnect resumes the box and the address.
        BoxResult resumed = box.onStationReconnected(T0 + 200, registry);
        assertTrue(resumed.accepted(), resumed.reason());
        assertEquals(BoxStatus.ACTIVE, box.status());
        assertEquals(AddressRegistry.State.ACTIVE, registry.find("north/depot").orElseThrow().state());
        assertTrue(registry.canReceive("North/Depot"));

        ReceiveResult received = box.receivePackage("p1", "o1", "north/depot", false, T0 + 210,
                (pid, oid, virtual) -> {
                    settlementCalls.incrementAndGet();
                    return SettlementOutcome.success();
                });
        assertTrue(received.accepted());
        assertTrue(received.settled());
        assertEquals(1, settlementCalls.get());

        // Reconnect while active is idempotent.
        assertTrue(box.onStationReconnected(T0 + 220, registry).accepted());
        assertEquals(BoxStatus.ACTIVE, box.status());
    }

    @Test
    void suspendedBoxCannotRenameAndRebindModeResumesOnlyWhenConnected() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = activeVillageBox(registry);
        assertTrue(box.onStationDisconnected(T0 + 10, registry).accepted());

        BoxResult renameWhileSuspended = box.renameSuffix("new", T0 + 20, S, registry);
        assertFalse(renameWhileSuspended.accepted());
        assertEquals("invalid_state", renameWhileSuspended.reason());
        assertEquals("north/depot", box.fullAddress().orElseThrow());
        assertEquals("depot", box.suffix().orElseThrow());
        assertEquals(BoxStatus.SUSPENDED, box.status());

        // A disconnected target does not resume a suspended box.
        BoxResult disconnectedRebind = box.rebindMode(VILLAGE_TARGET.withConnected(false), T0 + 30, S, registry);
        assertFalse(disconnectedRebind.accepted());
        assertEquals("target_disconnected", disconnectedRebind.reason());
        assertEquals(BoxStatus.SUSPENDED, box.status());
        assertEquals(AddressRegistry.State.SUSPENDED, registry.find("north/depot").orElseThrow().state());

        // A connected target for the same locked station/owner/mode resumes the box.
        BoxResult connectedRebind = box.rebindMode(resolverFor(VILLAGE_TARGET), "station-v", T0 + 40, S, registry);
        assertTrue(connectedRebind.accepted(), connectedRebind.reason());
        assertEquals(BoxStatus.ACTIVE, box.status());
        assertEquals(AddressRegistry.State.ACTIVE, registry.find("north/depot").orElseThrow().state());
        assertTrue(registry.canReceive("north/depot"));
    }

    @Test
    void unboundBoxRejectsStateOperations() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = new ReceivingBox("box-1", T0);

        assertEquals("invalid_state", box.onStationDisconnected(T0, registry).reason());
        assertEquals("invalid_state", box.onStationReconnected(T0, registry).reason());
        assertEquals("invalid_state", box.renameSuffix("x", T0, S, registry).reason());
        assertEquals("invalid_state", box.remove(T0, S, registry).reason());
        assertEquals("invalid_state", box.onMarketRemoved(registry).reason());
        assertEquals("invalid_state", box.rebindMode(VILLAGE_TARGET, T0, S, registry).reason());
        assertEquals("invalid_state", box.rebindMode(resolverFor(VILLAGE_TARGET), "station-v", T0, S, registry)
                .reason());
        assertEquals(BoxStatus.UNBOUND, box.status());
        assertTrue(registry.snapshot().isEmpty());
        assertTrue(box.snapshot().storedPackages().isEmpty());
        assertEquals(BoxStatus.UNBOUND, box.snapshot().status());
        assertEquals(null, box.snapshot().fullAddress());
    }

    @Test
    void renameSuffixQuarantinesOldAddressAndKeepsOldOnCollision() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = activeVillageBox(registry);
        ReceivingBox other = new ReceivingBox("box-2", T0);
        assertTrue(other.bindMarket("North", "taken", resolverFor(VILLAGE_TARGET), "station-v", T0 + 1, S, registry)
                .accepted());

        // Collision with an existing suffix in the same market: old address stays in place.
        BoxResult collision = box.renameSuffix("TAKEN", T0 + 100, S, registry);
        assertFalse(collision.accepted());
        assertEquals("address_in_use", collision.reason());
        assertEquals("north/depot", box.fullAddress().orElseThrow());
        assertEquals("depot", box.suffix().orElseThrow());
        assertEquals(BoxStatus.ACTIVE, box.status());
        assertEquals(AddressRegistry.State.ACTIVE, registry.find("north/depot").orElseThrow().state());
        assertTrue(registry.canReceive("north/depot"));

        // Invalid suffix is rejected and changes nothing.
        BoxResult invalid = box.renameSuffix("bad/suffix", T0 + 101, S, registry);
        assertFalse(invalid.accepted());
        assertEquals("invalid_address", invalid.reason());
        assertEquals("north/depot", box.fullAddress().orElseThrow());

        // Valid rename: new address active, old address quarantined for 24h.
        BoxResult renamed = box.renameSuffix("Main Gate", T0 + 200, S, registry);
        assertTrue(renamed.accepted(), renamed.reason());
        assertEquals("north/main gate", box.fullAddress().orElseThrow());
        assertEquals("north/main gate", renamed.fullAddress());
        assertEquals("main gate", box.suffix().orElseThrow());
        assertEquals("north", box.marketName().orElseThrow());
        assertEquals(BoxStatus.ACTIVE, box.status());
        assertEquals(AddressRegistry.Mode.VILLAGE, box.mode().orElseThrow());
        assertEquals(VILLAGE, box.owner().orElseThrow());
        assertEquals("station-v", box.stationId().orElseThrow());

        AddressRegistry.Binding newBinding = registry.find("north/main gate").orElseThrow();
        assertEquals(AddressRegistry.State.ACTIVE, newBinding.state());
        assertEquals(VILLAGE, newBinding.owner());
        assertEquals("north/main gate", newBinding.fullAddress());

        long until = T0 + 200 + QUARANTINE;
        AddressRegistry.Binding oldBinding = registry.find("north/depot").orElseThrow();
        assertEquals(AddressRegistry.State.QUARANTINE, oldBinding.state());
        assertEquals(until, oldBinding.quarantineUntilMillis());
        assertFalse(registry.canReceive("north/depot"));
        assertTrue(registry.canReceive("north/main gate"));

        // Old address cannot be bound by another box during quarantine.
        ReceivingBox third = new ReceivingBox("box-3", T0);
        BoxResult oldBlocked = third.bindMarket("North", "depot", resolverFor(VILLAGE_TARGET), "station-v",
                until - 1, S, registry);
        assertFalse(oldBlocked.accepted());
        assertEquals("address_quarantine", oldBlocked.reason());
        assertEquals(BoxStatus.UNBOUND, third.status());

        // Once quarantine expires the old suffix becomes first-come-first-served again.
        BoxResult oldReused = third.bindMarket("North", "depot", resolverFor(VILLAGE_TARGET), "station-v", until,
                S, registry);
        assertTrue(oldReused.accepted(), oldReused.reason());
        assertEquals("north/depot", third.fullAddress().orElseThrow());
        // The renamed box still owns its new address.
        assertEquals("north/main gate", box.fullAddress().orElseThrow());
        assertEquals(AddressRegistry.State.ACTIVE, registry.find("north/main gate").orElseThrow().state());
    }

    @Test
    void removeQuarantinesAddressPermanentlyDisablesBoxAndAllowsRebindAfter24h() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = activeVillageBox(registry);
        // Removal also works from SUSPENDED.
        assertTrue(box.onStationDisconnected(T0 + 50, registry).accepted());
        long removeAt = T0 + 100;
        BoxResult removed = box.remove(removeAt, S, registry);
        assertTrue(removed.accepted(), removed.reason());
        assertEquals(BoxStatus.QUARANTINE, box.status());
        assertEquals(BoxStatus.QUARANTINE, removed.status());
        long until = removeAt + QUARANTINE;
        assertEquals(until, box.quarantineUntilMillis());
        assertEquals(until, removed.quarantineUntilMillis());

        // Mode / suffix / address are retained as history.
        assertEquals(AddressRegistry.Mode.VILLAGE, box.mode().orElseThrow());
        assertEquals(VILLAGE, box.owner().orElseThrow());
        assertEquals("station-v", box.stationId().orElseThrow());
        assertEquals("north", box.marketName().orElseThrow());
        assertEquals("depot", box.suffix().orElseThrow());
        assertEquals("north/depot", box.fullAddress().orElseThrow());

        AddressRegistry.Binding binding = registry.find("north/depot").orElseThrow();
        assertEquals(AddressRegistry.State.QUARANTINE, binding.state());
        assertEquals(until, binding.quarantineUntilMillis());
        assertFalse(registry.canReceive("north/depot"));

        // A removed box can never receive, rename, rebind or bind again.
        ReceiveResult receive = box.receivePackage("p", "o", "north/depot", false, removeAt + 1,
                (pid, oid, virtual) -> SettlementOutcome.success());
        assertFalse(receive.accepted());
        assertEquals("invalid_state", receive.reason());
        assertTrue(box.autoOutputMatched().isEmpty());
        assertEquals("invalid_state", box.renameSuffix("new", removeAt + 2, S, registry).reason());
        assertEquals("invalid_state", box.onStationDisconnected(removeAt + 3, registry).reason());
        assertEquals("invalid_state", box.onStationReconnected(removeAt + 4, registry).reason());
        assertEquals("invalid_state", box.rebindMode(VILLAGE_TARGET, removeAt + 5, S, registry).reason());
        assertEquals("invalid_state", box.selectMarket("North", "x").reason());
        assertEquals("invalid_state", box.activate(resolverFor(VILLAGE_TARGET), "station-v", removeAt + 6, S,
                registry).reason());

        // remove is idempotent and keeps the original quarantine timestamp.
        BoxResult again = box.remove(removeAt + 10, S, registry);
        assertTrue(again.accepted());
        assertEquals(until, box.quarantineUntilMillis());
        assertEquals(until, registry.find("north/depot").orElseThrow().quarantineUntilMillis());

        // Nobody can bind the address during quarantine.
        ReceivingBox other = new ReceivingBox("box-2", T0);
        BoxResult blocked = other.bindMarket("North", "depot", resolverFor(VILLAGE_TARGET), "station-v", until - 1,
                S, registry);
        assertFalse(blocked.accepted());
        assertEquals("address_quarantine", blocked.reason());
        assertEquals(BoxStatus.UNBOUND, other.status());

        // After 24h a brand-new box may bind the address; switching mode requires exactly this:
        // remove the old box, wait out quarantine, place a new box.
        BoxResult rebound = other.bindMarket("North", "depot", resolverFor(ORG_TARGET), "station-o", until, S,
                registry);
        assertTrue(rebound.accepted(), rebound.reason());
        assertEquals(BoxStatus.ACTIVE, other.status());
        assertEquals(AddressRegistry.Mode.ORGANIZATION, other.mode().orElseThrow());
        assertEquals(ORG, other.owner().orElseThrow());
        assertEquals(ORG, registry.find("north/depot").orElseThrow().owner());
    }

    @Test
    void marketRemovalQuarantinesBoxAndBlocksAddress() {
        AddressRegistry registry = new AddressRegistry();
        ReceivingBox box = activeVillageBox(registry);

        // Before the registry applies the market deletion, the box refuses to desync.
        BoxResult tooEarly = box.onMarketRemoved(registry);
        assertFalse(tooEarly.accepted());
        assertEquals("address_not_quarantined", tooEarly.reason());
        assertEquals(BoxStatus.ACTIVE, box.status());

        long at = T0 + 500;
        assertEquals(1, registry.removeMarket("North", at, S));
        BoxResult synced = box.onMarketRemoved(registry);
        assertTrue(synced.accepted(), synced.reason());
        assertEquals(BoxStatus.QUARANTINE, box.status());
        assertEquals(at + QUARANTINE, box.quarantineUntilMillis());
        assertEquals("north/depot", box.fullAddress().orElseThrow());
        assertEquals(AddressRegistry.Mode.VILLAGE, box.mode().orElseThrow());

        ReceiveResult receive = box.receivePackage("p", "o", "north/depot", false, at + 1,
                (pid, oid, virtual) -> SettlementOutcome.success());
        assertFalse(receive.accepted());
        assertEquals("invalid_state", receive.reason());
        assertTrue(box.autoOutputMatched().isEmpty());

        // Idempotent sync keeps the timestamp.
        assertTrue(box.onMarketRemoved(registry).accepted());
        assertEquals(at + QUARANTINE, box.quarantineUntilMillis());

        // Another box cannot bind the address until the market-removal quarantine expires.
        ReceivingBox other = new ReceivingBox("box-2", T0);
        BoxResult blocked = other.bindMarket("North", "depot", resolverFor(VILLAGE_TARGET), "station-v",
                at + QUARANTINE - 1, S, registry);
        assertFalse(blocked.accepted());
        assertEquals("address_quarantine", blocked.reason());
        BoxResult after = other.bindMarket("North", "depot", resolverFor(VILLAGE_TARGET), "station-v",
                at + QUARANTINE, S, registry);
        assertTrue(after.accepted(), after.reason());
        assertEquals(BoxStatus.ACTIVE, other.status());
    }
}

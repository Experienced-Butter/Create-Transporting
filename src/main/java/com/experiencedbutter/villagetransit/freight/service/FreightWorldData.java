package com.experiencedbutter.villagetransit.freight.service;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.freight.FreightPackage;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.OrderSettlement;
import com.experiencedbutter.villagetransit.freight.box.PackageSettlement;
import com.experiencedbutter.villagetransit.freight.box.SettlementOutcome;
import com.experiencedbutter.villagetransit.freight.engine.ActionRecord;
import com.experiencedbutter.villagetransit.freight.engine.ActionStatus;
import com.experiencedbutter.villagetransit.freight.engine.CancelOutcome;
import com.experiencedbutter.villagetransit.freight.engine.EngineSnapshot;
import com.experiencedbutter.villagetransit.freight.engine.MarketAction;
import com.experiencedbutter.villagetransit.freight.engine.MarketCycleEngine;
import com.experiencedbutter.villagetransit.freight.engine.SubmissionReceipt;
import com.experiencedbutter.villagetransit.freight.engine.TickResult;
import com.experiencedbutter.villagetransit.freight.state.FreightState;
import com.experiencedbutter.villagetransit.freight.state.FreightStatePersistence;
import com.experiencedbutter.villagetransit.freight.state.MarketResult;
import com.experiencedbutter.villagetransit.freight.state.OrganizationResult;
import com.experiencedbutter.villagetransit.freight.state.StateResult;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Overworld {@link SavedData} owning the v0.4 freight domain state ({@link FreightState}),
 * its {@link MarketCycleEngine} and the {@link FreightActionHandler} that applies queued
 * market actions on the server main thread.
 *
 * <h2>Persistence</h2>
 * Stored under the overworld data name {@value #DATA_NAME}. The compound tag holds
 * {@code DataVersion} (currently {@value #DATA_VERSION}) and {@code State}, the JSON
 * produced by {@link FreightStatePersistence#toJson(FreightState)}. On load the settings
 * are taken from {@code VTConfig.get().freight} (falling back to
 * {@link FreightSettings#DEFAULTS} when the config is unavailable). A missing
 * {@code State} tag yields an empty state; unreadable JSON is logged with
 * {@code LOGGER.error} and also falls back to an empty state so a corrupt file can never
 * crash the server. Supported pending actions are saved and resubmitted on load;
 * terminal receipts and engine history are in-memory only.
 *
 * <h2>Clock and restart handling</h2>
 * The engine clock is the overworld game time
 * ({@code server.overworld().getGameTime()}), which is monotonic for the lifetime of a
 * world. A freshly created or loaded data object starts its engine at tick 0 and the
 * first {@link #tick(MinecraftServer)} (or the first {@link #submitAction} after the
 * data was obtained through {@link #get(MinecraftServer)}) advances the engine to the
 * server's current game tick in one forward jump. The engine rejects backwards ticks,
 * so if the supplied game tick is ever behind the engine clock (for example after a
 * world rollback while this data object is still alive) the engine clock is held at its
 * current value, a warning is logged once, and no exception is thrown.
 *
 * <h2>Per-tick work</h2>
 * {@link #tick(MinecraftServer)} drives {@link MarketCycleEngine#tick(long)} every server
 * tick and, every {@value #MAINTENANCE_INTERVAL_TICKS} ticks, drops expired address
 * quarantine tombstones ({@code state.addresses().purgeExpired(System.currentTimeMillis())}).
 * Automatic village order generation runs when the market cycle changes.
 *
 * <p>All access is expected on the server main thread. This class does not load chunks.</p>
 */
public final class FreightWorldData extends SavedData {

    /** DataStorage name under the overworld. */
    public static final String DATA_NAME = "create_village_transit_freight";
    /** Version stored in the {@code DataVersion} tag. */
    public static final int DATA_VERSION = 1;
    public static final String TAG_DATA_VERSION = "DataVersion";
    public static final String TAG_STATE = "State";
    public static final String TAG_STATE_COMPRESSED = "StateCompressed";
    private static final int INLINE_STATE_UTF8_LIMIT = 60_000;

    /** Maximum number of terminal action records kept by {@link #recentResults()}. */
    public static final int RECENT_RESULT_LIMIT = 64;
    /** Interval in game ticks between address quarantine cleanup passes. */
    public static final long MAINTENANCE_INTERVAL_TICKS = 20L;

    public static final SavedData.Factory<FreightWorldData> FACTORY =
            new SavedData.Factory<>(FreightWorldData::new, FreightWorldData::load);

    private final FreightSettings settings;
    private final FreightState state;
    private final FreightActionHandler handler;
    private final MarketCycleEngine engine;
    private final FreightPackageSettlementService settlementService;
    private final Deque<ActionRecord> recentResults = new ArrayDeque<>();

    private TickResult lastTickResult;
    private long lastMaintenanceGameTick = -MAINTENANCE_INTERVAL_TICKS;
    private long lastAutoGenerationCycle = -1L;
    private final Map<String, AutoVillage> autoVillages = new java.util.LinkedHashMap<>();

    /** Persisted automatic village order source (generated once per market cycle). */
    public record AutoVillage(String villageId, String profession, int population, String market,
                              String address, int perCycle) {
    }

    public java.util.Collection<AutoVillage> autoVillages() {
        return java.util.List.copyOf(autoVillages.values());
    }

    public void registerAutoVillage(AutoVillage config) {
        autoVillages.put(config.villageId(), config);
        markDirty();
    }

    public boolean removeAutoVillage(String villageId) {
        boolean removed = autoVillages.remove(villageId) != null;
        if (removed) {
            markDirty();
        }
        return removed;
    }

    /** Waybill waiting in the global queue until the next train stop at the seller's mailbox port. */
    public record PendingWaybill(String packageId, String orderId, String sellerAddress, String targetAddress) {
    }

    private final Map<String, PendingWaybill> pendingWaybills = new java.util.LinkedHashMap<>();
    private final Map<String, net.minecraft.core.BlockPos> mailboxBoxes = new java.util.LinkedHashMap<>();

    public void registerMailbox(String address, net.minecraft.core.BlockPos boxPos) {
        if (address == null || address.isBlank() || boxPos == null) return;
        net.minecraft.core.BlockPos previous = mailboxBoxes.put(address, boxPos.immutable());
        if (!boxPos.equals(previous)) markDirty();
    }

    public net.minecraft.core.BlockPos mailboxBox(String address) {
        return address == null ? null : mailboxBoxes.get(address);
    }

    public boolean isMailboxPort(net.minecraft.core.BlockPos portPos, String address) {
        net.minecraft.core.BlockPos pos = mailboxBox(address);
        return pos != null && pos.equals(portPos);
    }

    public java.util.Collection<PendingWaybill> pendingWaybills() {
        return java.util.List.copyOf(pendingWaybills.values());
    }

    public java.util.List<PendingWaybill> pendingWaybillsForSeller(String sellerAddress) {
        java.util.List<PendingWaybill> out = new java.util.ArrayList<>();
        for (PendingWaybill w : pendingWaybills.values()) {
            if (w.sellerAddress().equals(sellerAddress)) out.add(w);
        }
        return out;
    }

    public void addPendingWaybill(PendingWaybill waybill) {
        pendingWaybills.put(waybill.packageId(), waybill);
        markDirty();
    }

    public void removePendingWaybill(String packageId) {
        if (pendingWaybills.remove(packageId) != null) markDirty();
    }

    public void markPackageArrived(String packageId) {
        var pkg = state.packageById(packageId).orElse(null);
        if (pkg != null) {
            pkg.markArrivedAtDestination();
            markDirty();
        }
    }

    private boolean clockBackwardsWarned;
    /** Server the data was last obtained/ticked for; used to align the engine clock before submissions. */
    private MinecraftServer server;

    /** Used by the {@link SavedData.Factory} when no saved data exists yet. */
    public FreightWorldData() {
        this(currentFreightSettings(), new FreightState());
    }

    private FreightWorldData(FreightSettings settings, FreightState state) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.state = Objects.requireNonNull(state, "state");
        this.handler = new FreightActionHandler(state, System::currentTimeMillis, this::markDirty);
        this.engine = new MarketCycleEngine(settings, handler);
        this.engine.setCompletionListener(this::onActionCompleted);
        this.settlementService = new FreightPackageSettlementService(state, settings, System::currentTimeMillis);
    }

    // ------------------------------------------------------------------ access

    /** Gets (or creates and loads) the freight world data from the overworld DataStorage. */
    public static FreightWorldData get(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        FreightWorldData data = server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
        data.attachServer(server);
        return data;
    }

    /** Shared freight domain state (markets, organizations, orders, packages, addresses, names). */
    public FreightState state() {
        return state;
    }

    /** Freight settings snapshotted when this data object was created or loaded. */
    public FreightSettings settings() {
        return settings;
    }

    public FreightActionHandler handler() {
        return handler;
    }

    public MarketCycleEngine engine() {
        return engine;
    }

    public FreightPackageSettlementService settlementService() {
        return settlementService;
    }

    /** Marks the saved data dirty so the overworld saves it on the next save cycle. */
    public void markDirty() {
        setDirty();
    }

    // ------------------------------------------------------------------ tick

    /**
     * Server tick entry point; call once per server tick (see {@link FreightServerEvents}).
     * Advances the engine clock to the overworld game time, lets the engine apply due
     * queued actions, records the tick result and runs throttled maintenance.
     */
    public void tick(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        attachServer(server);
        long gameTick = server.overworld().getGameTime();
        long engineTick = engine.currentGameTick();
        if (gameTick < engineTick) {
            warnClockBackwards(gameTick, engineTick);
            gameTick = engineTick;
        } else {
            clockBackwardsWarned = false;
        }
    TickResult result = engine.tick(gameTick);
    lastTickResult = result;
    if (result.cycle() != lastAutoGenerationCycle) {
        lastAutoGenerationCycle = result.cycle();
        generateAutoVillageOrders(server, result.cycle());
    }
        if (result.didWork()) {
            markDirty();
        }
        runPeriodicMaintenance(gameTick);
    }

    /** Result of the most recent engine tick, or {@code null} before the first tick/alignment. */
    public TickResult lastTickResult() {
        return lastTickResult;
    }

    /** Optional view of {@link #lastTickResult()}. */
    public Optional<TickResult> lastTick() {
        return Optional.ofNullable(lastTickResult);
    }

    /**
     * Aligns the engine clock with the server's current game tick when needed. Used by
     * {@link #submitAction(MarketAction)} so the first submission after a restart or load
     * is queued against the real game tick rather than the engine's initial tick 0.
     */
    private void ensureClock() {
        MinecraftServer currentServer = server;
        if (currentServer == null) {
            return;
        }
        long gameTick = currentServer.overworld().getGameTime();
        long engineTick = engine.currentGameTick();
        if (gameTick < engineTick) {
            warnClockBackwards(gameTick, engineTick);
            return;
        }
        clockBackwardsWarned = false;
        if (gameTick > engineTick) {
            TickResult result = engine.tick(gameTick);
            lastTickResult = result;
            if (result.didWork()) {
                markDirty();
            }
            runPeriodicMaintenance(gameTick);
        }
    }

    private void attachServer(MinecraftServer server) {
        this.server = server;
    }

    private void warnClockBackwards(long gameTick, long engineTick) {
        if (!clockBackwardsWarned) {
            clockBackwardsWarned = true;
            CreateVillageTransit.LOGGER.warn(
                    "[freight] server game tick {} is behind the engine clock {}; holding the engine clock until the server catches up",
                    gameTick, engineTick);
        }
    }

    private void runPeriodicMaintenance(long gameTick) {
        if (gameTick - lastMaintenanceGameTick < MAINTENANCE_INTERVAL_TICKS) {
            return;
        }
        lastMaintenanceGameTick = gameTick;
        try {
            int purged = state.addresses().purgeExpired(System.currentTimeMillis());
            if (purged > 0) {
                markDirty();
            }
        } catch (RuntimeException e) {
            CreateVillageTransit.LOGGER.error("[freight] address quarantine cleanup failed", e);
        }
    }

    // ------------------------------------------------------------------ action queue

    /**
     * Submits an action to the cycle engine and returns its immediate PENDING receipt.
     * If this data has already been attached to a server, the engine clock is aligned to
     * the server's current game tick first (which may apply already-due actions) so the
     * target cycle is computed from the real tick.
     */
    public SubmissionReceipt submitAction(MarketAction action) {
        Objects.requireNonNull(action, "action");
        ensureClock();
        return engine.submit(action);
    }

    /** Like {@link #submitAction(MarketAction)} but explicitly attaches the server first. */
    public SubmissionReceipt submitAction(MinecraftServer server, MarketAction action) {
        Objects.requireNonNull(server, "server");
        Objects.requireNonNull(action, "action");
        attachServer(server);
        ensureClock();
        return engine.submit(action);
    }

    /** Status of one queued action, or empty when the id is unknown. */
    public Optional<ActionStatus> actionStatus(String actionId) {
        return engine.status(actionId);
    }

    /** Snapshot of one queued action, or empty when the id is unknown. */
    public Optional<ActionRecord> action(String actionId) {
        return engine.action(actionId);
    }

    /** PENDING actions in FIFO order. */
    public List<ActionRecord> pendingActions() {
        return engine.pendingActions();
    }

    public int pendingCount() {
        return engine.pendingCount();
    }

    /** Cancels a PENDING action; a successful cancellation also lands in {@link #recentResults()}. */
    public CancelOutcome cancelPending(String actionId) {
        return engine.cancelPending(actionId);
    }

    /** Engine clock/queue snapshot for GUIs and diagnostics. */
    public EngineSnapshot snapshot() {
        return engine.snapshot();
    }

    /** Terminal outcomes (oldest first, at most {@value #RECENT_RESULT_LIMIT}) since load. In-memory only. */
    public List<ActionRecord> recentResults() {
        return List.copyOf(recentResults);
    }

    /** Takes (and clears) the engine's terminal receipts not yet drained by a caller (e.g. a GUI). */
    public List<ActionRecord> drainCompletedResults() {
        return engine.drainCompletedResults();
    }

    private void onActionCompleted(ActionRecord record) {
        recentResults.addLast(record);
        while (recentResults.size() > RECENT_RESULT_LIMIT) {
            recentResults.removeFirst();
        }
        markDirty();
    }

    // ------------------------------------------------------------------ state services

    public MarketResult createMarket(String ownerPlayerId, String rawName) {
        return createMarket(ownerPlayerId, rawName, System.currentTimeMillis());
    }

    public MarketResult createMarket(String ownerPlayerId, String rawName, long nowMillis) {
        MarketResult result = state.createMarket(ownerPlayerId, rawName, nowMillis, settings);
        if (result.success()) {
            markDirty();
        }
        return result;
    }

    public StateResult deleteMarket(String marketId, String requesterId) {
        return deleteMarket(marketId, requesterId, System.currentTimeMillis());
    }

    public StateResult deleteMarket(String marketId, String requesterId, long nowMillis) {
        StateResult result = state.deleteMarket(marketId, requesterId, nowMillis, settings);
        if (result.success()) {
            markDirty();
        }
        return result;
    }

    public OrganizationResult createOrganization(String organizationId, String name, String leaderPlayerId) {
        return createOrganization(organizationId, name, leaderPlayerId, System.currentTimeMillis());
    }

    public OrganizationResult createOrganization(String organizationId, String name, String leaderPlayerId,
                                                 long nowMillis) {
        OrganizationResult result = state.createOrganization(organizationId, name, leaderPlayerId, nowMillis,
                settings);
        if (result.success()) {
            markDirty();
        }
        return result;
    }

    public StateResult dissolveOrganization(String organizationId, String requesterId) {
        return dissolveOrganization(organizationId, requesterId, System.currentTimeMillis());
    }

    public StateResult dissolveOrganization(String organizationId, String requesterId, long nowMillis) {
        StateResult result = state.dissolveOrganization(organizationId, requesterId, nowMillis, settings);
        if (result.success()) {
            markDirty();
        }
        return result;
    }

    public boolean joinMarketAsOrganization(String marketId, String organizationId) {
        boolean changed = state.joinMarketAsOrganization(marketId, organizationId);
        if (changed) {
            markDirty();
        }
        return changed;
    }

    public boolean leaveMarketAsOrganization(String marketId, String organizationId) {
        boolean changed = state.leaveMarketAsOrganization(marketId, organizationId);
        if (changed) {
            markDirty();
        }
        return changed;
    }

    public boolean joinMarketAsVillage(String marketId, String villageId) {
        boolean changed = state.joinMarketAsVillage(marketId, villageId);
        if (changed) {
            markDirty();
        }
        return changed;
    }

    public boolean leaveMarketAsVillage(String marketId, String villageId) {
        boolean changed = state.leaveMarketAsVillage(marketId, villageId);
        if (changed) {
            markDirty();
        }
        return changed;
    }

    // ------------------------------------------------------------------ package settlement

    /**
     * Settles a package against its order (order progress + payment matrix outcome) and
     * marks the data dirty when the order was mutated. Wallet transfers are not executed
     * here yet; a payment that becomes due is logged.
     */
    public PackageSettlementResult settlePackage(String packageId, String orderId, Map<String, Integer> contents,
                                                 boolean virtual, String targetAddress) {
        return settlePackage(packageId, orderId, contents, virtual, targetAddress, (com.experiencedbutter.villagetransit.freight.CarrierRef) null);
    }

    private PackageSettlementResult settlePackage(String packageId, String orderId, Map<String, Integer> contents,
                                                  boolean virtual, String targetAddress,
                                                  com.experiencedbutter.villagetransit.freight.CarrierRef fallbackCarrier) {
        PackageSettlementResult result = settlementService.settlePackage(packageId, orderId, contents, virtual,
                targetAddress, System.currentTimeMillis());
        afterSettlement(result, fallbackCarrier);
        return result;
    }

    /** Settles a {@link FreightPackage} using its own id, order, contents, virtual flag and target address. */
    public PackageSettlementResult settlePackage(FreightPackage pkg) {
        Objects.requireNonNull(pkg, "pkg");
        PackageSettlementResult result = settlementService.settlePackage(pkg);
        afterSettlement(result);
        return result;
    }

    /** Marks a registered package as leaving its origin box with the given first carrier. */
    public void takePackageFromOrigin(String packageId, com.experiencedbutter.villagetransit.freight.CarrierRef carrier) {
        if (packageId == null || packageId.isBlank() || carrier == null) return;
        var pkg = state.packageById(packageId).orElse(null);
        if (pkg == null) return;
        try {
            var applied = pkg.takeFromOrigin(carrier, System.currentTimeMillis(), settings);
            markDirty();
            CreateVillageTransit.LOGGER.info("[freight] package {} taken from origin, firstCarrier={}",
                    packageId, applied.kind());
        } catch (RuntimeException e) {
            CreateVillageTransit.LOGGER.warn("[freight] package {} takeFromOrigin skipped: {}", packageId, e.getMessage());
        }
    }

    /**
     * Settles an incoming package by id for a receiving box. If the package is registered
     * in {@link #state()} its own contents, virtual flag and order id are used (the
     * supplied {@code orderId} and {@code targetAddress} win when non-blank). An
     * unregistered virtual package can still be settled (contents are irrelevant); an
     * unregistered real package fails with {@code package_not_registered} because its
     * contents are unknown.
     */
    public PackageSettlementResult settleIncomingPackage(String packageId, String orderId, boolean virtual,
                                                         String targetAddress) {
        return settleIncomingPackage(packageId, orderId, virtual, targetAddress, null);
    }

    /** Like the 4-arg overload, with a carrier fallback read from the carried package item. */
    public PackageSettlementResult settleIncomingPackage(String packageId, String orderId, boolean virtual,
                                                         String targetAddress,
                                                         com.experiencedbutter.villagetransit.freight.CarrierRef fallbackCarrier) {
        Optional<FreightPackage> registered = state.packageById(packageId);
        if (registered.isPresent()) {
            FreightPackage pkg = registered.get();
            String address = targetAddress != null && !targetAddress.isBlank() ? targetAddress : pkg.targetAddress();
            String effectiveOrderId = orderId != null && !orderId.isBlank() ? orderId : pkg.orderId();
            PackageSettlementResult result = settlementService.settlePackage(pkg.packageId(), effectiveOrderId,
                    pkg.contents(), pkg.virtual(), address, System.currentTimeMillis());
            afterSettlement(result, fallbackCarrier);
            return result;
        }
        if (virtual) {
            return settlePackage(packageId, orderId, Map.of(), true, targetAddress, fallbackCarrier);
        }
        return PackageSettlementResult.failure(packageId, orderId, null, "package_not_registered");
    }

    /**
     * Builds the {@link PackageSettlement} callback expected by a receiving box at
     * {@code targetAddress}; the box's matched packages are settled through
     * {@link #settleIncomingPackage(String, String, boolean, String)} and the outcome is
     * mapped to the box model's {@link SettlementOutcome}.
     */
    public PackageSettlement settlementCallbackFor(String targetAddress) {
        return settlementCallbackFor(targetAddress, null);
    }

    public PackageSettlement settlementCallbackFor(String targetAddress,
                                                   com.experiencedbutter.villagetransit.freight.CarrierRef fallbackCarrier) {
        final String address = targetAddress == null ? "" : targetAddress;
        return (packageId, orderId, virtual) -> {
            PackageSettlementResult result = settleIncomingPackage(packageId, orderId, virtual, address, fallbackCarrier);
            return result.settled() ? SettlementOutcome.success() : SettlementOutcome.failure(result.reason());
        };
    }

    private void afterSettlement(PackageSettlementResult result) {
        afterSettlement(result, null);
    }

    private void afterSettlement(PackageSettlementResult result,
                                 com.experiencedbutter.villagetransit.freight.CarrierRef fallbackCarrier) {
        if (result.settled()) {
            long now = System.currentTimeMillis();
            var pkg = state.packageById(result.packageId()).orElse(null);
            if (pkg != null && pkg.state() == com.experiencedbutter.villagetransit.freight.FreightPackage.State.IN_TRANSIT) {
                pkg.markDelivered(now);
            }
            markDirty();
        }
        if (result.completed()) {
            OrderSettlement.Outcome payment = result.payment();
            if (payment.paid()) {
                if (payment.goodsAmount() < 0 || payment.freightAmount() < 0
                        || payment.goodsAmount() > Long.MAX_VALUE - payment.freightAmount()) {
                    CreateVillageTransit.LOGGER.error("[freight] order {} invalid payment total; skipped wallets", result.orderId());
                    return;
                }
                settleWallets(result, payment, fallbackCarrier);
                CreateVillageTransit.LOGGER.info(
                        "[freight] order {} completed by package {}: payment settled goods={} freight={} total={} reason={} (organization wallets updated; village sides ledger-only)",
                        result.orderId(), result.packageId(), payment.goodsAmount(), payment.freightAmount(),
                        payment.total(), payment.reason());
            } else {
                CreateVillageTransit.LOGGER.info(
                        "[freight] order {} completed by package {}: no payment ({})",
                        result.orderId(), result.packageId(), payment.reason());
            }
        }
    }

    /**
     * Applies real player-wallet movements for completed orders. Organization parties are
     * split by their weight snapshot/current weights and resolved to player UUIDs; villages
     * have no player wallet, so village-side amounts stay as ledger-only log entries.
     */
    private void settleWallets(PackageSettlementResult result, OrderSettlement.Outcome payment,
                               com.experiencedbutter.villagetransit.freight.CarrierRef fallbackCarrier) {
        if (server == null || payment.total() <= 0L) {
            return;
        }
        var order = state.order(result.orderId()).orElse(null);
        if (order == null) {
            return;
        }
        var wallet = com.experiencedbutter.villagetransit.data.VillageTransitData.get(server);
        long total = payment.total();
        if (order.buyer().isOrganization()) {
            var buyerOrg = state.organization(order.buyer().id()).orElse(null);
            var weights = buyerOrg == null ? Map.<String, Integer>of() : buyerOrg.weightsBasisPoints();
            transferOrg(wallet, order.buyer().id(), total, weights, false);
        }
        if (order.seller().isPresent() && order.seller().get().isOrganization()) {
            var seller = order.seller().get();
            var weights = order.weightSnapshotBasisPoints().isEmpty()
                    ? state.organization(seller.id()).map(org -> org.weightsBasisPoints()).orElse(Map.of())
                    : order.weightSnapshotBasisPoints();
            transferOrg(wallet, seller.id(), payment.goodsAmount(), weights, true);
        }
        creditCarrier(wallet, order, result, payment, fallbackCarrier);
    }

    /** Credits the freight fee to the recorded first carrier, or writes an audit entry when skipped. */
    private void creditCarrier(com.experiencedbutter.villagetransit.data.VillageTransitData wallet,
                               com.experiencedbutter.villagetransit.freight.FreightOrder order,
                               PackageSettlementResult result, OrderSettlement.Outcome payment,
                               com.experiencedbutter.villagetransit.freight.CarrierRef fallbackCarrier) {
        long freight = payment.freightAmount();
        if (freight <= 0L) {
            return;
        }
        String base = "order=" + order.id() + " package=" + result.packageId()
                + " goodsCents=" + payment.goodsAmount() + " freightCents=" + freight
                + " totalCents=" + payment.total() + " buyer=" + partyLabel(order.buyer())
                + " seller=" + order.seller().map(this::partyLabel).orElse("none");
        var pkg = state.packageById(result.packageId()).orElse(null);
        var carrier = pkg == null ? null : pkg.firstCarrier().orElse(null);
        if (carrier == null) {
            carrier = fallbackCarrier;
        }
        if (carrier == null) {
            FreightAuditLog.write("carrier_payment_skipped", base + " reason=no_carrier");
            return;
        }
        var split = com.experiencedbutter.villagetransit.freight.CarrierFreightShare
                .calculate(settings, freight, carrier);
        if (split.shares().isEmpty()) {
            FreightAuditLog.write("carrier_payment_skipped", base + " reason=no_carrier_share carrier="
                    + carrier.kind() + ":" + carrier.actorId());
            return;
        }
        for (var entry : split.shares().entrySet()) {
            long amount = entry.getValue();
            if (amount == 0L) continue;
            UUID uuid = resolvePlayerUuid(entry.getKey());
            if (uuid == null) {
                FreightAuditLog.write("carrier_payment_skipped", base + " reason=carrier_uuid_unresolved carrier="
                        + carrier.kind() + " recipient=" + entry.getKey());
                continue;
            }
            wallet.addBalance(uuid, amount);
            FreightAuditLog.write("carrier_paid", base + " carrier=" + carrier.kind()
                    + " recipient=" + entry.getKey() + " uuid=" + uuid + " amountCents=" + amount);
        }
    }

    /**
     * Wallet settlement for cancelling an already accepted (LOCKED) order.
     * <ul>
     *   <li>buyer cancels: buyer pays the full order value; seller receives goods, carrier freight;</li>
     *   <li>accepting organization cancels: it compensates goods to the buyer and freight to the carrier.</li>
     * </ul>
     * The carrier is taken from a package of this order carrying a firstCarrier (if any).
     */
    public boolean settleCancelledAcceptedOrder(com.experiencedbutter.villagetransit.freight.FreightOrder order,
                                                boolean buyerCancels) {
        if (server == null || order == null) return false;
        var wallet = com.experiencedbutter.villagetransit.data.VillageTransitData.get(server);
        long goods = order.goodsTotal();
        long freight = order.freightFee();
        if (goods < 0 || freight < 0 || goods > Long.MAX_VALUE - freight) {
            CreateVillageTransit.LOGGER.error("[freight] order {} invalid cancellation total; skipped wallets", order.id());
            return false;
        }
        long total = goods + freight;
        com.experiencedbutter.villagetransit.freight.CarrierRef carrier = null;
        for (var pkg : state.packages().values()) {
            if (!order.id().equals(pkg.orderId())) continue;
            carrier = pkg.firstCarrier().orElse(null);
            if (carrier != null) break;
        }
        var buyerOrg = order.buyer().isOrganization()
                ? state.organization(order.buyer().id()).orElse(null) : null;
        String sellerId = order.lockedOrganizationId().orElse(null);
        var sellerOrg = sellerId == null ? null : state.organization(sellerId).orElse(null);
        Map<String, Integer> sellerWeights = order.weightSnapshotBasisPoints().isEmpty()
                ? (sellerOrg == null ? Map.of() : sellerOrg.weightsBasisPoints())
                : order.weightSnapshotBasisPoints();
        String tag = "cancel_" + (buyerCancels ? "buyer" : "accepter");
        if (buyerCancels) {
            if (buyerOrg != null) {
                transferOrg(wallet, buyerOrg.id(), total, buyerOrg.weightsBasisPoints(), false);
            }
            if (sellerOrg != null) {
                transferOrg(wallet, sellerOrg.id(), goods, sellerWeights, true);
            }
            creditCarrierFreight(wallet, order, freight, carrier, tag);
        } else {
            if (sellerOrg != null) {
                transferOrg(wallet, sellerOrg.id(), total, sellerWeights, false);
            }
            if (buyerOrg != null) {
                transferOrg(wallet, buyerOrg.id(), goods, buyerOrg.weightsBasisPoints(), true);
            }
            creditCarrierFreight(wallet, order, freight, carrier, tag);
        }
        FreightAuditLog.write(tag, "order=" + order.id() + " goodsCents=" + goods + " freightCents=" + freight
                + " buyer=" + partyLabel(order.buyer()) + " seller=" + (sellerId == null ? "none" : sellerId)
                + " carrier=" + (carrier == null ? "none" : carrier.kind() + ":" + carrier.actorId()));
        return true;
    }

    private void creditCarrierFreight(com.experiencedbutter.villagetransit.data.VillageTransitData wallet,
                                      com.experiencedbutter.villagetransit.freight.FreightOrder order,
                                      long freight, com.experiencedbutter.villagetransit.freight.CarrierRef carrier,
                                      String tag) {
        if (freight <= 0L) return;
        String base = "order=" + order.id() + " cancel=" + tag + " freightCents=" + freight;
        if (carrier == null) {
            FreightAuditLog.write("carrier_payment_skipped", base + " reason=no_carrier");
            return;
        }
        var split = com.experiencedbutter.villagetransit.freight.CarrierFreightShare
                .calculate(settings, freight, carrier);
        if (split.shares().isEmpty()) {
            FreightAuditLog.write("carrier_payment_skipped", base + " reason=no_carrier_share carrier="
                    + carrier.kind() + ":" + carrier.actorId());
            return;
        }
        for (var entry : split.shares().entrySet()) {
            long amount = entry.getValue();
            if (amount == 0L) continue;
            UUID uuid = resolvePlayerUuid(entry.getKey());
            if (uuid == null) {
                FreightAuditLog.write("carrier_payment_skipped", base + " reason=carrier_uuid_unresolved recipient="
                        + entry.getKey());
                continue;
            }
            wallet.addBalance(uuid, amount);
            FreightAuditLog.write("carrier_paid", base + " carrier=" + carrier.kind()
                    + " recipient=" + entry.getKey() + " uuid=" + uuid + " amountCents=" + amount);
        }
    }

    private String partyLabel(com.experiencedbutter.villagetransit.freight.TradeEntityRef ref) {
        return ref.kind().name().toLowerCase(java.util.Locale.ROOT) + ":" + ref.id();
    }

    static Map<String, Long> splitWalletPayment(long total, Map<String, Integer> weights) {
        if (total < 0) throw new IllegalArgumentException("amount must be >= 0");
        int remaining = 10_000;
        for (Integer bp : weights.values()) {
            if (bp == null || bp < 0 || bp > remaining) throw new IllegalArgumentException("invalid weights");
            remaining -= bp;
        }
        if (remaining != 0) throw new IllegalArgumentException("weights must sum to 10000");
        // Split only the residual with the existing largest-remainder/tie algorithm.
        long whole = total / 10_000L;
        var residual = com.experiencedbutter.villagetransit.freight.TradeOrganization
                .splitPayment(total % 10_000L, weights);
        if (whole == 0) return residual;
        Map<String, Long> shares = new java.util.LinkedHashMap<>();
        weights.forEach((id, bp) -> shares.put(id, whole * bp + residual.get(id)));
        return shares;
    }

    private void transferOrg(com.experiencedbutter.villagetransit.data.VillageTransitData wallet,
                             String organizationId, long total, Map<String, Integer> weights, boolean credit) {
        if (weights == null || weights.isEmpty()) {
            CreateVillageTransit.LOGGER.warn("[freight] wallet {} skipped for organization {}: no member weights",
                    credit ? "credit" : "debit", organizationId);
            FreightAuditLog.write("organization_payment_skipped", "org=" + organizationId + " direction="
                    + (credit ? "credit" : "debit") + " amountCents=" + total + " reason=no_member_weights");
            return;
        }
        Map<String, Long> shares;
        try {
            shares = splitWalletPayment(total, weights);
        } catch (RuntimeException e) {
            CreateVillageTransit.LOGGER.warn("[freight] wallet {} skipped for organization {}: {}",
                    credit ? "credit" : "debit", organizationId, e.getMessage());
            FreightAuditLog.write("organization_payment_skipped", "org=" + organizationId + " direction="
                    + (credit ? "credit" : "debit") + " amountCents=" + total + " reason=" + e.getMessage());
            return;
        }
        for (var entry : shares.entrySet()) {
            long amount = entry.getValue();
            if (amount == 0L) continue;
            UUID uuid = resolvePlayerUuid(entry.getKey());
            if (uuid == null) {
                CreateVillageTransit.LOGGER.warn("[freight] wallet {} for member {} of {} skipped: no known UUID",
                        credit ? "credit" : "debit", entry.getKey(), organizationId);
                FreightAuditLog.write("organization_payment_skipped", "org=" + organizationId + " direction="
                        + (credit ? "credit" : "debit") + " member=" + entry.getKey()
                        + " amountCents=" + amount + " reason=member_uuid_unresolved");
                continue;
            }
            wallet.addBalance(uuid, credit ? amount : -amount);
            CreateVillageTransit.LOGGER.info("[freight] wallet {} {} cents {} -> player {} ({})",
                    credit ? "credit" : "debit", amount, credit ? "" : "-", entry.getKey(), uuid);
            FreightAuditLog.write("organization_paid", "org=" + organizationId + " direction="
                    + (credit ? "credit" : "debit") + " member=" + entry.getKey() + " uuid=" + uuid
                    + " amountCents=" + amount);
        }
    }

    private UUID resolvePlayerUuid(String name) {
        if (server == null || name == null || name.isBlank()) return null;
        try {
            if (name.length() == 36 && name.indexOf('-') > 0) {
                return UUID.fromString(name);
            }
        } catch (IllegalArgumentException ignored) {
        }
        var online = server.getPlayerList().getPlayerByName(name);
        if (online != null) return online.getUUID();
        return server.getProfileCache() == null ? null
                : server.getProfileCache().get(name).map(com.mojang.authlib.GameProfile::getId).orElse(null);
    }

    // ------------------------------------------------------------------ persistence

    /** Serializes PENDING queue actions so a server restart does not lose them. */
    private net.minecraft.nbt.ListTag encodePendingActions() {
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (ActionRecord record : engine.pendingActions()) {
            MarketAction action = record.action();
            CompoundTag t = new CompoundTag();
            t.putString("Type", record.type());
            t.putString("OrderId", record.orderId());
            try {
                if (action instanceof com.experiencedbutter.villagetransit.freight.engine.PostOrderAction post) {
                    FreightState temp = new FreightState();
                    if (!temp.putOrder(post.order())) continue;
                    t.putString("OrderStateJson", FreightStatePersistence.toJson(temp));
                } else if (action instanceof com.experiencedbutter.villagetransit.freight.engine.AcceptOrderAction accept) {
                    t.putString("OrganizationId", accept.organizationId());
                    CompoundTag weights = new CompoundTag();
                    accept.organizationWeightsBasisPoints().forEach(weights::putInt);
                    t.put("Weights", weights);
                } else if (action instanceof com.experiencedbutter.villagetransit.freight.engine.CancelOrderAction cancel) {
                    t.putString("EntityKind", cancel.requestedBy().kind().name());
                    t.putString("EntityId", cancel.requestedBy().id());
                    t.putString("Reason", cancel.reason());
                } else if (action instanceof com.experiencedbutter.villagetransit.freight.engine.ReissueRequestAction reissue) {
                    t.putString("EntityKind", reissue.requestedBy().kind().name());
                    t.putString("EntityId", reissue.requestedBy().id());
                    t.putString("PackageId", reissue.packageId() == null ? "" : reissue.packageId());
                } else {
                    continue;
                }
                list.add(t);
            } catch (RuntimeException e) {
                CreateVillageTransit.LOGGER.error("[freight] failed to encode pending action {}", record.actionId(), e);
            }
        }
        return list;
    }

    private void restorePendingActions(net.minecraft.nbt.ListTag list) {
        int restored = 0;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            String type = t.getString("Type");
            try {
                MarketAction action = null;
                if (com.experiencedbutter.villagetransit.freight.engine.PostOrderAction.TYPE.equals(type)) {
                    FreightState temp = FreightStatePersistence.fromJson(t.getString("OrderStateJson"), settings);
                    var order = temp.order(t.getString("OrderId")).orElse(null);
                    if (order != null) {
                        action = new com.experiencedbutter.villagetransit.freight.engine.PostOrderAction(order.buyer(), order);
                    }
                } else if (com.experiencedbutter.villagetransit.freight.engine.AcceptOrderAction.TYPE.equals(type)) {
                    CompoundTag w = t.getCompound("Weights");
                    Map<String, Integer> weights = new java.util.LinkedHashMap<>();
                    for (String key : w.getAllKeys()) weights.put(key, w.getInt(key));
                    action = new com.experiencedbutter.villagetransit.freight.engine.AcceptOrderAction(
                            t.getString("OrderId"), t.getString("OrganizationId"), weights);
                } else if (com.experiencedbutter.villagetransit.freight.engine.CancelOrderAction.TYPE.equals(type)) {
                    var by = new com.experiencedbutter.villagetransit.freight.TradeEntityRef(
                            com.experiencedbutter.villagetransit.freight.TradeEntityRef.Kind.valueOf(t.getString("EntityKind")),
                            t.getString("EntityId"));
                    action = new com.experiencedbutter.villagetransit.freight.engine.CancelOrderAction(
                            t.getString("OrderId"), by, t.getString("Reason"));
                } else if (com.experiencedbutter.villagetransit.freight.engine.ReissueRequestAction.TYPE.equals(type)) {
                    var by = new com.experiencedbutter.villagetransit.freight.TradeEntityRef(
                            com.experiencedbutter.villagetransit.freight.TradeEntityRef.Kind.valueOf(t.getString("EntityKind")),
                            t.getString("EntityId"));
                    String pkg = t.getString("PackageId");
                    action = new com.experiencedbutter.villagetransit.freight.engine.ReissueRequestAction(
                            t.getString("OrderId"), by, pkg.isBlank() ? null : pkg);
                }
                if (action != null) {
                    engine.submit(action);
                    restored++;
                }
            } catch (RuntimeException e) {
                CreateVillageTransit.LOGGER.error("[freight] failed to restore pending action #{} type={}", i, type, e);
            }
        }
        if (restored > 0) {
            CreateVillageTransit.LOGGER.info("[freight] restored {} pending market actions after restart", restored);
        }
    }

    /** DataOutput.writeUTF counts UTF-16 code units, including both halves of a surrogate pair. */
    static boolean fitsInlineState(String json) {
        if (json.length() <= INLINE_STATE_UTF8_LIMIT / 3) return true;
        if (json.length() > INLINE_STATE_UTF8_LIMIT) return false;
        int remaining = INLINE_STATE_UTF8_LIMIT;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            remaining -= c > 0 && c <= 0x7f ? 1 : c <= 0x7ff ? 2 : 3;
            if (remaining < 0) return false;
        }
        return true;
    }

    static void writeState(CompoundTag tag, String json) throws java.io.IOException {
        if (fitsInlineState(json)) {
            tag.putString(TAG_STATE, json);
            tag.remove(TAG_STATE_COMPRESSED);
            return;
        }
        var bytes = new java.io.ByteArrayOutputStream();
        try (var gzip = new java.util.zip.GZIPOutputStream(bytes)) {
            gzip.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        tag.putByteArray(TAG_STATE_COMPRESSED, bytes.toByteArray());
        tag.remove(TAG_STATE);
    }

    static String readState(CompoundTag tag) throws java.io.IOException {
        String inline = tag.getString(TAG_STATE);
        if (!inline.isEmpty() || !tag.contains(TAG_STATE_COMPRESSED)) return inline;
        byte[] bytes = tag.getByteArray(TAG_STATE_COMPRESSED);
        try (var gzip = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(bytes));
             var reader = new java.io.InputStreamReader(gzip, java.nio.charset.StandardCharsets.UTF_8.newDecoder())) {
            StringBuilder json = new StringBuilder();
            char[] buffer = new char[8192];
            for (int n; (n = reader.read(buffer)) != -1; ) {
                if (n > com.experiencedbutter.villagetransit.freight.persist.FreightStateCodec.MAX_JSON_CHARS
                        - json.length()) throw new java.io.IOException("freight state exceeds JSON size limit");
                json.append(buffer, 0, n);
            }
            return json.toString();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt(TAG_DATA_VERSION, DATA_VERSION);
        try {
            writeState(tag, FreightStatePersistence.toJson(state));
        } catch (Exception e) {
            CreateVillageTransit.LOGGER.error("[freight] failed to serialize freight state; saved data is incomplete",
                    e);
        }
        net.minecraft.nbt.ListTag autoList = new net.minecraft.nbt.ListTag();
        for (AutoVillage cfg : autoVillages.values()) {
            CompoundTag entry = new CompoundTag();
            entry.putString("VillageId", cfg.villageId());
            entry.putString("Profession", cfg.profession());
            entry.putInt("Population", cfg.population());
            entry.putString("Market", cfg.market());
            entry.putString("Address", cfg.address());
            entry.putInt("PerCycle", cfg.perCycle());
            autoList.add(entry);
        }
        tag.put("AutoVillages", autoList);
        net.minecraft.nbt.ListTag mailboxList = new net.minecraft.nbt.ListTag();
        for (var entry : mailboxBoxes.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putString("Address", entry.getKey());
            t.putLong("BoxPos", entry.getValue().asLong());
            mailboxList.add(t);
        }
        tag.put("Mailboxes", mailboxList);
        net.minecraft.nbt.ListTag waybillList = new net.minecraft.nbt.ListTag();
        for (PendingWaybill w : pendingWaybills.values()) {
            CompoundTag t = new CompoundTag();
            t.putString("PackageId", w.packageId());
            t.putString("OrderId", w.orderId());
            t.putString("SellerAddress", w.sellerAddress());
            t.putString("TargetAddress", w.targetAddress());
            waybillList.add(t);
        }
        tag.put("PendingWaybills", waybillList);
        tag.put("PendingActions", encodePendingActions());
        return tag;
    }

    /**
     * Loads the freight data from the overworld tag. Never throws for missing or corrupt
     * state: a missing {@code State} tag yields an empty state and unreadable JSON is
     * logged as an error and also yields an empty state.
     */
    public static FreightWorldData load(CompoundTag tag, HolderLookup.Provider registries) {
        FreightSettings settings = currentFreightSettings();
        int version = tag.getInt(TAG_DATA_VERSION);
        if (version > DATA_VERSION) {
            CreateVillageTransit.LOGGER.warn(
                    "[freight] freight world data has DataVersion {} newer than supported {}; loading best-effort",
                    version, DATA_VERSION);
        }
        FreightState restored = new FreightState();
        if (tag.contains(TAG_STATE) || tag.contains(TAG_STATE_COMPRESSED)) {
            String json = "";
            try {
                json = readState(tag);
            } catch (java.io.IOException e) {
                CreateVillageTransit.LOGGER.error("[freight] failed to decompress freight state", e);
            }
            if (!json.isBlank()) {
                try {
                    restored = FreightStatePersistence.fromJson(json, settings);
                } catch (RuntimeException e) {
                    CreateVillageTransit.LOGGER.error(
                            "[freight] failed to parse freight state; falling back to an empty freight state", e);
                    restored = new FreightState();
                }
            }
        }
        FreightWorldData data = new FreightWorldData(settings, restored);
        net.minecraft.nbt.ListTag autoList = tag.getList("AutoVillages", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < autoList.size(); i++) {
            CompoundTag entry = autoList.getCompound(i);
            String villageId = entry.getString("VillageId");
            if (!villageId.isBlank()) {
                data.autoVillages.put(villageId, new AutoVillage(villageId, entry.getString("Profession"),
                        Math.max(1, entry.getInt("Population")), entry.getString("Market"),
                        entry.getString("Address"), Math.max(1, entry.getInt("PerCycle"))));
            }
        }
        data.mailboxBoxes.clear();
        var mailboxList = tag.getList("Mailboxes", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < mailboxList.size(); i++) {
            CompoundTag t = mailboxList.getCompound(i);
            String address = t.getString("Address");
            if (!address.isBlank()) {
                data.mailboxBoxes.put(address, net.minecraft.core.BlockPos.of(t.getLong("BoxPos")));
            }
        }
        data.pendingWaybills.clear();
        var waybillList = tag.getList("PendingWaybills", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < waybillList.size(); i++) {
            CompoundTag t = waybillList.getCompound(i);
            String packageId = t.getString("PackageId");
            if (!packageId.isBlank()) {
                data.pendingWaybills.put(packageId, new PendingWaybill(packageId, t.getString("OrderId"),
                        t.getString("SellerAddress"), t.getString("TargetAddress")));
            }
        }
        data.restorePendingActions(tag.getList("PendingActions", net.minecraft.nbt.Tag.TAG_COMPOUND));
        // Market membership is derived from receiving-box address bindings (ACTIVE/SUSPENDED).
        data.state.syncMarketMembershipsFromAddresses();
        data.reconcilePackageStates();
        data.pruneTerminalHistory(500);
        return data;
    }

    /** Legacy cleanup: domain packages of COMPLETED orders must show DELIVERED, not IN_TRANSIT/IN_BOX. */
    private void reconcilePackageStates() {
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (var pkg : state.packages().values()) {
            var order = state.order(pkg.orderId()).orElse(null);
            if (order == null || order.status() != com.experiencedbutter.villagetransit.freight.OrderStatus.COMPLETED) continue;
            if (pkg.markDeliveredForCompletedOrder(now)) changed = true;
        }
        if (changed) markDirty();
    }

    /** Keep the persisted order history bounded: retain active orders + newest 500 terminal orders. */
    private void pruneTerminalHistory(int maxTerminal) {
        java.util.List<com.experiencedbutter.villagetransit.freight.FreightOrder> terminal = new java.util.ArrayList<>();
        for (var o : state.orders().values()) {
            if (o.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.COMPLETED
                    || o.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.CANCELLED
                    || o.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.EXPIRED) {
                terminal.add(o);
            }
        }
        if (terminal.size() <= maxTerminal) return;
        terminal.sort(java.util.Comparator.comparingLong(
                com.experiencedbutter.villagetransit.freight.FreightOrder::createdAtMillis));
        int removeCount = terminal.size() - maxTerminal;
        java.util.Set<String> removedIds = new java.util.HashSet<>();
        for (int i = 0; i < removeCount; i++) {
            String id = terminal.get(i).id();
            if (state.removeOrder(id)) removedIds.add(id);
        }
        if (!removedIds.isEmpty()) {
            java.util.List<String> pkgIds = new java.util.ArrayList<>();
            for (var p : state.packages().values()) {
                if (removedIds.contains(p.orderId())) pkgIds.add(p.packageId());
            }
            for (String id : pkgIds) state.removePackage(id);
            markDirty();
        }
    }

    public static final int MAX_ACTIVE_VILLAGE_ORDERS = 32;
    public static final int MAX_ACTIVE_V2V_ORDERS = 32;

    public int activeV2vOrderCountForVillage(String villageId) {
        return state.activeV2vOrderCountForVillage(villageId);
    }

    /** Active (OPEN/LOCKED/PARTIAL) orders where the village is buyer or seller. */
    public int activeOrderCountForVillage(String villageId) {
        return state.activeOrderCountForVillage(villageId);
    }

    /** Packages still waiting in a box (IN_BOX) for orders owned by this village. */
    public int pendingPackageCountForVillage(String villageId) {
        if (villageId == null || villageId.isBlank()) return 0;
        java.util.Set<String> orderIds = new java.util.HashSet<>();
        for (var order : state.orders().values()) {
            boolean seller = order.seller()
                    .filter(com.experiencedbutter.villagetransit.freight.TradeEntityRef::isVillage)
                    .map(s -> villageId.equals(s.id())).orElse(false);
            if (seller) orderIds.add(order.id());
        }
        if (orderIds.isEmpty()) return 0;
        int count = 0;
        for (var pkg : state.packages().values()) {
            if (pkg.state() == com.experiencedbutter.villagetransit.freight.FreightPackage.State.IN_BOX
                    && orderIds.contains(pkg.orderId())) {
                count++;
            }
        }
        return count;
    }

    /**
     * Villages that should currently generate orders: every village with at least one ACTIVE
     * village receiving-box address and a living population, plus still-valid explicit
     * auto-village registrations.
     */
    private java.util.List<AutoVillage> effectiveAutoVillages(MinecraftServer server) {
        var transit = com.experiencedbutter.villagetransit.data.VillageTransitData.get(server);
        java.util.Map<String, Integer> populationByVillage = new java.util.HashMap<>();
        for (var entry : transit.entries()) {
            String villageId = entry.getKey().dimension().location() + "@" + entry.getKey().pos().toShortString();
            // Preserve first-match behaviour if the data source ever exposes duplicate keys.
            populationByVillage.putIfAbsent(villageId, entry.getValue().villagers);
        }
        java.util.Map<String, com.experiencedbutter.villagetransit.freight.AddressRegistry.Binding> activeByVillage
                = new java.util.LinkedHashMap<>();
        for (var binding : state.addresses().snapshot()) {
            if (binding.state() != com.experiencedbutter.villagetransit.freight.AddressRegistry.State.ACTIVE) continue;
            if (binding.mode() != com.experiencedbutter.villagetransit.freight.AddressRegistry.Mode.VILLAGE) continue;
            if (!binding.owner().isVillage()) continue;
            activeByVillage.putIfAbsent(binding.owner().id(), binding);
        }
        java.util.List<AutoVillage> result = new java.util.ArrayList<>();
        // Consume explicit registrations first; remaining bindings retain their encounter order.
        for (AutoVillage cfg : autoVillages.values()) {
            if (populationByVillage.getOrDefault(cfg.villageId(), 0) <= 0) continue;
            if (activeByVillage.remove(cfg.villageId()) == null) continue;
            result.add(cfg);
        }
        for (var entry : activeByVillage.entrySet()) {
            int population = populationByVillage.getOrDefault(entry.getKey(), 0);
            CreateVillageTransit.LOGGER.info("[freight] auto village candidate {} population={} market={} box={}",
                    entry.getKey(), population, entry.getValue().market(), entry.getValue().fullAddress());
            if (population <= 0) continue;
            var binding = entry.getValue();
            var biomeCategory = biomeCategoryForVillage(server, entry.getKey());
            String profession = professionForBiome(biomeCategory, entry.getKey());
            result.add(new AutoVillage(entry.getKey(), profession, Math.max(1, population),
                    binding.market(), binding.fullAddress(), 1));
            CreateVillageTransit.LOGGER.info("[freight] auto village {} biome={} profession={}",
                    entry.getKey(), biomeCategory.id(), profession);
        }
        return result;
    }

    /** Generates village demand/supply orders once per market cycle for eligible villages. */
    private void generateAutoVillageOrders(MinecraftServer server, long cycle) {
        java.util.List<AutoVillage> villages = effectiveAutoVillages(server);
        CreateVillageTransit.LOGGER.info("[freight] auto order cycle {}: eligible villages={}", cycle, villages.size());
        if (villages.isEmpty()) {
            return;
        }
        java.util.Map<String, String> addressByVillage = new java.util.HashMap<>();
        for (AutoVillage v : villages) {
            addressByVillage.put(v.villageId(), v.address());
        }
        long now = System.currentTimeMillis();
        // The default catalog is immutable and identical for every village in a cycle.
        var catalog = com.experiencedbutter.villagetransit.freight.village.FreightCatalog
                .defaultCatalog(settings);
        for (AutoVillage cfg : villages) {
            try {
                int room = MAX_ACTIVE_VILLAGE_ORDERS - activeOrderCountForVillage(cfg.villageId());
                int roomV2v = MAX_ACTIVE_V2V_ORDERS - activeV2vOrderCountForVillage(cfg.villageId());
                if (room <= 0 && roomV2v <= 0) {
                    CreateVillageTransit.LOGGER.info(
                            "[freight] auto village {} reached active order limits ({}/{})",
                            cfg.villageId(), MAX_ACTIVE_VILLAGE_ORDERS, MAX_ACTIVE_V2V_ORDERS);
                    continue;
                }
                var profile = autoProfile(cfg, now, server);
                java.util.List<com.experiencedbutter.villagetransit.freight.village.VillageEconomicProfile> peers
                        = new java.util.ArrayList<>();
                for (AutoVillage other : villages) {
                    if (!other.villageId().equals(cfg.villageId())) {
                        peers.add(autoProfile(other, now, server));
                    }
                }
                var generator = com.experiencedbutter.villagetransit.freight.village.VillageOrderGenerator
                        .builder(settings, catalog)
                        .addresses(v -> {
                            String addr = addressByVillage.get(v.villageId());
                            return addr == null || addr.isBlank() ? java.util.Set.of() : java.util.Set.of(addr);
                        })
                        .createdAt(now)
                        .build();
                // The generator splits a single-village batch between VILLAGE_SUPPLY and
                // VILLAGE_PURCHASE with at least one supply order; this automatic path only
                // posts orders that have a buyer (buyer-less supply drafts are skipped), so
                // request twice the desired demand count to leave room for the demand half.
                var drafts = generator.generate(profile, peers, cycle * 31L + cfg.villageId().hashCode(),
                        Math.max(4, cfg.perCycle() * 4));
                CreateVillageTransit.LOGGER.info("[freight] auto village {} drafts={} active={}",
                        cfg.villageId(), drafts.size(), activeOrderCountForVillage(cfg.villageId()));
                int index = 0;
                for (var draft : drafts) {
                    if (draft.isVillageToVillage()) {
                        if (roomV2v <= 0) continue;
                        try {
                            var order = draft.toFreightOrder(
                                    "auto-" + cfg.villageId() + "-" + cycle + "-v" + index++, settings);
                            if (activeV2vOrderCountForVillage(order.buyer().id()) >= MAX_ACTIVE_V2V_ORDERS
                                    || (order.seller().isPresent() && activeV2vOrderCountForVillage(
                                    order.seller().get().id()) >= MAX_ACTIVE_V2V_ORDERS)) {
                                continue;
                            }
                            if (!spawnVirtualVillagePackage(server, order)) {
                                continue;
                            }
                            if (state.putOrder(order)) {
                                markDirty();
                                roomV2v--;
                            }
                        } catch (RuntimeException e) {
                            CreateVillageTransit.LOGGER.warn("[freight] auto v2v order skipped for {}: {}",
                                    cfg.villageId(), e.getMessage());
                        }
                        continue;
                    }
                    if (draft.buyerOptional().isEmpty()) {
                        continue;
                    }
                    if (room <= 0) continue;
                    try {
                        var order = draft.toFreightOrder(
                                "auto-" + cfg.villageId() + "-" + cycle + "-" + index++, settings);
                        if (state.putOrder(order)) {
                            markDirty();
                            room--;
                        }
                    } catch (RuntimeException e) {
                        CreateVillageTransit.LOGGER.warn("[freight] auto order skipped for {}: {}",
                                cfg.villageId(), e.getMessage());
                    }
                }
            } catch (RuntimeException e) {
                CreateVillageTransit.LOGGER.warn("[freight] auto village generation failed for {}: {}",
                        cfg.villageId(), e.getMessage());
            }
        }
    }

    private static com.experiencedbutter.villagetransit.freight.village.VillageEconomicProfile autoProfile(
            AutoVillage cfg, long now, MinecraftServer server) {
        var profession = com.experiencedbutter.villagetransit.freight.village.VillageProfession
                .valueOf(cfg.profession().toUpperCase(java.util.Locale.ROOT));
        return com.experiencedbutter.villagetransit.freight.village.VillageEconomicProfile
                .builder(cfg.villageId())
                .population(Math.max(1, cfg.population()))
                .profession(profession, 1)
                .biome(biomeCategoryForVillage(server, cfg.villageId()))
                .markets(cfg.market())
                .hasValidReceivingBox(true)
                .lastCensusMillis(now)
                .build();
    }

    private static com.experiencedbutter.villagetransit.freight.village.BiomeCategory biomeCategoryForVillage(
            MinecraftServer server, String villageId) {
        try {
            int at = villageId.indexOf('@');
            if (at <= 0) return com.experiencedbutter.villagetransit.freight.village.BiomeCategory.GENERIC;
            String dimension = villageId.substring(0, at);
            String[] parts = villageId.substring(at + 1).split(",");
            if (parts.length < 3) return com.experiencedbutter.villagetransit.freight.village.BiomeCategory.GENERIC;
            net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(
                    Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim()));
            for (var level : server.getAllLevels()) {
                if (!level.dimension().location().toString().equals(dimension)) continue;
                String biomeId = level.getBiome(pos).unwrapKey()
                        .map(k -> k.location().toString()).orElse("");
                return com.experiencedbutter.villagetransit.freight.village.BiomeCategory.fromBiomeId(biomeId);
            }
        } catch (RuntimeException ignored) {
        }
        return com.experiencedbutter.villagetransit.freight.village.BiomeCategory.GENERIC;
    }

    private static String professionForBiome(
            com.experiencedbutter.villagetransit.freight.village.BiomeCategory category, String villageId) {
        String[] options = switch (category) {
            case AGRICULTURAL -> new String[]{"FARMER", "SHEPHERD", "BUTCHER"};
            case DESERT_BADLANDS -> new String[]{"MASON", "CARTOGRAPHER", "BUTCHER"};
            case TAIGA_SNOW -> new String[]{"SHEPHERD", "FISHERMAN", "FLETCHER"};
            case FOREST_JUNGLE -> new String[]{"FLETCHER", "FARMER", "SHEPHERD"};
            case MOUNTAIN_STONE -> new String[]{"TOOLSMITH", "MASON", "ARMORER"};
            case OCEAN_BEACH -> new String[]{"FISHERMAN", "CARTOGRAPHER", "FARMER"};
            case GENERIC -> new String[]{"LIBRARIAN", "CLERIC", "FARMER"};
        };
        int seed = villageId == null ? 0 : villageId.hashCode();
        try {
            int at = villageId.indexOf('@');
            String[] p = villageId.substring(at + 1).split(",");
            seed = Integer.parseInt(p[0].trim()) * 31 + Integer.parseInt(p[1].trim()) * 17
                    + Integer.parseInt(p[2].trim());
        } catch (RuntimeException ignored) {
        }
        return options[Math.floorMod(seed, options.length)];
    }

    /** Puts a virtual village-to-village waybill package into the seller village's own receiving box. */
    private boolean spawnVirtualVillagePackage(MinecraftServer server,
                                               com.experiencedbutter.villagetransit.freight.FreightOrder order) {
        var sellerRef = order.seller().orElse(null);
        if (sellerRef == null || !sellerRef.isVillage() || order.deliveryAddresses().isEmpty()) return false;
        String sellerId = sellerRef.id();
        String targetAddress = order.deliveryAddresses().iterator().next();
        com.experiencedbutter.villagetransit.freight.AddressRegistry.Binding sellerBinding = null;
        for (var binding : state.addresses().snapshot()) {
            if (binding.state() == com.experiencedbutter.villagetransit.freight.AddressRegistry.State.ACTIVE
                    && binding.mode() == com.experiencedbutter.villagetransit.freight.AddressRegistry.Mode.VILLAGE
                    && binding.owner().isVillage() && sellerId.equals(binding.owner().id())) {
                sellerBinding = binding;
                break;
            }
        }
        if (sellerBinding == null) return false;
        String sellerAddress = sellerBinding.fullAddress();
        // At most one active village-to-village waybill per seller mailbox.
        if (!pendingWaybillsForSeller(sellerAddress).isEmpty()) return false;
        for (var p : state.packages().values()) {
            if (!p.virtual()) continue;
            if (p.state() != com.experiencedbutter.villagetransit.freight.FreightPackage.State.IN_BOX
                    && p.state() != com.experiencedbutter.villagetransit.freight.FreightPackage.State.IN_TRANSIT) continue;
            var linked = state.order(p.orderId()).orElse(null);
            if (linked == null) continue;
            if (linked.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.COMPLETED
                    || linked.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.CANCELLED
                    || linked.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.EXPIRED) continue;
            if (linked.seller().filter(s -> sellerId.equals(s.id())).isPresent()) return false;
        }
        String packageId = "pkg-v2v-" + java.util.UUID.randomUUID();
        var pkg = com.experiencedbutter.villagetransit.freight.FreightPackage.inBox(
                packageId, order.id(), targetAddress, true, java.util.Map.of(), System.currentTimeMillis());
        if (!state.putPackage(pkg)) return false;
        addPendingWaybill(new PendingWaybill(packageId, order.id(), sellerAddress, targetAddress));
        CreateVillageTransit.LOGGER.info("[freight] v2v waybill {} queued for seller mailbox {} -> {}",
                packageId, sellerAddress, targetAddress);
        return true;
    }


    private static com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity findReceivingBox(
            net.minecraft.server.level.ServerLevel level,
            com.experiencedbutter.villagetransit.freight.AddressRegistry.Binding binding) {
        net.minecraft.core.BlockPos center;
        try {
            String[] p = binding.stationId().split(",");
            center = new net.minecraft.core.BlockPos(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()),
                    Integer.parseInt(p[2].trim()));
        } catch (RuntimeException e) {
            return null;
        }
        for (int dx = -16; dx <= 16; dx++) {
            for (int dy = -8; dy <= 8; dy++) {
                for (int dz = -16; dz <= 16; dz++) {
                    net.minecraft.core.BlockPos pos = center.offset(dx, dy, dz);
                    if (level.getBlockEntity(pos)
                            instanceof com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity box
                            && binding.fullAddress().equals(box.fullAddress())) {
                        return box;
                    }
                }
            }
        }
        return null;
    }

    /** Reads the freight settings from the loaded config, falling back to the pure defaults. */
    private static FreightSettings currentFreightSettings() {
        try {
            VTConfig.Snapshot snapshot = VTConfig.get();
            if (snapshot != null && snapshot.freight() != null) {
                return snapshot.freight();
            }
        } catch (Throwable ignored) {
            // Config not loaded / unavailable: use the documented defaults.
        }
        return FreightSettings.DEFAULTS;
    }
}

package com.experiencedbutter.villagetransit.freight.box;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.NameRegistry;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Pure-domain model of a receiving box (v0.4-RULES.md section 2).
 *
 * <p>This class owns the box lifecycle and the Create-mailbox-style storage rules.
 * It has no Minecraft dependency and is meant to be called on the server main
 * thread only; it is not thread-safe. World items, station/lamp lookups and
 * order/payment side effects live in the Minecraft service layer and are reached
 * through {@link BindingTargetResolver} and {@link PackageSettlement}.</p>
 *
 * <h2>Binding and mode lock</h2>
 * <ol>
 *   <li>Select the market first with {@link #selectMarket(String, String, Predicate)}
 *       (or do both steps atomically with
 *       {@link #bindMarket(String, String, Predicate, BindingTargetResolver, String, long, FreightSettings, AddressRegistry)}).
 *       Once selected, the market prefix is locked; only the suffix may still be
 *       edited while the box is UNBOUND.</li>
 *   <li>{@link #activate(BindingTargetResolver, String, long, FreightSettings, AddressRegistry)}
 *       resolves the station target, requires {@code connected == true}, registers the
 *       address in the shared {@link AddressRegistry} and locks mode, owner and station.
 *       Any failure keeps the box UNBOUND and leaves the registry untouched.</li>
 *   <li>After activation the mode is locked. {@link #rebindMode} never switches mode,
 *       owner or station: a different mode is rejected with {@code mode_locked}
 *       (remove the box and place a new one to change mode), a different owner with
 *       {@code owner_locked} and a different station with {@code station_locked}.
 *       A connected target for the same station/owner/mode resumes a SUSPENDED box.</li>
 * </ol>
 *
 * <h2>Suspension, recovery, rename and removal</h2>
 * <ul>
 *   <li>{@link #onStationDisconnected} moves ACTIVE to SUSPENDED and suspends the
 *       address in the registry (address stays reserved; no receive/settle/auto-output).</li>
 *   <li>{@link #onStationReconnected} resumes SUSPENDED to ACTIVE.</li>
 *   <li>{@link #renameSuffix} is allowed only while ACTIVE. The old address enters
 *       registry quarantine and the new suffix must be free; on failure the box keeps
 *       its old address. Packages already stored are not rewritten; a package arriving
 *       later with the old address is mismatched and retained.</li>
 *   <li>{@link #remove} quarantines the address for the configured window and turns
 *       the box QUARANTINE permanently; mode/suffix/address remain as history and the
 *       object can never bind or receive again.</li>
 *   <li>{@link #onMarketRemoved} follows a market deletion performed on the registry
 *       ({@link AddressRegistry#removeMarket}) and moves the box to QUARANTINE using
 *       the registry's quarantine timestamp.</li>
 * </ul>
 *
 * <h2>Storage and settlement</h2>
 * <ul>
 *   <li>Capacity defaults to 18 slots (one package per slot, configurable in the
 *       constructor). A full box rejects the new package: nothing is stored and no
 *       settlement happens.</li>
 *   <li>Only ACTIVE boxes receive. For a package whose target address matches the
 *       current full address (normalized comparison, see {@link BoxAddresses}), the
 *       settlement callback is invoked exactly once <em>before</em> storing. On
 *       success the package is stored as {@code matched=true, settled=true}. If the
 *       callback rejects, throws or returns null, the package is still stored with
 *       {@code matched=true, settled=false} and a failure reason; it is never
 *       swallowed and the callback is never retried by this class.</li>
 *   <li>Mismatched packages (plain/misrouted packages) are stored as-is without
 *       calling settlement ({@code matched=false, settled=false}); they occupy slots
 *       until taken manually or extracted, and are never auto-output.</li>
 *   <li>{@link #autoOutputMatched()} removes and returns only {@code matched=true}
 *       packages and only while ACTIVE. {@link #manualTake}, {@link #takeAll} and
 *       {@link #extractMismatched} are explicit player/vehicle extractions and work
 *       in any status so box contents can be dropped without loss.</li>
 *   <li>Village vs organization post-settlement handling (destroy village excess,
 *       organization keeps excess) belongs to the service layer / {@code TradePolicy};
 *       this class only decides match, settle-before-store, retain-mismatched and
 *       auto-output filtering.</li>
 * </ul>
 */
public final class ReceivingBox {

    /** Create mailbox style capacity used when no explicit capacity is supplied. */
    public static final int DEFAULT_CAPACITY = 18;

    private final String boxId;
    private final int capacity;
    private final long createdAtMillis;

    private String marketName;
    private String suffix;
    private String fullAddress;
    private AddressRegistry.Mode mode;
    private TradeEntityRef owner;
    private String stationId;
    private BoxStatus status = BoxStatus.UNBOUND;
    private long quarantineUntilMillis;

    private final Map<String, StoredPackage> storage = new LinkedHashMap<>();
    private String settlingId;

    public ReceivingBox(String boxId, long createdAtMillis) {
        this(boxId, DEFAULT_CAPACITY, createdAtMillis);
    }

    public ReceivingBox(String boxId, int capacity, long createdAtMillis) {
        if (boxId == null || boxId.isBlank()) {
            throw new IllegalArgumentException("boxId must not be blank");
        }
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be >= 1");
        }
        this.boxId = boxId.trim();
        this.capacity = capacity;
        this.createdAtMillis = createdAtMillis;
    }

    // ------------------------------------------------------------------ queries

    public String boxId() {
        return boxId;
    }

    public int capacity() {
        return capacity;
    }

    public long createdAtMillis() {
        return createdAtMillis;
    }

    public BoxStatus status() {
        return status;
    }

    public boolean isActive() {
        return status == BoxStatus.ACTIVE;
    }

    /** True while the box owns a live address (ACTIVE or SUSPENDED). */
    public boolean isBound() {
        return status.ownsAddress();
    }

    public Optional<String> marketName() {
        return Optional.ofNullable(marketName);
    }

    public Optional<String> suffix() {
        return Optional.ofNullable(suffix);
    }

    public Optional<String> fullAddress() {
        return Optional.ofNullable(fullAddress);
    }

    public Optional<AddressRegistry.Mode> mode() {
        return Optional.ofNullable(mode);
    }

    public Optional<TradeEntityRef> owner() {
        return Optional.ofNullable(owner);
    }

    public Optional<String> stationId() {
        return Optional.ofNullable(stationId);
    }

    /** Quarantine end timestamp; 0 unless the box is {@link BoxStatus#QUARANTINE}. */
    public long quarantineUntilMillis() {
        return quarantineUntilMillis;
    }

    public BoxSnapshot snapshot() {
        return new BoxSnapshot(boxId, marketName, suffix, fullAddress, mode, owner, stationId, status,
                createdAtMillis, quarantineUntilMillis, capacity, List.copyOf(storage.values()));
    }

    // ------------------------------------------------------------------ binding

    /** Selects the market and suffix without external market validation (caller guarantees the market exists). */
    public BoxResult selectMarket(String marketName, String suffix) {
        return selectMarket(marketName, suffix, null);
    }

    /**
     * First binding step: validates and locks the market prefix and picks the suffix.
     * The box must still be UNBOUND. The market name is normalized with
     * {@link NameRegistry#normalize}; if {@code marketExists} is non-null it is tested
     * with the normalized market name and must return true. Calling this again before
     * activation may update the suffix in the same market, but a different market is
     * rejected with {@code market_locked}.
     *
     * <p>Rejection reasons: {@code invalid_state}, {@code invalid_market},
     * {@code market_locked}, {@code market_not_found}, {@code invalid_suffix}.</p>
     */
    public BoxResult selectMarket(String marketName, String suffix, Predicate<String> marketExists) {
        if (status != BoxStatus.UNBOUND) {
            return rejected("invalid_state");
        }
        final String marketKey;
        try {
            marketKey = NameRegistry.normalize(marketName);
        } catch (IllegalArgumentException e) {
            return rejected("invalid_market");
        }
        if (this.marketName != null && !this.marketName.equals(marketKey)) {
            return rejected("market_locked");
        }
        if (marketExists != null) {
            boolean exists;
            try {
                exists = marketExists.test(marketKey);
            } catch (RuntimeException e) {
                exists = false;
            }
            if (!exists) {
                return rejected("market_not_found");
            }
        }
        final String suffixKey;
        try {
            suffixKey = AddressRegistry.normalizeSuffix(suffix);
        } catch (IllegalArgumentException e) {
            return rejected("invalid_suffix");
        }
        this.marketName = marketKey;
        this.suffix = suffixKey;
        this.fullAddress = marketKey + "/" + suffixKey;
        return accepted();
    }

    /**
     * First activation: resolves the station target, registers the address and locks
     * mode, owner and station. The market must already be selected.
     *
     * <p>Rejection reasons: {@code invalid_state} (already bound or quarantined),
     * {@code market_not_selected}, {@code invalid_request}, {@code resolver_error},
     * {@code target_not_found}, {@code target_disconnected}, {@code target_mismatch},
     * {@code mode_owner_mismatch}, or a registry reason such as {@code address_in_use},
     * {@code address_quarantine}, {@code invalid_address}. On any rejection the box
     * stays UNBOUND and the address is not registered.</p>
     */
    public BoxResult activate(BindingTargetResolver resolver, String stationId, long nowMillis,
                              FreightSettings settings, AddressRegistry addresses) {
        if (status != BoxStatus.UNBOUND) {
            return rejected("invalid_state");
        }
        if (marketName == null || suffix == null || fullAddress == null) {
            return rejected("market_not_selected");
        }
        if (resolver == null || addresses == null || settings == null || stationId == null || stationId.isBlank()) {
            return rejected("invalid_request");
        }
        String requestedStation = stationId.trim();
        Optional<BindingTarget> resolved = resolveQuietly(resolver, requestedStation);
        if (resolved == null) {
            return rejected("resolver_error");
        }
        if (resolved.isEmpty()) {
            return rejected("target_not_found");
        }
        BindingTarget target = resolved.get();
        if (!target.connected()) {
            return rejected("target_disconnected");
        }
        if (!target.stationId().equals(requestedStation)) {
            return rejected("target_mismatch");
        }
        if (!BindingTarget.modeMatchesOwner(target.mode(), target.owner())) {
            return rejected("mode_owner_mismatch");
        }
        AddressRegistry.Result bindResult = addresses.bind(marketName, suffix, target.owner(), target.mode(),
                target.stationId(), nowMillis, settings);
        if (!bindResult.accepted()) {
            return rejected(bindResult.reason());
        }
        AddressRegistry.Binding binding = bindResult.binding();
        this.marketName = binding.market();
        this.suffix = binding.suffix();
        this.fullAddress = binding.fullAddress();
        this.mode = binding.mode();
        this.owner = binding.owner();
        this.stationId = binding.stationId();
        this.status = BoxStatus.ACTIVE;
        this.quarantineUntilMillis = 0L;
        return accepted();
    }

    /**
     * Convenience one-shot binding: selects the market, then activates. If anything
     * fails, the box is restored to the exact selection it had before the call
     * (normally none) and remains UNBOUND; no address is left registered.
     */
    public BoxResult bindMarket(String marketName, String suffix, Predicate<String> marketExists,
                                BindingTargetResolver resolver, String stationId, long nowMillis,
                                FreightSettings settings, AddressRegistry addresses) {
        if (status != BoxStatus.UNBOUND) {
            return rejected("invalid_state");
        }
        final String oldMarket = this.marketName;
        final String oldSuffix = this.suffix;
        final String oldFullAddress = this.fullAddress;
        BoxResult selected = selectMarket(marketName, suffix, marketExists);
        if (!selected.accepted()) {
            return selected;
        }
        BoxResult activated = activate(resolver, stationId, nowMillis, settings, addresses);
        if (!activated.accepted()) {
            this.marketName = oldMarket;
            this.suffix = oldSuffix;
            this.fullAddress = oldFullAddress;
            return rejected(activated.reason());
        }
        return activated;
    }

    /** One-shot binding without external market validation (caller guarantees the market exists). */
    public BoxResult bindMarket(String marketName, String suffix, BindingTargetResolver resolver,
                                String stationId, long nowMillis, FreightSettings settings,
                                AddressRegistry addresses) {
        return bindMarket(marketName, suffix, null, resolver, stationId, nowMillis, settings, addresses);
    }

    /**
     * Re-resolves the station target of an already bound box and applies the mode
     * lock rules. See {@link #rebindMode(BindingTarget, long, FreightSettings, AddressRegistry)}.
     */
    public BoxResult rebindMode(BindingTargetResolver resolver, String stationId, long nowMillis,
                                FreightSettings settings, AddressRegistry addresses) {
        if (status != BoxStatus.ACTIVE && status != BoxStatus.SUSPENDED) {
            return rejected("invalid_state");
        }
        if (resolver == null || addresses == null || settings == null || stationId == null || stationId.isBlank()) {
            return rejected("invalid_request");
        }
        String requestedStation = stationId.trim();
        Optional<BindingTarget> resolved = resolveQuietly(resolver, requestedStation);
        if (resolved == null) {
            return rejected("resolver_error");
        }
        if (resolved.isEmpty()) {
            return rejected("target_not_found");
        }
        BindingTarget target = resolved.get();
        if (!target.stationId().equals(requestedStation)) {
            return rejected("target_mismatch");
        }
        return rebindMode(target, nowMillis, settings, addresses);
    }

    /**
     * Verifies an already bound box against a freshly resolved target. The first
     * successful binding locks mode, owner and station:
     * <ul>
     *   <li>a different mode is always rejected with {@code mode_locked} (remove the
     *       box and place a new one to change mode);</li>
     *   <li>a different owner is rejected with {@code owner_locked};</li>
     *   <li>a target for a different station is rejected with {@code station_locked};</li>
     *   <li>a disconnected target is rejected with {@code target_disconnected} (use
     *       {@link #onStationDisconnected} to suspend);</li>
     *   <li>the same connected target is a no-op while ACTIVE and resumes a SUSPENDED
     *       box to ACTIVE through {@link AddressRegistry#resume}.</li>
     * </ul>
     */
    public BoxResult rebindMode(BindingTarget target, long nowMillis, FreightSettings settings,
                                AddressRegistry addresses) {
        if (status != BoxStatus.ACTIVE && status != BoxStatus.SUSPENDED) {
            return rejected("invalid_state");
        }
        if (target == null || addresses == null || settings == null) {
            return rejected("invalid_request");
        }
        if (target.mode() != mode) {
            return rejected("mode_locked");
        }
        if (!target.owner().equals(owner)) {
            return rejected("owner_locked");
        }
        if (!target.stationId().equals(stationId)) {
            return rejected("station_locked");
        }
        if (!target.connected()) {
            return rejected("target_disconnected");
        }
        if (status == BoxStatus.SUSPENDED) {
            AddressRegistry.Result resumed = addresses.resume(fullAddress, nowMillis);
            if (!resumed.accepted()) {
                return rejected(resumed.reason());
            }
            this.status = BoxStatus.ACTIVE;
            this.quarantineUntilMillis = 0L;
        }
        return accepted();
    }

    // ------------------------------------------------------------------ failure / recovery

    /**
     * Station, platform lamp or trade station disconnected: ACTIVE -> SUSPENDED.
     * The address is suspended in the registry (kept reserved, not reusable by other
     * boxes). Idempotent while already SUSPENDED; rejected in any other status.
     */
    public BoxResult onStationDisconnected(long nowMillis, AddressRegistry addresses) {
        if (status == BoxStatus.SUSPENDED) {
            return accepted();
        }
        if (status != BoxStatus.ACTIVE) {
            return rejected("invalid_state");
        }
        if (addresses == null) {
            return rejected("invalid_request");
        }
        AddressRegistry.Result suspended = addresses.suspend(fullAddress, nowMillis);
        if (!suspended.accepted()) {
            return rejected(suspended.reason());
        }
        this.status = BoxStatus.SUSPENDED;
        return accepted();
    }

    /**
     * Station link restored: SUSPENDED -> ACTIVE, resuming the reserved address in
     * the registry. Idempotent while already ACTIVE; rejected in any other status.
     */
    public BoxResult onStationReconnected(long nowMillis, AddressRegistry addresses) {
        if (status == BoxStatus.ACTIVE) {
            return accepted();
        }
        if (status != BoxStatus.SUSPENDED) {
            return rejected("invalid_state");
        }
        if (addresses == null) {
            return rejected("invalid_request");
        }
        AddressRegistry.Result resumed = addresses.resume(fullAddress, nowMillis);
        if (!resumed.accepted()) {
            return rejected(resumed.reason());
        }
        this.status = BoxStatus.ACTIVE;
        this.quarantineUntilMillis = 0L;
        return accepted();
    }

    // ------------------------------------------------------------------ suffix edit / removal

    /**
     * Edits the address suffix while the box is ACTIVE. The old full address enters
     * registry quarantine (24h by default) and the new one must be free inside the
     * same market; on failure (e.g. {@code address_in_use}, {@code invalid_address},
     * {@code not_found}) the box keeps its previous address. Only allowed while
     * ACTIVE; SUSPENDED/UNBOUND/QUARANTINE boxes are rejected with {@code invalid_state}.
     *
     * <p>The market prefix can never change. Packages already stored keep their
     * recorded match state; packages arriving later with the old address are
     * mismatched and retained.</p>
     */
    public BoxResult renameSuffix(String newSuffix, long nowMillis, FreightSettings settings,
                                  AddressRegistry addresses) {
        if (status != BoxStatus.ACTIVE) {
            return rejected("invalid_state");
        }
        if (addresses == null || settings == null) {
            return rejected("invalid_request");
        }
        AddressRegistry.Result renamed = addresses.rename(fullAddress, newSuffix, nowMillis, settings);
        if (!renamed.accepted()) {
            return rejected(renamed.reason());
        }
        AddressRegistry.Binding binding = renamed.binding();
        this.marketName = binding.market();
        this.suffix = binding.suffix();
        this.fullAddress = binding.fullAddress();
        return accepted();
    }

    /**
     * Permanently removes the box: the address enters registry quarantine for the
     * configured window and the box becomes QUARANTINE. Mode, owner, station, market,
     * suffix and full address are kept as history; stored packages are kept for the
     * caller to drop/take (contents must never be swallowed). The box can no longer
     * bind, receive, settle or auto-output; a new {@link ReceivingBox} is required to
     * bind the address again once quarantine expires.
     *
     * <p>Idempotent while already QUARANTINE; UNBOUND boxes are rejected with
     * {@code invalid_state}.</p>
     */
    public BoxResult remove(long nowMillis, FreightSettings settings, AddressRegistry addresses) {
        if (status == BoxStatus.QUARANTINE) {
            return accepted();
        }
        if (status == BoxStatus.UNBOUND) {
            return rejected("invalid_state");
        }
        if (addresses == null || settings == null) {
            return rejected("invalid_request");
        }
        AddressRegistry.Result removed = addresses.remove(fullAddress, nowMillis, settings);
        if (!removed.accepted()) {
            return rejected(removed.reason());
        }
        this.status = BoxStatus.QUARANTINE;
        this.quarantineUntilMillis = removed.binding().quarantineUntilMillis();
        return accepted();
    }

    /**
     * Synchronizes the box after its market was deleted with
     * {@link AddressRegistry#removeMarket(String, long, FreightSettings)}: the
     * registry binding must already be quarantined. The box becomes QUARANTINE using
     * the registry's quarantine timestamp. Rejected with {@code address_not_quarantined}
     * while the registry still shows an active/suspended binding, and with
     * {@code invalid_state} from UNBOUND or {@code not_found} when the registry has no
     * binding for the address.
     */
    public BoxResult onMarketRemoved(AddressRegistry addresses) {
        if (status == BoxStatus.QUARANTINE) {
            return accepted();
        }
        if (status != BoxStatus.ACTIVE && status != BoxStatus.SUSPENDED) {
            return rejected("invalid_state");
        }
        if (addresses == null) {
            return rejected("invalid_request");
        }
        Optional<AddressRegistry.Binding> binding = addresses.find(fullAddress);
        if (binding.isEmpty()) {
            return rejected("not_found");
        }
        if (binding.get().state() != AddressRegistry.State.QUARANTINE) {
            return rejected("address_not_quarantined");
        }
        this.status = BoxStatus.QUARANTINE;
        this.quarantineUntilMillis = binding.get().quarantineUntilMillis();
        return accepted();
    }

    // ------------------------------------------------------------------ storage

    /**
     * Receives a package into the box.
     *
     * <p>Order of checks: box state ({@code box_suspended} when SUSPENDED,
     * {@code invalid_state} when UNBOUND/QUARANTINE), argument validation
     * ({@code blank_id}, {@code blank_order_id}, {@code invalid_address},
     * {@code invalid_request} for a null callback), duplicate package id
     * ({@code duplicate}) and capacity ({@code box_full}). A rejected package is
     * not stored and never triggers settlement.</p>
     *
     * <p>When accepted, the target address is compared with the current full address
     * via {@link BoxAddresses#matches}. Matched packages invoke {@code settlement}
     * exactly once before being stored; the package is stored in every case (success,
     * rejection, exception or null result), with the failure recorded and no retry.
     * Mismatched packages are stored untouched without calling settlement.</p>
     */
    public ReceiveResult receivePackage(String packageId, String orderId, String targetAddress, boolean virtual,
                                        long nowMillis, PackageSettlement settlement) {
        if (status == BoxStatus.SUSPENDED) {
            return ReceiveResult.rejected("box_suspended", packageId, storage.size(), capacity);
        }
        if (status != BoxStatus.ACTIVE) {
            return ReceiveResult.rejected("invalid_state", packageId, storage.size(), capacity);
        }
        if (packageId == null || packageId.isBlank()) {
            return ReceiveResult.rejected("blank_id", packageId, storage.size(), capacity);
        }
        if (orderId == null || orderId.isBlank()) {
            return ReceiveResult.rejected("blank_order_id", packageId, storage.size(), capacity);
        }
        if (targetAddress == null || targetAddress.isBlank()) {
            return ReceiveResult.rejected("invalid_address", packageId, storage.size(), capacity);
        }
        if (settlement == null) {
            return ReceiveResult.rejected("invalid_request", packageId, storage.size(), capacity);
        }
        final String pid = packageId.trim();
        if (storage.containsKey(pid) || pid.equals(settlingId)) {
            return ReceiveResult.rejected("duplicate", pid, storage.size(), capacity);
        }
        if (settlingId != null) {
            return ReceiveResult.rejected("box_busy", pid, storage.size(), capacity);
        }
        if (storage.size() >= capacity) {
            return ReceiveResult.rejected("box_full", pid, storage.size(), capacity);
        }
        final String oid = orderId.trim();
        final String address = targetAddress.trim();

        boolean matched = BoxAddresses.matches(address, fullAddress);
        boolean settlementAttempted = false;
        boolean settled = false;
        String settlementFailure = "";
        if (matched) {
            settlementAttempted = true;
            SettlementOutcome outcome;
            settlingId = pid;
            try {
                outcome = settlement.settle(pid, oid, virtual);
            } catch (RuntimeException e) {
                outcome = SettlementOutcome.failure("settlement_error");
            } finally {
                settlingId = null;
            }
            if (outcome == null) {
                outcome = SettlementOutcome.failure("settlement_null_result");
            }
            settled = outcome.settled();
            settlementFailure = settled ? "" : outcome.reason();
        }
        StoredPackage stored = new StoredPackage(pid, oid, address, virtual, matched, settled,
                settlementFailure, nowMillis);
        storage.put(pid, stored);
        return ReceiveResult.accepted(stored, settlementAttempted, storage.size(), capacity);
    }

    /**
     * Auto-outputs packages whose target address matched this box. Only ACTIVE boxes
     * output; SUSPENDED/QUARANTINE/UNBOUND boxes return an empty list and keep every
     * package. Removes and returns all {@code matched=true} packages in insertion
     * order (including matched packages whose settlement failed, so nothing is
     * swallowed); mismatched packages stay in their slots. Never invokes settlement.
     */
    public List<StoredPackage> autoOutputMatched() {
        return status == BoxStatus.ACTIVE ? extractByMatch(true) : List.of();
    }

    /** Alias of {@link #autoOutputMatched()}: takes only address-matched packages while ACTIVE. */
    public List<StoredPackage> takeMatched() {
        return autoOutputMatched();
    }

    /** Removes and returns mismatched packages (player/vehicle takes misrouted mail away). */
    public List<StoredPackage> extractMismatched() {
        return extractByMatch(false);
    }

    private List<StoredPackage> extractByMatch(boolean matched) {
        if (storage.isEmpty()) {
            return List.of();
        }
        List<StoredPackage> output = null;
        Iterator<StoredPackage> it = storage.values().iterator();
        while (it.hasNext()) {
            StoredPackage pkg = it.next();
            if (pkg.matched() == matched) {
                if (output == null) {
                    output = new ArrayList<>();
                }
                output.add(pkg);
                it.remove();
            }
        }
        return output == null ? List.of() : List.copyOf(output);
    }

    /**
     * Manual extraction of a single package (matched or mismatched) by id. Allowed in
     * any status so players can empty a suspended, removed or re-placed box.
     */
    public Optional<StoredPackage> manualTake(String packageId) {
        if (packageId == null || packageId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(storage.remove(packageId.trim()));
    }

    /** Removes one package by id; returns true when it was present. */
    public boolean removePackage(String packageId) {
        return manualTake(packageId).isPresent();
    }

    /** Removes and returns every stored package (matched and mismatched) in insertion order. */
    public List<StoredPackage> takeAll() {
        List<StoredPackage> output = List.copyOf(storage.values());
        storage.clear();
        return output;
    }

    /** Unmodifiable snapshot of stored packages in insertion order. */
    public List<StoredPackage> storedPackages() {
        return List.copyOf(storage.values());
    }

    public int storedCount() {
        return storage.size();
    }

    public int matchedCount() {
        int count = 0;
        for (StoredPackage pkg : storage.values()) {
            if (pkg.matched()) {
                count++;
            }
        }
        return count;
    }

    public int mismatchedCount() {
        return storage.size() - matchedCount();
    }

    public boolean isFull() {
        return storage.size() >= capacity;
    }

    public Optional<StoredPackage> find(String packageId) {
        if (packageId == null || packageId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(storage.get(packageId.trim()));
    }

    // ------------------------------------------------------------------ internals

    private BoxResult accepted() {
        return BoxResult.accepted(status, fullAddress, quarantineUntilMillis);
    }

    private BoxResult rejected(String reason) {
        return BoxResult.rejected(status, fullAddress, quarantineUntilMillis, reason);
    }

    /**
     * Calls the resolver and distinguishes "threw" (returns null) from "empty" and
     * "present". Never lets an adapter exception escape and corrupt the box.
     */
    private static Optional<BindingTarget> resolveQuietly(BindingTargetResolver resolver, String stationId) {
        Objects.requireNonNull(resolver, "resolver");
        try {
            return resolver.resolve(stationId);
        } catch (RuntimeException e) {
            return null;
        }
    }
}

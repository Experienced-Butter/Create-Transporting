package com.experiencedbutter.villagetransit.freight;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Receiving-box address registry. Full addresses are {@code market/suffix};
 * a suffix is unique inside one market across both village and organization
 * boxes, while the same suffix may exist in another market. Suspended boxes keep
 * their address, removed/renamed addresses stay quarantined for the configured
 * window (24h, aligned with package timeout) before they can be rebound.
 */
public final class AddressRegistry {

    public enum Mode {
        VILLAGE,
        ORGANIZATION
    }

    public enum State {
        /** Bound station is connected; can receive and settle. */
        ACTIVE,
        /** Receiving box still exists, station/plate/trade station disconnected; address reserved. */
        SUSPENDED,
        /** Removed/renamed address; reserved until quarantineUntil. */
        QUARANTINE
    }

    public record Binding(
            String fullAddress,
            String market,
            String suffix,
            TradeEntityRef owner,
            Mode mode,
            String stationId,
            State state,
            long quarantineUntilMillis,
            long updatedAtMillis
    ) {
    }

    public record Result(boolean accepted, Binding binding, String reason) {
        public static Result ok(Binding binding) {
            return new Result(true, binding, "");
        }

        public static Result rejected(String reason) {
            return new Result(false, null, reason);
        }
    }

    private final Map<String, Binding> byFullAddress = new LinkedHashMap<>();

    public static String normalizeSuffix(String raw) {
        return NameRegistry.normalize(raw);
    }

    /** Builds the normalized full address {@code market/suffix}. */
    public static String fullAddress(String market, String suffix) {
        return NameRegistry.normalize(market) + "/" + normalizeSuffix(suffix);
    }

    public Result bind(String market, String suffix, TradeEntityRef owner, Mode mode, String stationId,
                       long nowMillis, FreightSettings settings) {
        final String marketKey;
        final String suffixKey;
        try {
            marketKey = NameRegistry.normalize(market);
            suffixKey = normalizeSuffix(suffix);
        } catch (IllegalArgumentException e) {
            return Result.rejected("invalid_address");
        }
        if (owner == null || mode == null || stationId == null || stationId.isBlank()) {
            return Result.rejected("invalid_request");
        }
        if (mode == Mode.VILLAGE && !owner.isVillage()) {
            return Result.rejected("mode_owner_mismatch");
        }
        if (mode == Mode.ORGANIZATION && !owner.isOrganization()) {
            return Result.rejected("mode_owner_mismatch");
        }
        purgeExpired(nowMillis);
        String full = marketKey + "/" + suffixKey;
        Binding existing = byFullAddress.get(full);
        if (existing != null) {
            if (existing.state() == State.QUARANTINE) {
                return Result.rejected("address_quarantine");
            }
            return Result.rejected("address_in_use");
        }
        Binding binding = new Binding(full, marketKey, suffixKey, owner, mode, stationId.trim(),
                State.ACTIVE, 0L, nowMillis);
        byFullAddress.put(full, binding);
        return Result.ok(binding);
    }

    /** Station disconnected: stop receiving/settling but keep the address reserved. */
    public Result suspend(String fullAddress, long nowMillis) {
        Binding existing = byFullAddress.get(normalizeFullOrNull(fullAddress));
        if (existing == null) {
            return Result.rejected("not_found");
        }
        if (existing.state() == State.SUSPENDED) {
            return Result.ok(existing);
        }
        if (existing.state() != State.ACTIVE) {
            return Result.rejected("not_active");
        }
        Binding updated = copyState(existing, State.SUSPENDED, 0L, nowMillis);
        byFullAddress.put(updated.fullAddress(), updated);
        return Result.ok(updated);
    }

    public Result resume(String fullAddress, long nowMillis) {
        Binding existing = byFullAddress.get(normalizeFullOrNull(fullAddress));
        if (existing == null) {
            return Result.rejected("not_found");
        }
        if (existing.state() == State.ACTIVE) {
            return Result.ok(existing);
        }
        if (existing.state() != State.SUSPENDED) {
            return Result.rejected("not_suspended");
        }
        Binding updated = copyState(existing, State.ACTIVE, 0L, nowMillis);
        byFullAddress.put(updated.fullAddress(), updated);
        return Result.ok(updated);
    }

    /** Receiving box removed / market unbound: quarantine address for 24h, never immediately reusable. */
    public Result remove(String fullAddress, long nowMillis, FreightSettings settings) {
        Binding existing = byFullAddress.get(normalizeFullOrNull(fullAddress));
        if (existing == null) {
            return Result.rejected("not_found");
        }
        if (existing.state() == State.QUARANTINE) {
            return Result.ok(existing);
        }
        long until = nowMillis + settings.addressQuarantineMillis();
        Binding updated = copyState(existing, State.QUARANTINE, until, nowMillis);
        byFullAddress.put(updated.fullAddress(), updated);
        return Result.ok(updated);
    }

    /**
     * Renames the suffix of an active address. The old full address enters quarantine,
     * the new suffix must be free (active/suspended/quarantine-still-running all block it).
     */
    public Result rename(String oldFullAddress, String newSuffix, long nowMillis, FreightSettings settings) {
        purgeExpired(nowMillis);
        String oldKey = normalizeFullOrNull(oldFullAddress);
        Binding existing = byFullAddress.get(oldKey);
        if (existing == null) {
            return Result.rejected("not_found");
        }
        if (existing.state() != State.ACTIVE) {
            return Result.rejected("not_active");
        }
        final String newSuffixKey;
        try {
            newSuffixKey = normalizeSuffix(newSuffix);
        } catch (IllegalArgumentException e) {
            return Result.rejected("invalid_address");
        }
        String newKey = existing.market() + "/" + newSuffixKey;
        if (newKey.equals(oldKey)) {
            return Result.ok(existing);
        }
        if (byFullAddress.containsKey(newKey)) {
            return Result.rejected("address_in_use");
        }
        long until = nowMillis + settings.addressQuarantineMillis();
        Binding quarantinedOld = copyState(existing, State.QUARANTINE, until, nowMillis);
        Binding renamed = new Binding(newKey, existing.market(), newSuffixKey, existing.owner(), existing.mode(),
                existing.stationId(), State.ACTIVE, 0L, nowMillis);
        byFullAddress.put(oldKey, quarantinedOld);
        byFullAddress.put(newKey, renamed);
        return Result.ok(renamed);
    }

    public Optional<Binding> find(String fullAddress) {
        String key = normalizeFullOrNull(fullAddress);
        return key == null ? Optional.empty() : Optional.ofNullable(byFullAddress.get(key));
    }

    public Optional<Binding> findActive(String fullAddress) {
        return find(fullAddress).filter(b -> b.state() == State.ACTIVE);
    }

    public boolean canReceive(String fullAddress) {
        return findActive(fullAddress).isPresent();
    }

    /** Drops quarantine tombstones whose cooldown elapsed; returns how many were released. */
    public int purgeExpired(long nowMillis) {
        int removed = 0;
        var it = byFullAddress.entrySet().iterator();
        while (it.hasNext()) {
            Binding b = it.next().getValue();
            if (b.state() == State.QUARANTINE && nowMillis >= b.quarantineUntilMillis()) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    public List<Binding> forOwner(TradeEntityRef owner) {
        List<Binding> result = new ArrayList<>();
        for (Binding binding : byFullAddress.values()) {
            if (binding.owner().equals(owner)) {
                result.add(binding);
            }
        }
        return Collections.unmodifiableList(result);
    }

    /** Persistence snapshot of every binding (active, suspended and quarantined) in insertion order. */
    public List<Binding> snapshot() {
        return Collections.unmodifiableList(new ArrayList<>(byFullAddress.values()));
    }

    /**
     * Restores bindings from a persisted snapshot (see {@link #snapshot()}).
     * Address format, owner/mode consistency and state timestamps are re-validated
     * so that corrupted data cannot create invalid bindings.
     */
    public static AddressRegistry restoreBindings(Collection<Binding> bindings) {
        if (bindings == null) {
            throw new IllegalArgumentException("bindings must not be null");
        }
        AddressRegistry registry = new AddressRegistry();
        for (Binding binding : bindings) {
            if (binding == null) {
                throw new IllegalArgumentException("binding must not be null");
            }
            final String expectedFull;
            try {
                expectedFull = fullAddress(binding.market(), binding.suffix());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("invalid binding address: " + e.getMessage(), e);
            }
            if (!expectedFull.equals(binding.fullAddress())) {
                throw new IllegalArgumentException(
                        "binding fullAddress does not match market/suffix: " + binding.fullAddress());
            }
            if (binding.owner() == null) {
                throw new IllegalArgumentException("binding owner must not be null");
            }
            if (binding.mode() == null) {
                throw new IllegalArgumentException("binding mode must not be null");
            }
            if (binding.mode() == Mode.VILLAGE && !binding.owner().isVillage()) {
                throw new IllegalArgumentException("binding mode VILLAGE requires a village owner");
            }
            if (binding.mode() == Mode.ORGANIZATION && !binding.owner().isOrganization()) {
                throw new IllegalArgumentException("binding mode ORGANIZATION requires an organization owner");
            }
            if (binding.stationId() == null || binding.stationId().isBlank()) {
                throw new IllegalArgumentException("binding stationId must not be blank");
            }
            if (binding.state() == null) {
                throw new IllegalArgumentException("binding state must not be null");
            }
            if (binding.state() == State.QUARANTINE && binding.quarantineUntilMillis() <= 0L) {
                throw new IllegalArgumentException("quarantined binding needs quarantineUntilMillis > 0");
            }
            if (binding.state() != State.QUARANTINE && binding.quarantineUntilMillis() != 0L) {
                throw new IllegalArgumentException("non-quarantined binding must not carry quarantineUntilMillis");
            }
            if (registry.byFullAddress.containsKey(expectedFull)) {
                throw new IllegalArgumentException("duplicate address binding: " + expectedFull);
            }
            registry.byFullAddress.put(expectedFull, binding);
        }
        return registry;
    }

    /** Quarantines every address of a deleted market. */
    public int removeMarket(String market, long nowMillis, FreightSettings settings) {
        String marketKey;
        try {
            marketKey = NameRegistry.normalize(market);
        } catch (IllegalArgumentException e) {
            return 0;
        }
        int count = 0;
        long until = nowMillis + settings.addressQuarantineMillis();
        for (Map.Entry<String, Binding> e : byFullAddress.entrySet()) {
            Binding b = e.getValue();
            if (b.market().equals(marketKey) && b.state() != State.QUARANTINE) {
                e.setValue(copyState(b, State.QUARANTINE, until, nowMillis));
                count++;
            }
        }
        return count;
    }

    private static Binding copyState(Binding b, State state, long quarantineUntil, long nowMillis) {
        return new Binding(b.fullAddress(), b.market(), b.suffix(), b.owner(), b.mode(), b.stationId(),
                state, quarantineUntil, nowMillis);
    }

    private static String normalizeFullOrNull(String fullAddress) {
        if (fullAddress == null) {
            return null;
        }
        int slash = fullAddress.indexOf('/');
        if (slash <= 0 || slash == fullAddress.length() - 1 || fullAddress.indexOf('/', slash + 1) >= 0) {
            return null;
        }
        try {
            return fullAddress(fullAddress.substring(0, slash), fullAddress.substring(slash + 1));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

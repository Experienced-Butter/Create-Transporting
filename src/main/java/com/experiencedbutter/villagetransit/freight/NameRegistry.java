package com.experiencedbutter.villagetransit.freight;

import java.text.Normalizer;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Global registry for player-created names: markets, organizations and stations.
 * Names are normalized (NFKC, trimmed, collapsed whitespace, case-insensitive),
 * unique across all kinds, and released names stay in a configurable 24h cooldown.
 * Market names are immutable by rule: use delete + recreate, never rename.
 */
public final class NameRegistry {

    public enum Kind {
        MARKET,
        ORGANIZATION,
        STATION
    }

    public record Entry(
            String displayName,
            String normalized,
            Kind kind,
            String ownerId,
            boolean active,
            long cooldownUntilMillis,
            long updatedAtMillis
    ) {
    }

    public record Result(boolean accepted, String normalized, String displayName, String reason, long availableAtMillis) {
        public static Result ok(String normalized, String displayName, long availableAtMillis) {
            return new Result(true, normalized, displayName, "", availableAtMillis);
        }

        public static Result rejected(String normalized, String reason, long availableAtMillis) {
            return new Result(false, normalized, "", reason, availableAtMillis);
        }
    }

    private static final int MAX_NAME_LENGTH = 64;

    private final Map<String, Entry> entries = new LinkedHashMap<>();

    /** Normalizes a free-form name for comparison; throws on blank / illegal input. */
    public static String normalize(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("name must not be null");
        }
        String form = Normalizer.normalize(raw, Normalizer.Form.NFKC).trim().replaceAll("\\s+", " ");
        if (form.isEmpty()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (form.indexOf('/') >= 0) {
            throw new IllegalArgumentException("name must not contain '/'");
        }
        String lower = form.toLowerCase(java.util.Locale.ROOT);
        if (lower.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("name is longer than " + MAX_NAME_LENGTH + " characters");
        }
        return lower;
    }

    public boolean isAvailable(String rawName, long nowMillis) {
        String key = normalize(rawName);
        Entry entry = entries.get(key);
        if (entry == null) {
            return true;
        }
        return !entry.active() && nowMillis >= entry.cooldownUntilMillis();
    }

    /**
     * Returns the blocking time if the normalized name is unavailable, otherwise 0.
     */
    public long unavailableUntil(String rawName, long nowMillis) {
        String key = normalize(rawName);
        Entry entry = entries.get(key);
        if (entry == null) {
            return 0L;
        }
        if (entry.active()) {
            return Long.MAX_VALUE;
        }
        return nowMillis < entry.cooldownUntilMillis() ? entry.cooldownUntilMillis() : 0L;
    }

    public Result reserve(Kind kind, String rawName, String ownerId, long nowMillis, FreightSettings settings) {
        if (kind == null || ownerId == null || ownerId.isBlank()) {
            return Result.rejected("", "invalid_request", 0L);
        }
        final String normalized;
        final String display;
        try {
            normalized = normalize(rawName);
            display = Normalizer.normalize(rawName, Normalizer.Form.NFKC).trim().replaceAll("\\s+", " ");
        } catch (IllegalArgumentException e) {
            return Result.rejected("", "invalid_name", 0L);
        }
        Entry existing = entries.get(normalized);
        if (existing != null) {
            if (existing.active()) {
                return Result.rejected(normalized, "in_use", Long.MAX_VALUE);
            }
            if (nowMillis < existing.cooldownUntilMillis()) {
                return Result.rejected(normalized, "cooldown", existing.cooldownUntilMillis());
            }
        }
        Entry entry = new Entry(display, normalized, kind, ownerId.trim(), true, 0L, nowMillis);
        entries.put(normalized, entry);
        return Result.ok(normalized, display, 0L);
    }

    /**
     * Renames an organization or station. Market names are immutable and are explicitly rejected;
     * a market must be deleted and recreated instead. The old name enters cooldown.
     */
    public Result rename(Kind kind, String oldRawName, String newRawName, String ownerId, long nowMillis,
                         FreightSettings settings) {
        if (kind == Kind.MARKET) {
            return Result.rejected("", "market_name_immutable", Long.MAX_VALUE);
        }
        final String oldKey;
        final String newKey;
        final String newDisplay;
        try {
            oldKey = normalize(oldRawName);
            newKey = normalize(newRawName);
            newDisplay = Normalizer.normalize(newRawName, Normalizer.Form.NFKC).trim().replaceAll("\\s+", " ");
        } catch (IllegalArgumentException e) {
            return Result.rejected("", "invalid_name", 0L);
        }
        Entry oldEntry = entries.get(oldKey);
        if (oldEntry == null || !oldEntry.active()) {
            return Result.rejected(oldKey, "not_found", 0L);
        }
        if (oldEntry.kind() != kind) {
            return Result.rejected(oldKey, "wrong_kind", 0L);
        }
        if (ownerId != null && !ownss(oldEntry, ownerId)) {
            return Result.rejected(oldKey, "not_owner", 0L);
        }
        if (newKey.equals(oldKey)) {
            return Result.ok(newKey, oldEntry.displayName(), 0L);
        }
        Entry newExisting = entries.get(newKey);
        if (newExisting != null) {
            if (newExisting.active()) {
                return Result.rejected(newKey, "in_use", Long.MAX_VALUE);
            }
            if (nowMillis < newExisting.cooldownUntilMillis()) {
                return Result.rejected(newKey, "cooldown", newExisting.cooldownUntilMillis());
            }
        }
        long cooldownUntil = nowMillis + settings.nameCooldownMillis();
        entries.put(oldKey, new Entry(oldEntry.displayName(), oldKey, oldEntry.kind(), oldEntry.ownerId(),
                false, cooldownUntil, nowMillis));
        Entry renamed = new Entry(newDisplay, newKey, kind, oldEntry.ownerId(), true, 0L, nowMillis);
        entries.put(newKey, renamed);
        return Result.ok(newKey, newDisplay, 0L);
    }

    /** Releases a name into the global cooldown; it cannot be reused before cooldownUntil. */
    public Result release(Kind kind, String rawName, String ownerId, long nowMillis, FreightSettings settings) {
        final String key;
        try {
            key = normalize(rawName);
        } catch (IllegalArgumentException e) {
            return Result.rejected("", "invalid_name", 0L);
        }
        Entry entry = entries.get(key);
        if (entry == null || !entry.active()) {
            return Result.rejected(key, "not_found", 0L);
        }
        if (kind != null && entry.kind() != kind) {
            return Result.rejected(key, "wrong_kind", 0L);
        }
        if (ownerId != null && !ownss(entry, ownerId)) {
            return Result.rejected(key, "not_owner", 0L);
        }
        long until = nowMillis + settings.nameCooldownMillis();
        entries.put(key, new Entry(entry.displayName(), key, entry.kind(), entry.ownerId(),
                false, until, nowMillis));
        return Result.ok(key, entry.displayName(), until);
    }

    public Optional<Entry> find(String rawName) {
        try {
            return Optional.ofNullable(entries.get(normalize(rawName)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public Map<String, Entry> snapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(entries));
    }

    /**
     * Restores a registry from a persisted snapshot (see {@link #snapshot()}).
     * All invariants enforced by reserve/rename/release are re-validated so that
     * corrupted or hand-edited data cannot produce invalid entries. Released
     * (inactive) entries are restored with their cooldown timestamps intact.
     */
    public static NameRegistry restoreEntries(Collection<Entry> entries) {
        if (entries == null) {
            throw new IllegalArgumentException("entries must not be null");
        }
        NameRegistry registry = new NameRegistry();
        for (Entry entry : entries) {
            if (entry == null) {
                throw new IllegalArgumentException("entry must not be null");
            }
            if (entry.displayName() == null || entry.displayName().isBlank()) {
                throw new IllegalArgumentException("entry displayName must not be blank");
            }
            final String normalizedKey;
            try {
                normalizedKey = normalize(entry.normalized());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("invalid entry normalized name: " + e.getMessage(), e);
            }
            if (!normalizedKey.equals(entry.normalized())) {
                throw new IllegalArgumentException("entry normalized name is not normalized: " + entry.normalized());
            }
            final String displayKey;
            try {
                displayKey = normalize(entry.displayName());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("invalid entry displayName: " + e.getMessage(), e);
            }
            if (!displayKey.equals(normalizedKey)) {
                throw new IllegalArgumentException(
                        "entry displayName does not normalize to its key: " + entry.displayName());
            }
            if (entry.kind() == null) {
                throw new IllegalArgumentException("entry kind must not be null");
            }
            if (entry.ownerId() == null || entry.ownerId().isBlank()) {
                throw new IllegalArgumentException("entry ownerId must not be blank");
            }
            if (entry.cooldownUntilMillis() < 0L) {
                throw new IllegalArgumentException("entry cooldownUntilMillis must be >= 0");
            }
            if (entry.active() && entry.cooldownUntilMillis() != 0L) {
                throw new IllegalArgumentException("active name entry must not carry a cooldown: " + normalizedKey);
            }
            if (registry.entries.containsKey(normalizedKey)) {
                throw new IllegalArgumentException("duplicate name entry: " + normalizedKey);
            }
            registry.entries.put(normalizedKey, entry);
        }
        return registry;
    }

    private static boolean ownss(Entry entry, String ownerId) {
        return entry.ownerId() != null && entry.ownerId().equals(ownerId.trim());
    }
}

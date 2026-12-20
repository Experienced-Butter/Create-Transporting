package com.experiencedbutter.villagetransit.freight;

import java.util.Collections;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A player trade organization. Membership, leadership and payment weights are
 * owned entirely by this mod; FTB Teams is only an optional convenience layer
 * and never defines the organization boundary.
 *
 * <p>Weights are expressed in basis points (10000 = 100%). A snapshot is taken
 * whenever an order is locked, so later weight changes only affect future orders.</p>
 */
public final class TradeOrganization {

    private final String id;
    private final String name;
    private final String leaderId;
    private final LinkedHashSet<String> members = new LinkedHashSet<>();
    private final LinkedHashMap<String, Integer> weightsBasisPoints = new LinkedHashMap<>();
    private AutoAcceptRules autoAcceptRules = AutoAcceptRules.disabled();
    private boolean dissolved;

    public TradeOrganization(String id, String name, String leaderId) {
        if (id == null || id.isBlank() || name == null || name.isBlank() || leaderId == null || leaderId.isBlank()) {
            throw new IllegalArgumentException("id, name and leaderId must not be blank");
        }
        this.id = id.trim();
        this.name = name.trim();
        this.leaderId = leaderId.trim();
        this.members.add(this.leaderId);
        this.weightsBasisPoints.put(this.leaderId, 10_000);
    }

    /**
     * Restores an organization from a persisted snapshot. The leader must be a
     * member, weights must cover exactly the members, be non-negative and sum to
     * 10000 basis points, mirroring the invariants of addMember/setWeightsAs.
     */
    public static TradeOrganization restore(String id, String name, String leaderId, Collection<String> members,
                                            Map<String, Integer> weightsBasisPoints,
                                            AutoAcceptRules autoAcceptRules, boolean dissolved) {
        if (autoAcceptRules == null) {
            throw new IllegalArgumentException("autoAcceptRules must not be null");
        }
        TradeOrganization org = new TradeOrganization(id, name, leaderId);
        if (members == null || members.isEmpty()) {
            throw new IllegalArgumentException("members must not be empty");
        }
        LinkedHashSet<String> restoredMembers = new LinkedHashSet<>();
        for (String member : members) {
            if (member == null || member.isBlank()) {
                throw new IllegalArgumentException("member id must not be blank");
            }
            restoredMembers.add(member.trim());
        }
        if (!restoredMembers.contains(org.leaderId)) {
            throw new IllegalArgumentException("members must include the leader: " + org.leaderId);
        }
        if (weightsBasisPoints == null || weightsBasisPoints.isEmpty()) {
            throw new IllegalArgumentException("weights must not be empty");
        }
        LinkedHashMap<String, Integer> restoredWeights = new LinkedHashMap<>();
        int sum = 0;
        for (var e : weightsBasisPoints.entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank()) {
                throw new IllegalArgumentException("weight id must not be blank");
            }
            String key = e.getKey().trim();
            if (!restoredMembers.contains(key)) {
                throw new IllegalArgumentException("weight for non-member: " + key);
            }
            if (e.getValue() == null || e.getValue() < 0) {
                throw new IllegalArgumentException("invalid weight for: " + key);
            }
            if (restoredWeights.put(key, e.getValue()) != null) {
                throw new IllegalArgumentException("duplicate weight for: " + key);
            }
            sum += e.getValue();
        }
        if (sum != 10_000) {
            throw new IllegalArgumentException("weights must sum to 10000 basis points, got " + sum);
        }
        for (String member : restoredMembers) {
            if (!restoredWeights.containsKey(member)) {
                throw new IllegalArgumentException("missing weight for member: " + member);
            }
        }
        org.members.clear();
        org.members.addAll(restoredMembers);
        org.weightsBasisPoints.clear();
        org.weightsBasisPoints.putAll(restoredWeights);
        org.autoAcceptRules = autoAcceptRules;
        org.dissolved = dissolved;
        return org;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String leaderId() {
        return leaderId;
    }

    public Set<String> members() {
        return Collections.unmodifiableSet(members);
    }

    public Map<String, Integer> weightsBasisPoints() {
        return Collections.unmodifiableMap(weightsBasisPoints);
    }

    public boolean isDissolved() {
        return dissolved;
    }

    public boolean addMember(String playerId) {
        if (dissolved || playerId == null || playerId.isBlank()) {
            return false;
        }
        String trimmed = playerId.trim();
        if (!members.add(trimmed)) {
            return false;
        }
        weightsBasisPoints.putIfAbsent(trimmed, 0);
        return true;
    }

    public boolean removeMember(String playerId) {
        if (dissolved || playerId == null) {
            return false;
        }
        String trimmed = playerId.trim();
        if (trimmed.equals(leaderId) || !members.remove(trimmed)) {
            return false;
        }
        weightsBasisPoints.remove(trimmed);
        return true;
    }

    /**
     * Only the leader may change the payment split. Weights must cover current
     * members (no unknown ids), be non-negative, and sum to exactly 10000.
     */
    public boolean setWeightsAs(String callerId, Map<String, Integer> newWeightsBasisPoints) {
        if (dissolved || callerId == null || !callerId.trim().equals(leaderId)) {
            return false;
        }
        if (!validWeights(newWeightsBasisPoints)) {
            return false;
        }
        weightsBasisPoints.clear();
        weightsBasisPoints.putAll(newWeightsBasisPoints);
        // Members without an explicit entry get 0 so every member appears in snapshots.
        for (String member : members) {
            weightsBasisPoints.putIfAbsent(member, 0);
        }
        return true;
    }

    /** Snapshot used when an order is locked; safe to retain after later weight edits. */
    public Map<String, Integer> snapshotWeights() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(weightsBasisPoints));
    }

    public AutoAcceptRules autoAcceptRules() {
        return autoAcceptRules;
    }

    public void setAutoAcceptRules(AutoAcceptRules rules) {
        this.autoAcceptRules = Objects.requireNonNull(rules, "rules");
    }

    public boolean shouldAutoAccept(long unitPrice, long totalReward, String market, String category) {
        return !dissolved && autoAcceptRules.matches(unitPrice, totalReward, market, category);
    }

    /** Splits an amount of currency among members according to a weight snapshot. */
    public static Map<String, Long> splitPayment(long amount, Map<String, Integer> weightSnapshot) {
        if (amount < 0L) {
            throw new IllegalArgumentException("amount must be >= 0");
        }
        if (weightSnapshot == null || weightSnapshot.isEmpty()) {
            return Map.of();
        }
        int sum = 0;
        for (Integer bp : weightSnapshot.values()) {
            if (bp == null || bp < 0) {
                throw new IllegalArgumentException("negative weight");
            }
            sum += bp;
        }
        if (sum != 10_000) {
            throw new IllegalArgumentException("snapshot weights must sum to 10000, got " + sum);
        }
        Map<String, Long> result = new LinkedHashMap<>();
        Map<String, Long> remainders = new LinkedHashMap<>();
        long allocated = 0L;
        for (var e : weightSnapshot.entrySet()) {
            long exact = amount * (long) e.getValue();
            long base = exact / 10_000L;
            result.put(e.getKey(), base);
            remainders.put(e.getKey(), exact % 10_000L);
            allocated += base;
        }
        long leftover = amount - allocated;
        // Largest remainder first; ties broken by snapshot iteration order.
        while (leftover > 0L) {
            String best = null;
            long bestRem = -1L;
            for (var e : remainders.entrySet()) {
                if (e.getValue() > bestRem) {
                    bestRem = e.getValue();
                    best = e.getKey();
                }
            }
            if (best == null) {
                break;
            }
            result.put(best, result.get(best) + 1L);
            remainders.put(best, -1L);
            leftover--;
        }
        return Collections.unmodifiableMap(result);
    }

    private boolean validWeights(Map<String, Integer> weights) {
        if (weights == null || weights.isEmpty()) {
            return false;
        }
        int sum = 0;
        for (var e : weights.entrySet()) {
            if (e.getKey() == null || !members.contains(e.getKey().trim())) {
                return false;
            }
            if (e.getValue() == null || e.getValue() < 0) {
                return false;
            }
            sum += e.getValue();
        }
        return sum == 10_000;
    }

    /** Automatic order acceptance thresholds configured by the organization leader. */
    public record AutoAcceptRules(
            boolean enabled,
            long minUnitPrice,
            long minTotalReward,
            Set<String> allowedMarkets,
            Set<String> allowedCategories
    ) {
        public AutoAcceptRules {
            allowedMarkets = allowedMarkets == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(allowedMarkets));
            allowedCategories = allowedCategories == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(allowedCategories));
        }

        public static AutoAcceptRules disabled() {
            return new AutoAcceptRules(false, 0L, 0L, Set.of(), Set.of());
        }

        public boolean matches(long unitPrice, long totalReward, String market, String category) {
            if (!enabled) {
                return false;
            }
            if (unitPrice < minUnitPrice || totalReward < minTotalReward) {
                return false;
            }
            if (!allowedMarkets.isEmpty() && (market == null || !allowedMarkets.contains(market))) {
                return false;
            }
            return allowedCategories.isEmpty() || (category != null && allowedCategories.contains(category));
        }
    }
}

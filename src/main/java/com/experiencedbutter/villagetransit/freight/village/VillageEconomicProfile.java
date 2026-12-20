package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.freight.TradeEntityRef;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Census snapshot of one village's economy (v0.4-RULES 5.1). It is pure data
 * so orders can be generated from the last saved profile even while the
 * village chunks are unloaded.
 *
 * <p>Validation rules:</p>
 * <ul>
 *   <li>{@code villageId} not blank (trimmed);</li>
 *   <li>{@code population >= 0};</li>
 *   <li>{@code professionCounts} not null, no null keys/values, every count
 *       {@code >= 0}, and the sum of all counts must not exceed
 *       {@code population} (unlisted residents are simply implicit
 *       {@link VillageProfession#NONE} villagers). Zero counts are dropped
 *       from the stored map; iteration order is the enum declaration order;</li>
 *   <li>{@code biome} not null;</li>
 *   <li>{@code joinedMarkets}: blank entries are rejected; order is kept;</li>
 *   <li>{@code lastCensusMillis >= 0}.</li>
 * </ul>
 *
 * <p>A profile is {@link #isActive() active} when it has residents
 * ({@code population > 0}), a valid receiving box and at least one joined
 * market. Only active profiles generate orders; village-to-village trade
 * additionally requires a shared market.</p>
 */
public record VillageEconomicProfile(
        String villageId,
        int population,
        Map<VillageProfession, Integer> professionCounts,
        BiomeCategory biome,
        Set<String> joinedMarkets,
        boolean hasValidReceivingBox,
        long lastCensusMillis
) {

    public VillageEconomicProfile {
        if (villageId == null || villageId.isBlank()) {
            throw new IllegalArgumentException("villageId must not be blank");
        }
        villageId = villageId.trim();
        if (population < 0) {
            throw new IllegalArgumentException("population must be >= 0");
        }
        if (professionCounts == null) {
            throw new IllegalArgumentException("professionCounts must not be null");
        }
        Objects.requireNonNull(biome, "biome");
        Map<VillageProfession, Integer> copy = new EnumMap<>(VillageProfession.class);
        long total = 0L;
        for (Map.Entry<VillageProfession, Integer> entry : professionCounts.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                throw new IllegalArgumentException("professionCounts must not contain null keys or values");
            }
            int count = entry.getValue();
            if (count < 0) {
                throw new IllegalArgumentException("profession count for " + entry.getKey() + " must be >= 0");
            }
            if (count > 0) {
                copy.put(entry.getKey(), count);
                total += count;
            }
        }
        if (total > population) {
            throw new IllegalArgumentException(
                    "profession counts sum " + total + " exceeds population " + population);
        }
        professionCounts = Collections.unmodifiableMap(copy);

        Set<String> markets = new LinkedHashSet<>();
        if (joinedMarkets != null) {
            for (String market : joinedMarkets) {
                if (market == null || market.isBlank()) {
                    throw new IllegalArgumentException("market names must not be blank");
                }
                markets.add(market.trim());
            }
        }
        joinedMarkets = Collections.unmodifiableSet(markets);

        if (lastCensusMillis < 0L) {
            throw new IllegalArgumentException("lastCensusMillis must be >= 0");
        }
    }

    /** Headcount of one profession; {@code 0} when absent or {@code null}. */
    public int count(VillageProfession profession) {
        if (profession == null) {
            return 0;
        }
        return professionCounts.getOrDefault(profession, 0);
    }

    /** Villagers with a productive profession (excludes NONE / UNEMPLOYED / NITWIT). */
    public int employedCount() {
        int sum = 0;
        for (Map.Entry<VillageProfession, Integer> entry : professionCounts.entrySet()) {
            if (entry.getKey().isEmployed()) {
                sum += entry.getValue();
            }
        }
        return sum;
    }

    /** Sum of every listed profession count (including NONE / UNEMPLOYED / NITWIT). */
    public int totalProfessionCount() {
        int sum = 0;
        for (int count : professionCounts.values()) {
            sum += count;
        }
        return sum;
    }

    /** Residents not listed under any profession bucket. */
    public int idleCount() {
        return population - totalProfessionCount();
    }

    /** Number of distinct productive professions present (drives order count bonus). */
    public int distinctEmployedProfessions() {
        int distinct = 0;
        for (Map.Entry<VillageProfession, Integer> entry : professionCounts.entrySet()) {
            if (entry.getKey().isEmployed() && entry.getValue() > 0) {
                distinct++;
            }
        }
        return distinct;
    }

    /**
     * Active trading profile: residents, a valid receiving box and at least one
     * joined market. Inactive profiles produce no orders.
     */
    public boolean isActive() {
        return population > 0 && hasValidReceivingBox && !joinedMarkets.isEmpty();
    }

    /** Village trade party reference for this profile. */
    public TradeEntityRef villageRef() {
        return TradeEntityRef.village(villageId);
    }

    /** True when both villages joined the given market (exact trimmed name comparison). */
    public boolean sharesMarket(VillageEconomicProfile other, String market) {
        if (other == null || market == null) {
            return false;
        }
        String m = market.trim();
        return joinedMarkets.contains(m) && other.joinedMarkets.contains(m);
    }

    /** Markets joined by both villages, in this profile's market order. */
    public Set<String> sharedMarkets(VillageEconomicProfile other) {
        if (other == null) {
            return Set.of();
        }
        Set<String> shared = new LinkedHashSet<>();
        for (String market : joinedMarkets) {
            if (other.joinedMarkets.contains(market)) {
                shared.add(market);
            }
        }
        return Collections.unmodifiableSet(shared);
    }

    public static Builder builder(String villageId) {
        return new Builder(villageId);
    }

    /** Small builder to keep tests and census code readable. */
    public static final class Builder {
        private final String villageId;
        private int population;
        private final Map<VillageProfession, Integer> professionCounts = new EnumMap<>(VillageProfession.class);
        private BiomeCategory biome = BiomeCategory.GENERIC;
        private final Set<String> joinedMarkets = new LinkedHashSet<>();
        private boolean hasValidReceivingBox = true;
        private long lastCensusMillis;

        private Builder(String villageId) {
            this.villageId = villageId;
        }

        public Builder population(int population) {
            this.population = population;
            return this;
        }

        public Builder profession(VillageProfession profession, int count) {
            Objects.requireNonNull(profession, "profession");
            professionCounts.put(profession, count);
            return this;
        }

        public Builder biome(BiomeCategory biome) {
            this.biome = Objects.requireNonNull(biome, "biome");
            return this;
        }

        public Builder markets(String... markets) {
            if (markets != null) {
                for (String market : markets) {
                    if (market != null) {
                        joinedMarkets.add(market);
                    }
                }
            }
            return this;
        }

        public Builder hasValidReceivingBox(boolean hasValidReceivingBox) {
            this.hasValidReceivingBox = hasValidReceivingBox;
            return this;
        }

        public Builder lastCensusMillis(long lastCensusMillis) {
            this.lastCensusMillis = lastCensusMillis;
            return this;
        }

        public VillageEconomicProfile build() {
            return new VillageEconomicProfile(villageId, population, professionCounts, biome, joinedMarkets,
                    hasValidReceivingBox, lastCensusMillis);
        }
    }
}

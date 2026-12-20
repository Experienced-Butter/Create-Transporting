package com.experiencedbutter.villagetransit.freight.village;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Configurable biome-id to {@link BiomeCategory} mapper.
 *
 * <p>Resolution order (first hit wins):</p>
 * <ol>
 *   <li>exact biome id (e.g. {@code minecraft:plains}, {@code mymod:oasis});</li>
 *   <li>biome tags passed by the caller (e.g. {@code minecraft:is_taiga});</li>
 *   <li>keywords declared with {@link Builder#keywordFirst(String, BiomeCategory)}
 *       (checked before the built-in keyword table);</li>
 *   <li>built-in keyword table (only when {@link Builder#withDefaultRules()} was used);</li>
 *   <li>keywords declared with {@link Builder#keyword(String, BiomeCategory)};</li>
 *   <li>otherwise {@link BiomeCategory#GENERIC}.</li>
 * </ol>
 *
 * <p>Keyword matching is a case-insensitive substring test on the biome path
 * (everything after the namespace), so it also classifies modded biomes whose
 * ids contain familiar words (e.g. {@code mymod:frozen_forest}). Use exact ids
 * or {@code keywordFirst} to override the built-in guesses.</p>
 */
public final class BiomeCategoryResolver {

    /** One ordered keyword rule. */
    public record KeywordRule(String keyword, BiomeCategory category) {
        public KeywordRule {
            if (keyword == null || keyword.isBlank()) {
                throw new IllegalArgumentException("keyword must not be blank");
            }
            Objects.requireNonNull(category, "category");
            keyword = keyword.trim().toLowerCase(Locale.ROOT);
        }
    }

    private static final BiomeCategoryResolver DEFAULTS = builder().withDefaultRules().build();

    private final Map<String, BiomeCategory> exactIds;
    private final Map<String, BiomeCategory> tags;
    private final List<KeywordRule> leadingKeywords;
    private final List<KeywordRule> defaultKeywords;
    private final List<KeywordRule> trailingKeywords;

    private BiomeCategoryResolver(Builder builder) {
        this.exactIds = Collections.unmodifiableMap(new LinkedHashMap<>(builder.exactIds));
        this.tags = Collections.unmodifiableMap(new LinkedHashMap<>(builder.tags));
        this.leadingKeywords = List.copyOf(builder.leadingKeywords);
        this.defaultKeywords = List.copyOf(builder.defaultKeywords);
        this.trailingKeywords = List.copyOf(builder.trailingKeywords);
    }

    /** Shared default resolver (vanilla ids, vanilla biome tags, keyword fallback). */
    public static BiomeCategoryResolver defaults() {
        return DEFAULTS;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Resolves a biome id without biome tags. */
    public BiomeCategory resolve(String biomeId) {
        return resolve(biomeId, Set.of());
    }

    /**
     * Resolves a biome id, optionally using the biome's tags.
     *
     * @param biomeId   full or namespaced biome id (may be {@code null})
     * @param biomeTags tags of that biome, with or without leading {@code '#'}
     *                  (may be {@code null})
     */
    public BiomeCategory resolve(String biomeId, Set<String> biomeTags) {
        String id = normalizeBiomeId(biomeId);
        if (id.isEmpty()) {
            return BiomeCategory.GENERIC;
        }
        BiomeCategory hit = exactIds.get(id);
        if (hit != null) {
            return hit;
        }
        if (biomeTags != null) {
            for (String tag : biomeTags) {
                String key = normalizeTag(tag);
                if (!key.isEmpty()) {
                    hit = tags.get(key);
                    if (hit != null) {
                        return hit;
                    }
                }
            }
        }
        String path = stripNamespace(id);
        for (KeywordRule rule : leadingKeywords) {
            if (path.contains(rule.keyword())) {
                return rule.category();
            }
        }
        for (KeywordRule rule : defaultKeywords) {
            if (path.contains(rule.keyword())) {
                return rule.category();
            }
        }
        for (KeywordRule rule : trailingKeywords) {
            if (path.contains(rule.keyword())) {
                return rule.category();
            }
        }
        return BiomeCategory.GENERIC;
    }

    private static String normalizeBiomeId(String raw) {
        if (raw == null) {
            return "";
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        if (key.startsWith("#")) {
            key = key.substring(1);
        }
        if (key.isEmpty()) {
            return "";
        }
        return key.indexOf(':') >= 0 ? key : "minecraft:" + key;
    }

    private static String normalizeTag(String raw) {
        if (raw == null) {
            return "";
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        if (key.startsWith("#")) {
            key = key.substring(1);
        }
        if (key.isEmpty()) {
            return "";
        }
        return key.indexOf(':') >= 0 ? key : "minecraft:" + key;
    }

    private static String stripNamespace(String id) {
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }

    /** Builder for a custom resolver. */
    public static final class Builder {
        private final Map<String, BiomeCategory> exactIds = new LinkedHashMap<>();
        private final Map<String, BiomeCategory> tags = new LinkedHashMap<>();
        private final List<KeywordRule> leadingKeywords = new ArrayList<>();
        private final List<KeywordRule> defaultKeywords = new ArrayList<>();
        private final List<KeywordRule> trailingKeywords = new ArrayList<>();

        private Builder() {
        }

        /** Loads the built-in vanilla biome ids, biome tags and keyword table. */
        public Builder withDefaultRules() {
            exactIds.put("minecraft:plains", BiomeCategory.AGRICULTURAL);
            exactIds.put("minecraft:sunflower_plains", BiomeCategory.AGRICULTURAL);
            exactIds.put("minecraft:savanna", BiomeCategory.AGRICULTURAL);
            exactIds.put("minecraft:savanna_plateau", BiomeCategory.AGRICULTURAL);
            exactIds.put("minecraft:windswept_savanna", BiomeCategory.AGRICULTURAL);
            exactIds.put("minecraft:desert", BiomeCategory.DESERT_BADLANDS);
            exactIds.put("minecraft:badlands", BiomeCategory.DESERT_BADLANDS);
            exactIds.put("minecraft:eroded_badlands", BiomeCategory.DESERT_BADLANDS);
            exactIds.put("minecraft:wooded_badlands", BiomeCategory.DESERT_BADLANDS);
            exactIds.put("minecraft:taiga", BiomeCategory.TAIGA_SNOW);
            exactIds.put("minecraft:snowy_taiga", BiomeCategory.TAIGA_SNOW);
            exactIds.put("minecraft:old_growth_pine_taiga", BiomeCategory.TAIGA_SNOW);
            exactIds.put("minecraft:old_growth_spruce_taiga", BiomeCategory.TAIGA_SNOW);
            exactIds.put("minecraft:snowy_plains", BiomeCategory.TAIGA_SNOW);
            exactIds.put("minecraft:ice_spikes", BiomeCategory.TAIGA_SNOW);
            exactIds.put("minecraft:grove", BiomeCategory.TAIGA_SNOW);
            exactIds.put("minecraft:snowy_slopes", BiomeCategory.TAIGA_SNOW);
            exactIds.put("minecraft:forest", BiomeCategory.FOREST_JUNGLE);
            exactIds.put("minecraft:birch_forest", BiomeCategory.FOREST_JUNGLE);
            exactIds.put("minecraft:old_growth_birch_forest", BiomeCategory.FOREST_JUNGLE);
            exactIds.put("minecraft:dark_forest", BiomeCategory.FOREST_JUNGLE);
            exactIds.put("minecraft:flower_forest", BiomeCategory.FOREST_JUNGLE);
            exactIds.put("minecraft:jungle", BiomeCategory.FOREST_JUNGLE);
            exactIds.put("minecraft:sparse_jungle", BiomeCategory.FOREST_JUNGLE);
            exactIds.put("minecraft:bamboo_jungle", BiomeCategory.FOREST_JUNGLE);
            exactIds.put("minecraft:cherry_grove", BiomeCategory.FOREST_JUNGLE);
            exactIds.put("minecraft:meadow", BiomeCategory.MOUNTAIN_STONE);
            exactIds.put("minecraft:stony_peaks", BiomeCategory.MOUNTAIN_STONE);
            exactIds.put("minecraft:jagged_peaks", BiomeCategory.MOUNTAIN_STONE);
            exactIds.put("minecraft:frozen_peaks", BiomeCategory.MOUNTAIN_STONE);
            exactIds.put("minecraft:windswept_hills", BiomeCategory.MOUNTAIN_STONE);
            exactIds.put("minecraft:windswept_gravelly_hills", BiomeCategory.MOUNTAIN_STONE);
            exactIds.put("minecraft:stony_shore", BiomeCategory.OCEAN_BEACH);
            exactIds.put("minecraft:beach", BiomeCategory.OCEAN_BEACH);
            exactIds.put("minecraft:snowy_beach", BiomeCategory.OCEAN_BEACH);
            for (String ocean : List.of("ocean", "deep_ocean", "warm_ocean", "lukewarm_ocean",
                    "cold_ocean", "deep_cold_ocean", "frozen_ocean", "deep_frozen_ocean")) {
                exactIds.put("minecraft:" + ocean, BiomeCategory.OCEAN_BEACH);
            }

            tags.put("minecraft:is_badlands", BiomeCategory.DESERT_BADLANDS);
            tags.put("minecraft:is_taiga", BiomeCategory.TAIGA_SNOW);
            tags.put("minecraft:is_forest", BiomeCategory.FOREST_JUNGLE);
            tags.put("minecraft:is_jungle", BiomeCategory.FOREST_JUNGLE);
            tags.put("minecraft:is_mountain", BiomeCategory.MOUNTAIN_STONE);
            tags.put("minecraft:is_hill", BiomeCategory.MOUNTAIN_STONE);
            tags.put("minecraft:is_ocean", BiomeCategory.OCEAN_BEACH);
            tags.put("minecraft:is_beach", BiomeCategory.OCEAN_BEACH);
            tags.put("minecraft:is_savanna", BiomeCategory.AGRICULTURAL);

            defaultKeywords.add(new KeywordRule("ocean", BiomeCategory.OCEAN_BEACH));
            defaultKeywords.add(new KeywordRule("beach", BiomeCategory.OCEAN_BEACH));
            defaultKeywords.add(new KeywordRule("coast", BiomeCategory.OCEAN_BEACH));
            defaultKeywords.add(new KeywordRule("shore", BiomeCategory.OCEAN_BEACH));
            defaultKeywords.add(new KeywordRule("desert", BiomeCategory.DESERT_BADLANDS));
            defaultKeywords.add(new KeywordRule("badlands", BiomeCategory.DESERT_BADLANDS));
            defaultKeywords.add(new KeywordRule("mesa", BiomeCategory.DESERT_BADLANDS));
            defaultKeywords.add(new KeywordRule("taiga", BiomeCategory.TAIGA_SNOW));
            defaultKeywords.add(new KeywordRule("snow", BiomeCategory.TAIGA_SNOW));
            defaultKeywords.add(new KeywordRule("frozen", BiomeCategory.TAIGA_SNOW));
            defaultKeywords.add(new KeywordRule("ice", BiomeCategory.TAIGA_SNOW));
            defaultKeywords.add(new KeywordRule("frost", BiomeCategory.TAIGA_SNOW));
            defaultKeywords.add(new KeywordRule("tundra", BiomeCategory.TAIGA_SNOW));
            defaultKeywords.add(new KeywordRule("cold", BiomeCategory.TAIGA_SNOW));
            defaultKeywords.add(new KeywordRule("jungle", BiomeCategory.FOREST_JUNGLE));
            defaultKeywords.add(new KeywordRule("forest", BiomeCategory.FOREST_JUNGLE));
            defaultKeywords.add(new KeywordRule("grove", BiomeCategory.FOREST_JUNGLE));
            defaultKeywords.add(new KeywordRule("woods", BiomeCategory.FOREST_JUNGLE));
            defaultKeywords.add(new KeywordRule("mountain", BiomeCategory.MOUNTAIN_STONE));
            defaultKeywords.add(new KeywordRule("peak", BiomeCategory.MOUNTAIN_STONE));
            defaultKeywords.add(new KeywordRule("cliff", BiomeCategory.MOUNTAIN_STONE));
            defaultKeywords.add(new KeywordRule("stone", BiomeCategory.MOUNTAIN_STONE));
            defaultKeywords.add(new KeywordRule("highland", BiomeCategory.MOUNTAIN_STONE));
            defaultKeywords.add(new KeywordRule("hill", BiomeCategory.MOUNTAIN_STONE));
            defaultKeywords.add(new KeywordRule("meadow", BiomeCategory.MOUNTAIN_STONE));
            defaultKeywords.add(new KeywordRule("dripstone", BiomeCategory.MOUNTAIN_STONE));
            defaultKeywords.add(new KeywordRule("plains", BiomeCategory.AGRICULTURAL));
            defaultKeywords.add(new KeywordRule("farm", BiomeCategory.AGRICULTURAL));
            defaultKeywords.add(new KeywordRule("pasture", BiomeCategory.AGRICULTURAL));
            defaultKeywords.add(new KeywordRule("grassland", BiomeCategory.AGRICULTURAL));
            defaultKeywords.add(new KeywordRule("savanna", BiomeCategory.AGRICULTURAL));
            defaultKeywords.add(new KeywordRule("sunflower", BiomeCategory.AGRICULTURAL));
            return this;
        }

        /** Maps one exact biome id; overrides built-in exact mappings. */
        public Builder exact(String biomeId, BiomeCategory category) {
            Objects.requireNonNull(category, "category");
            String key = normalizeBiomeId(biomeId);
            if (key.isEmpty()) {
                throw new IllegalArgumentException("biomeId must not be blank");
            }
            exactIds.put(key, category);
            return this;
        }

        /** Maps one biome tag (with or without {@code '#'}); overrides built-in tag mappings. */
        public Builder tag(String tag, BiomeCategory category) {
            Objects.requireNonNull(category, "category");
            String key = normalizeTag(tag);
            if (key.isEmpty()) {
                throw new IllegalArgumentException("tag must not be blank");
            }
            tags.put(key, category);
            return this;
        }

        /** Adds a keyword rule checked BEFORE the built-in keyword table. */
        public Builder keywordFirst(String keyword, BiomeCategory category) {
            leadingKeywords.add(new KeywordRule(keyword, category));
            return this;
        }

        /** Adds a keyword rule checked AFTER the built-in keyword table (and after other trailing rules). */
        public Builder keyword(String keyword, BiomeCategory category) {
            trailingKeywords.add(new KeywordRule(keyword, category));
            return this;
        }

        public BiomeCategoryResolver build() {
            return new BiomeCategoryResolver(this);
        }
    }
}

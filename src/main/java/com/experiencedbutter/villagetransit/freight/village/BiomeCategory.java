package com.experiencedbutter.villagetransit.freight.village;

import java.util.Locale;

/**
 * Coarse biome groups used by the village order templates (v0.4-RULES 5.2).
 *
 * <p>Vanilla and modded biomes are mapped to a category by
 * {@link BiomeCategoryResolver}; the default resolver matches known vanilla
 * biome ids / biome tags first and falls back to ordered keywords, then to
 * {@link #GENERIC}. Servers can install a custom resolver with exact ids,
 * tags or keywords (see {@link BiomeCategoryResolver.Builder}).</p>
 */
public enum BiomeCategory {
    /** Plains, farmland, savanna: sells crops, buys tools / fuel / processed goods. */
    AGRICULTURAL("agricultural"),
    /** Desert, badlands, mesa: buys water / water bottles / food, sells sand / sandstone / glass. */
    DESERT_BADLANDS("desert_badlands"),
    /** Taiga, snowy, frozen, icy: buys food / fuel / leather / wool, sells spruce / berries. */
    TAIGA_SNOW("taiga_snow"),
    /** Forest, jungle, grove: sells wood / saplings / berries, buys tools / ore / food. */
    FOREST_JUNGLE("forest_jungle"),
    /** Mountain, stony, peaks: sells stone / ore / coal, buys food / tools / wood. */
    MOUNTAIN_STONE("mountain_stone"),
    /** Ocean, beach, shore: sells fish / sea produce, buys tools / wood / food. */
    OCEAN_BEACH("ocean_beach"),
    /** Unclassified biomes (modded / nether / end): generic templates. */
    GENERIC("generic");

    private final String id;

    BiomeCategory(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    /** Parses a category id such as {@code "desert_badlands"}; unknown input yields {@link #GENERIC}. */
    public static BiomeCategory fromId(String raw) {
        if (raw == null) {
            return GENERIC;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (BiomeCategory category : values()) {
            if (category.id.equals(key)) {
                return category;
            }
        }
        return GENERIC;
    }

    /**
     * Convenience helper: resolves a biome id (e.g. {@code "minecraft:snowy_taiga"})
     * with the default resolver. Unknown / unclassified biomes yield {@link #GENERIC}.
     */
    public static BiomeCategory fromBiomeId(String biomeId) {
        return BiomeCategoryResolver.defaults().resolve(biomeId);
    }

    /**
     * Convenience helper resolving a biome id together with its biome tags
     * (e.g. {@code "minecraft:is_taiga"}); tags win over keyword guessing.
     */
    public static BiomeCategory fromBiomeId(String biomeId, java.util.Set<String> biomeTags) {
        return BiomeCategoryResolver.defaults().resolve(biomeId, biomeTags);
    }
}
